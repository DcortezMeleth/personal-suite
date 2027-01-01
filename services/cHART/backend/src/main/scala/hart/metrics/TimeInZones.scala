package hart.metrics

/**
 * Heart-rate zones, given by the borders between them: two borders make three
 * zones. A rate on a border belongs to the upper zone. Garmin's five zones are
 * the lowest rates of zones 2 to 5; zone 1 then takes everything below.
 */
final case class HeartRateZones private (borders: Vector[Double])

object HeartRateZones:

  /** A first guess at the lower threshold, until the owner enters one (METRICS §7). */
  val FirstThresholdShare = 0.88

  def of(borders: Seq[Double]): Either[String, HeartRateZones] =
    val rising = borders.zip(borders.drop(1)).forall(_ < _)
    Either.cond(
      borders.nonEmpty && borders.forall(_ > 0) && rising,
      HeartRateZones(borders.toVector),
      s"zone borders must be positive and rising: ${borders.mkString(", ")}"
    )

  /** The three zones plans speak in: easy, moderate and hard. */
  def easyModerateHard(thresholds: HeartRateThresholds): HeartRateZones =
    HeartRateZones(Vector(thresholds.threshold * FirstThresholdShare, thresholds.threshold))

/**
 * @param seconds  time in each zone, the lowest first
 * @param unknown  the part of the activity without a usable heart rate
 */
final case class TimeInZones(seconds: Vector[Int], unknown: Int)

object TimeInZones:

  /** @param duration  the activity's recorded seconds, pauses left out */
  def of(
      samples: Seq[HeartRateSample],
      duration: Int,
      pauses: Seq[Pause],
      zones: HeartRateZones
  ): TimeInZones =
    val held = HeartRate.held(samples, duration, pauses)
    val perZone = held.groupMapReduce(h => zones.borders.count(_ <= h.bpm))(_.seconds)(_ + _)
    TimeInZones(
      seconds = Vector.tabulate(zones.borders.size + 1)(perZone.getOrElse(_, 0)),
      unknown = duration - held.map(_.seconds).sum
    )
