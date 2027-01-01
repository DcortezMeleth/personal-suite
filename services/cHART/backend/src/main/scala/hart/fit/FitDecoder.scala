package hart.fit

import java.nio.{ByteBuffer, ByteOrder}
import java.nio.charset.StandardCharsets.US_ASCII
import scala.collection.mutable
import scala.util.Try

/** Thrown within this package where a file makes no sense; [[FitReader.read]] returns it as an error. */
private[fit] final case class Malformed(detail: String) extends RuntimeException(detail)

private[fit] object Malformed:
  def toError(e: Throwable): FitError = e match
    case Malformed(detail) => FitError.Corrupt(detail)
    case _                 => FitError.Corrupt(e.toString)

/**
 * One message of a FIT file: its number in FIT's profile, and the values of
 * each field as written, before scaling. A value the file marks as unset is
 * `None`.
 *
 * A field whose bytes are not numbers of its type is an error only to whoever
 * asks for it: taken for a missing value it would lose data without a word,
 * but in a field nobody reads it does no harm.
 */
private[fit] final case class FitMessage(
  number: Int, fields: Map[Int, Either[Malformed, Vector[Option[Double]]]]):

  def values(field: Int): Vector[Option[Double]] =
    fields.get(field).fold(Vector.empty)(_.fold(throw _, identity))

  def value(field: Int): Option[Double] = values(field).headOption.flatten

/**
 * The FIT format itself, with no idea what the messages mean (ADR 0008).
 *
 * A file is a header, records and a checksum. A record either defines a
 * message (which fields, how long, of what type) under a small local number,
 * or holds the data of one defined before. So every message can be stepped
 * over without knowing it.
 */
