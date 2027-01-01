package hart.metrics

/** An activity with both an entered effort and a load, to learn the scale from. */
final case class RatedActivity(sport: Sport, seconds: Int, effort: Double, load: Load)

/** What one minute at effort 1 costs on the load scale, for this owner. */
final case class EffortScale private (loadPerEffortMinute: Double):
  def load(effort: Double, seconds: Int): Double = loadPerEffortMinute * effort * seconds / 60

object EffortScale:

  /** With fewer, one odd workout would decide the scale. */
  val FewestActivities = 5

  def isEffort(value: Double): Boolean = value > 0 && value <= 10

  /**
   * The median ratio of heart-rate load to effort × minutes (METRICS §2.3), or
   * none while too few activities have both. Strength is left out, because
   * heart rate undercounts it (§2.5).
   */
  def from(activities: Seq[RatedActivity]): Option[EffortScale] =
    val ratios = activities.collect {
      case RatedActivity(sport, seconds, effort, Load.Measured(value, _))
          if sport != Sport.Strength && seconds > 0 && isEffort(effort) && value > 0 =>
        value / (effort * seconds / 60)
    }.sorted
    Option.when(ratios.size >= FewestActivities) {
      val middle = ratios.size / 2
      EffortScale(
        if ratios.size % 2 == 1 then ratios(middle) else (ratios(middle - 1) + ratios(middle)) / 2
      )
    }
