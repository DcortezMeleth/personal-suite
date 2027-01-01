package hart.metrics

/**
 * Banister's TRIMP summed over the heart-rate samples and scaled to threshold,
 * with pace and effort to fall back on (METRICS §2.3).
 *
 * @param b            how steeply hard minutes outweigh easy ones
 * @param minCoverage  the share of the activity heart rate must cover to be used
 */
final class BanisterLoad(b: Double, minCoverage: Double = BanisterLoad.MinCoverage)
    extends LoadMethod:

  val name = "banister"
  val version = 1

  def load(activity: ActivityInput, athlete: Athlete): Load =
    if activity.seconds <= 0 then Load.Unknown(List(Missing.Duration))
    else
      val heartRate = () => fromHeartRate(activity, athlete)
      val pace = () => fromPace(activity, athlete)
      val effort = () => fromEffort(activity, athlete)
      // One order per sport: changing it between activities would look like a
      // change of fitness. Strength starts with effort, which heart rate
      // undercounts (METRICS §2.5); rides have no pace to use.
      firstKnown(activity.sport match
        case Sport.Run                => List(heartRate, pace, effort)
        case Sport.Ride | Sport.Other => List(heartRate, effort)
        case Sport.Strength           => List(effort, heartRate)
      )

  private def firstKnown(ways: List[() => Either[Missing, Load]]): Load =
    ways.foldLeft[Load](Load.Unknown(Nil)) {
      case (Load.Unknown(missing), way) =>
        way().fold(reason => Load.Unknown(missing :+ reason), identity)
      case (known, _) => known
    }

  private def fromHeartRate(activity: ActivityInput, athlete: Athlete): Either[Missing, Load] =
    val held = HeartRate.held(activity.heartRate, activity.seconds, activity.pauses)
    val coverage = held.map(_.seconds).sum.toDouble / activity.seconds
    for
      _ <- Either.cond(held.nonEmpty, (), Missing.HeartRate)
      _ <- Either.cond(coverage >= minCoverage, (), Missing.HeartRateCoverage)
      thresholds <- athlete.heartRate.toRight(Missing.HeartRateThresholds)
    yield
      val weighted = held.map(h => weight(thresholds.reserve(h.bpm)) * h.seconds).sum
      val hourAtThreshold = weight(thresholds.reserve(thresholds.threshold)) * 3600
      Load.Measured(100 * weighted / hourAtThreshold, coverage)

  private def weight(reserve: Double): Double = reserve * math.exp(b * reserve)

  private def fromPace(activity: ActivityInput, athlete: Athlete): Either[Missing, Load] =
    for
      speed <- activity.gradeAdjustedSpeed.filter(_ > 0).toRight(Missing.Pace)
      threshold <- athlete.thresholdSpeed.filter(_ > 0).toRight(Missing.ThresholdPace)
    yield
      val intensity = speed / threshold
      Load.Estimated(100 * intensity * intensity * activity.seconds / 3600, EstimateSource.Pace)

  private def fromEffort(activity: ActivityInput, athlete: Athlete): Either[Missing, Load] =
    for
      effort <- activity.effort.filter(EffortScale.isEffort).toRight(Missing.Effort)
      scale <- athlete.effortScale.toRight(Missing.EffortScale)
    yield Load.Estimated(scale.load(effort, activity.seconds), EstimateSource.Effort)

object BanisterLoad:

  /** The published values of `b` (METRICS §2.1). Which one applies is a setting. */
  val MenB = 1.92
  val WomenB = 1.67

  /** "Most of the activity". What is not covered adds nothing, so half would be too little. */
  val MinCoverage = 0.8
