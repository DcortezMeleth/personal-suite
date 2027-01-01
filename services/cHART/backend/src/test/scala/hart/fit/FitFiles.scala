package hart.fit

import java.io.ByteArrayOutputStream
import java.time.{Duration, Instant}

/**
 * Invented FIT files, built byte by byte. Real ones are health data and never
 * belong in this repository.
 */
object FitFiles:

  // ── The format ──────────────────────────────────────────────────────────────

  enum Type(val id: Int, val size: Int):
    case Enum    extends Type(0x00, 1)
    case UInt8   extends Type(0x02, 1)
    case UInt16  extends Type(0x84, 2)
    case SInt32  extends Type(0x85, 4)
    case UInt32  extends Type(0x86, 4)
    case UInt32z extends Type(0x8c, 4)
    case Bytes   extends Type(0x0d, 1)
    case Text    extends Type(0x07, 1)
    /** Damage: a four-byte number in three bytes. */
    case UInt32Cut extends Type(0x86, 3)

  final case class Field(number: Int, kind: Type, values: Seq[Long])
  object Field:
    def apply(number: Int, kind: Type, value: Long): Field = Field(number, kind, Seq(value))

  /**
   * @param extra      bytes of a field some app on the watch added
   * @param shortTime  write the time in the record's header, in five bits
   */
  final case class Message(
    number: Int, fields: Seq[Field], extra: Seq[Int] = Nil, shortTime: Option[Instant] = None)

  private def number(value: Long, size: Int, bigEndian: Boolean): Seq[Int] =
    val low = (0 until size).map(i => ((value >> (8 * i)) & 0xff).toInt)
    if bigEndian then low.reverse else low

  def encode(messages: Seq[Message], bigEndian: Boolean = false): Array[Byte] =
    val records = messages.flatMap { m =>
      val definition =
        Seq(if m.extra.isEmpty then 0x40 else 0x60, 0, if bigEndian then 1 else 0) ++
          number(m.number, 2, bigEndian) ++ Seq(m.fields.size) ++
          m.fields.flatMap(f => Seq(f.number, f.values.size * f.kind.size, f.kind.id)) ++
          (if m.extra.isEmpty then Nil else Seq(1, 0, m.extra.size, 0))
      val header = m.shortTime.fold(0)(t => 0x80 | (fitTime(t) & 0x1f).toInt)
      definition ++ Seq(header) ++
        m.fields.flatMap(f => f.values.flatMap(number(_, f.kind.size, bigEndian))) ++ m.extra
    }
    sealFile(records)

  /** Header before, checksum after. */
  def sealFile(records: Seq[Int]): Array[Byte] =
    val header = Seq(14, 0x20, 0, 0) ++ number(records.size, 4, false) ++ ".FIT".map(_.toInt)
    val body   = header ++ number(checksum(header), 2, false) ++ records
    val out    = ByteArrayOutputStream()
    (body ++ number(checksum(body), 2, false)).foreach(out.write)
    out.toByteArray

  /** FIT's table-driven checksum, unlike the reader's bit by bit one. */
  private def checksum(bytes: Seq[Int]): Long =
    val table = Vector(
      0x0000, 0xcc01, 0xd801, 0x1400, 0xf001, 0x3c00, 0x2800, 0xe401,
      0xa001, 0x6c00, 0x7800, 0xb401, 0x5000, 0x9c01, 0x8801, 0x4400)
    def half(crc: Int, nibble: Int) = (crc >> 4) ^ table(crc & 0xf) ^ table(nibble)
    bytes.foldLeft(0)((crc, b) => half(half(crc, b & 0xf), b >> 4)).toLong

  // ── The messages ────────────────────────────────────────────────────────────

  import Type.*

  /** The start of every invented activity. */
  val Start: Instant = Instant.parse("2026-03-01T07:00:00Z")

  def at(second: Int): Instant = Start.plusSeconds(second)

  def fitTime(time: Instant): Long =
    Duration.between(Instant.parse("1989-12-31T00:00:00Z"), time).getSeconds

  private def time(field: Int, second: Int) = Field(field, UInt32, fitTime(at(second)))

  val (activityFile, workoutFile) = (4, 5)
  val (running, cycling, swimming, walking) = (1, 2, 5, 11)
  val (start, stopAll) = (0, 4)

  def fileId(kind: Int = activityFile): Message =
    Message(0, Seq(Field(0, Enum, kind), Field(1, UInt16, 1), Field(3, UInt32z, 1234567), time(4, 0)))

  def timer(second: Int, kind: Int): Message =
    Message(21, Seq(time(253, second), Field(0, Enum, 0), Field(1, Enum, kind)))

  def record(second: Int, fields: Field*): Message = Message(20, time(253, second) +: fields)

  def heartRate(bpm: Int): Field   = Field(3, UInt8, bpm)
  def metres(distance: Int): Field = Field(5, UInt32, distance * 100L)

  def lap(second: Int, seconds: Int, fields: Field*): Message =
    Message(19, Seq(
      time(253, second + seconds), time(2, second),
      Field(7, UInt32, seconds * 1000L), Field(8, UInt32, seconds * 1000L)) ++ fields)

  def session(sport: Int, elapsed: Int, timer: Int, second: Int = 0)(fields: Field*): Message =
    Message(18, Seq(
      time(253, second + elapsed), time(2, second), Field(5, Enum, sport),
      Field(7, UInt32, elapsed * 1000L), Field(8, UInt32, timer * 1000L)) ++ fields)

  def totalMetres(distance: Int): Field = Field(9, UInt32, distance * 100L)

  /** The end of the activity, on a watch `offsetHours` ahead of UTC. */
  def activity(second: Int, offsetHours: Int): Message =
    Message(34, Seq(time(253, second), time(5, second + offsetHours * 3600)))

  /** A message number without a meaning. */
  val unknown: Message = Message(0xff00, Seq(Field(1, UInt8, 7)))

  /** Ten minutes of running, two laps, heart rate from a strap. */
  val tenMinuteRun: Array[Byte] = encode(
    Seq(fileId(), unknown, timer(0, start)) ++
      (0 to 600).map(s => record(s,
        heartRate(120 + s / 20),
        Field(73, UInt32, 3000), // speed
        Field(4, UInt8, 85), Field(53, UInt8, 64), // cadence, and half a turn
        Field(78, UInt32, (100 + s / 100 + 500) * 5L), // altitude
        metres(3 * s),
        Field(0, SInt32, 1 << 29), Field(1, SInt32, -(1 << 28)))) ++
      Seq(
        timer(600, stopAll),
        lap(0, 300, totalMetres(900), Field(15, UInt8, 127)),
        lap(300, 300, totalMetres(900), Field(15, UInt8, 142)),
        session(running, 600, 600)(
          Field(6, Enum, 3), // trail
          totalMetres(1800),
          Field(11, UInt16, 110), Field(22, UInt16, 6), Field(23, UInt16, 0), // kcal, up, down
          Field(16, UInt8, 135), Field(17, UInt8, 150),
          Field(124, UInt32, 3000), Field(125, UInt32, 3200)),
        activity(600, offsetHours = 1)))
