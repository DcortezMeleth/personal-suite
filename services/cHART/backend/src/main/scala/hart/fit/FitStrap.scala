package hart.fit

import hart.fit.FitProfile.Message
import java.time.Instant

/**
 * The heart rate a chest strap kept while out of the watch's reach, as in
 * water, and handed over afterwards in messages of its own.
 *
 * The strap counts time on its own clock, in 1024ths of a second. One message
 * ties that clock to the real time; those after it give only the low twelve
 * bits of each beat's time, which start over every four seconds.
 */
private[fit] object FitStrap:

  /** A sample takes the latest beat before it, unless that is older than this. */
  private val MaxAgeMs = 5000L

  private val Ticks = 1024.0

  /** @param lastTick the strap's clock at its latest beat; `offsetMs` turns it into real time */
  private final case class Clock(offsetMs: Double, lastTick: Long)

  /** The samples with the strap's heart rate where it has one. */
  def fill(samples: Vector[FitSample], messages: Vector[FitMessage]): Vector[FitSample] =
    val beats = java.util.TreeMap[Instant, Int]()
    read(messages.filter(_.number == Message.Hr)).foreach((time, rate) => beats.put(time, rate))
    if beats.isEmpty then samples
    else
      samples.map { s =>
        Option(beats.floorEntry(s.time))
          .filter(_.getKey.isAfter(s.time.minusMillis(MaxAgeMs)))
          .fold(s)(beat => s.copy(heartRate = Some(beat.getValue)))
      }

  /** Beats before the clock is known have no place in time and are dropped. */
  private def read(messages: Vector[FitMessage]): Vector[(Instant, Int)] =
    messages.foldLeft((Option.empty[Clock], Vector.empty[(Instant, Int)])) {
      case ((clock, beats), message) =>
        val rates = message.values(6)
        val full  = message.values(9).flatten.map(_.toLong)
        val start =
          for
            time <- FitReader.instant(message.value(FitDecoder.Timestamp))
            tick <- full.headOption
          yield Clock(
            time.toEpochMilli + fraction(message) * 1000 - tick * 1000 / Ticks,
            tick)

        start.orElse(clock) match
          case None => (None, beats)
          case Some(known) =>
            val ticks = if full.nonEmpty then full else unpack(message.values(10), known.lastTick)
            val found =
              for
                (tick, rate) <- ticks.zip(rates)
                bpm          <- rate if bpm > 0
              yield Instant.ofEpochMilli(math.round(known.offsetMs + tick * 1000 / Ticks)) -> bpm.toInt
            // Places without a rate are padding: their time means nothing.
            val last = ticks.zip(rates).collect { case (tick, Some(_)) => tick }.lastOption
            (Some(known.copy(lastTick = last.getOrElse(known.lastTick))), beats ++ found)
    }._2

  /** The part of a second after the message's time, which FIT can write in two ways. */
  private def fraction(message: FitMessage): Double =
    message.value(0).map(_ / 32768).orElse(message.value(1).map(_ / 256)).getOrElse(0.0)

  /** Two times in every three bytes, low bits first. */
  private def unpack(bytes: Vector[Option[Double]], after: Long): Vector[Long] =
    val raw = bytes.flatten.map(_.toInt)
    val low = raw.grouped(3).toVector.flatMap {
      case Vector(a, b, c) => Vector(a | (b & 0xf) << 8, b >> 4 | c << 4)
      case Vector(a, b)    => Vector(a | (b & 0xf) << 8)
      case _               => Vector.empty
    }
    low.scanLeft(after)((last, bits) => last + ((bits - last) & 0xfff)).tail