private[fit] object FitDecoder:

  /** The field every message keeps its time in. */
  val Timestamp = 253

  /**
   * The messages of each part. FIT lets several files follow one another as
   * one, and each has its own header, definitions and checksum.
   *
   * @param wanted the message numbers to keep; the rest are stepped over
   */
  def decode(bytes: Array[Byte], wanted: Set[Int]): Either[FitError, Vector[Vector[FitMessage]]] =
    @annotation.tailrec
    def from(start: Int, done: Vector[Vector[FitMessage]]): Either[FitError, Vector[Vector[FitMessage]]] =
      part(bytes, start, wanted) match
        case Left(error)                                  => Left(error)
        case Right((messages, next)) if next < bytes.length => from(next, done :+ messages)
        case Right((messages, _))                         => Right(done :+ messages)
    from(0, Vector.empty)

  /** The part that starts at `start`, and where the next one would. */
  private def part(bytes: Array[Byte], start: Int, wanted: Set[Int]): Either[FitError, (Vector[FitMessage], Int)] =
    for
      end      <- dataEnd(bytes, start)
      _        <- Either.cond(
                    crc(bytes, start, end) == ((bytes(end) & 0xff) | (bytes(end + 1) & 0xff) << 8),
                    (), FitError.Corrupt("the checksum does not match"))
      // A sound checksum does not rule out records that make no sense.
      messages <- Try(Records(bytes, start, end, wanted).read()).toEither.left.map(Malformed.toError)
    yield (messages, end + 2)

  /** Where the records end and the checksum starts, from the header. */
  private def dataEnd(bytes: Array[Byte], start: Int): Either[FitError, Int] =
    if bytes.length - start < 12 || String(bytes, start + 8, 4, US_ASCII) != ".FIT" then
      Left(if start == 0 then FitError.NotFit else FitError.Corrupt("what follows the first part is not FIT"))
    else
      val header   = bytes(start) & 0xff
      val dataSize = (4 to 7).map(i => (bytes(start + i) & 0xffL) << (8 * (i - 4))).sum
      val expected = start + header + dataSize + 2
      if header < 12 then Left(FitError.Corrupt(s"a header of $header bytes"))
      else if bytes.length < expected then Left(FitError.Truncated(expected, bytes.length))
      else Right((expected - 2).toInt)

  /** CRC-16 with the reversed polynomial 0xA001, over the header and the records. */
  private def crc(bytes: Array[Byte], start: Int, end: Int): Int =
    var crc = 0
    var i   = start
    while i < end do
      crc ^= bytes(i) & 0xff
      var bit = 0
      while bit < 8 do
        crc = if (crc & 1) != 0 then (crc >> 1) ^ 0xa001 else crc >> 1
        bit += 1
      i += 1
    crc

  private final case class Field(number: Int, size: Int, baseType: Int)

  /** @param extraBytes of fields an app on the watch added, which are skipped */
  private final case class Definition(message: Int, order: ByteOrder, fields: Vector[Field], extraBytes: Int)

  private final class Records(bytes: Array[Byte], start: Int, end: Int, wanted: Set[Int]):
    private val in          = ByteBuffer.wrap(bytes, 0, end)
    private val definitions = mutable.Map.empty[Int, Definition]
    private val found       = Vector.newBuilder[FitMessage]
    private var lastTime    = Option.empty[Long]

    in.position(start + (bytes(start) & 0xff))

    def read(): Vector[FitMessage] =
      while in.hasRemaining do
        val header = byte()
        if (header & 0x80) != 0 then data((header >> 5) & 0x3, timeOffset = Some(header & 0x1f))
        else if (header & 0x40) != 0 then define(header & 0xf, hasExtra = (header & 0x20) != 0)
        else data(header & 0xf, timeOffset = None)
      found.result()

    private def byte(): Int =
      need(1)
      in.get() & 0xff

    private def need(size: Int): Unit =
      if in.remaining < size then throw Malformed("a record runs past the end")

    private def define(local: Int, hasExtra: Boolean): Unit =
      byte() // reserved
      val order = if byte() == 0 then ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
      need(2)
      val message = in.order(order).getShort() & 0xffff
      val fields  = Vector.fill(byte())(Field(byte(), byte(), byte()))
      // Number, size and the app's index, for each.
      val extra = if hasExtra then Vector.fill(byte())((byte(), byte(), byte())).map(_._2).sum else 0
      definitions(local) = Definition(message, order, fields, extra)

    private def data(local: Int, timeOffset: Option[Int]): Unit =
      val d = definitions.getOrElse(local, throw Malformed(s"data of an undefined message ($local)"))
      in.order(d.order)
      // The time of a skipped message counts too: the next short time builds on it.
      val fields = d.fields.flatMap { f =>
        need(f.size)
        val at = in.position()
        val value =
          Option.when(wanted(d.message) || f.number == Timestamp)(f.number -> values(f))
        in.position(at + f.size)
        value
      }.toMap
      need(d.extraBytes)
      in.position(in.position() + d.extraBytes)

      val message = FitMessage(d.message, fields)
      message.value(Timestamp).foreach(t => lastTime = Some(t.toLong))
      val timed = timeOffset.fold(message) { offset =>
        val last = lastTime.getOrElse(throw Malformed("a short time with no full one before it"))
        // The offset is the time's low five bits, and time only moves forward.
        val time = last + ((offset - last) & 0x1f)
        lastTime = Some(time)
        message.copy(fields = fields + (Timestamp -> Right(Vector(Some(time.toDouble)))))
      }
      if wanted(d.message) then found += timed

    /** The values from the buffer's position on. */
    private def values(f: Field): Either[Malformed, Vector[Option[Double]]] =
      def all(size: Int)(one: => Option[Double]): Either[Malformed, Vector[Option[Double]]] =
        Either.cond(f.size > 0 && f.size % size == 0, Vector.fill(f.size / size)(one),
          Malformed(s"field ${f.number} has ${f.size} bytes, for numbers of $size"))
      def unless(unset: Long)(value: Long): Option[Double] = Option.when(value != unset)(value.toDouble)
      def real(value: Double): Option[Double]              = Option.unless(value.isNaN)(value)

      f.baseType match
        case 0x00 | 0x02 => all(1)(unless(0xff)(in.get() & 0xff))                   // enum, uint8
        case 0x01        => all(1)(unless(0x7f)(in.get()))                          // sint8
        case 0x0a        => all(1)(unless(0)(in.get() & 0xff))                      // uint8z
        case 0x83        => all(2)(unless(0x7fff)(in.getShort()))                   // sint16
        case 0x84        => all(2)(unless(0xffff)(in.getShort() & 0xffff))          // uint16
        case 0x8b        => all(2)(unless(0)(in.getShort() & 0xffff))               // uint16z
        case 0x85        => all(4)(unless(0x7fffffff)(in.getInt()))                 // sint32
        case 0x86        => all(4)(unless(0xffffffffL)(in.getInt() & 0xffffffffL))  // uint32
        case 0x8c        => all(4)(unless(0)(in.getInt() & 0xffffffffL))            // uint32z
        case 0x88        => all(4)(real(in.getFloat()))                             // float32
        case 0x89        => all(8)(real(in.getDouble()))                            // float64
        case 0x0d        => // bytes: unset only when all of them are
          val raw = Vector.fill(f.size)(in.get() & 0xff)
          Right(if raw.forall(_ == 0xff) then Vector.empty else raw.map(b => Some(b.toDouble)))
        case other => // text, and 64-bit integers, which no field read here uses
          Left(Malformed(s"field ${f.number} is of type $other, not a number"))
