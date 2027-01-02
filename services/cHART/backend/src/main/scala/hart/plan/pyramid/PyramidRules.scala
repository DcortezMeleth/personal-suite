package hart.plan.pyramid

import hart.plan.*

/**
 * The settings of Pyramid, all conventions of the field rather than proven
 * (marked † in PLANNING §5.2).
 *
 * @param growth       how much load a building week adds
 * @param lighterShare what a lighter week keeps
 * @param lighterEvery every how many weeks one comes
 * @param ceiling      the most one plan may reach, as a multiple of the start
 */
final case class PyramidParameters(
    growth: Double = 0.04,
    lighterShare: Double = 0.70,
    lighterEvery: Int = 4,
    ceiling: Double = 1.5)

/** The numbers generating and checking must agree on. Reasons are in PLANNING §5.2. */
private[pyramid] object PyramidRules:

  /** Load of an hour of ordinary training, hard work included: that of §5.3's week. */
  val LoadPerHour = 47.0

  val MinDays = 3
  /** One day a week stays free, however many are offered. */
  val MaxSessions = 6
  /** A shorter day holds no session. */
  val MinDayMinutes = 30

  /** The least recent training a plan starts from, all planned sports together... */
  val MinWeeklyMinutes = 120
  /** ...and in at least one of them, so that it has room for a threshold session. */
  val MinMinutesInOneSport = 80
  /** A sport hardly done lately starts from one easy session of this length. */
  val FloorMinutes = 30

  /** Weeks before a proper build fits (§5.2). */
  val MinWeeksToBuild = 8

  val WeekTaperShare  = 0.70
  val EventTaperShare = 0.45

  /** Days from a hard session to the event, at least. */
  val HardBeforeEventDays = 3

  val RunGrowth         = 1.10
  val RunWindowDays     = 30
  /** Only with no run in those days to compare with (ASSISTANT §2.3). */
  val FirstRunMinutes   = 30

  /** An amateur's week stops growing here, unless it already starts higher. */
  def weeklyLoadCap(sport: Sport): Double = sport match
    case Sport.Running => 10 * LoadPerHour
    case Sport.Cycling => 14 * LoadPerHour

  /** The long session's share of its sport's week, "about a third": §5.3's 125 of 340. */
  val LongShare = 0.37

  def longCap(sport: Sport): Int = sport match
    case Sport.Running => 180
    case Sport.Cycling => 300

  def easyCap(sport: Sport): Int = sport match
    case Sport.Running => 90
    case Sport.Cycling => 150

  def minEasy(sport: Sport): Int = sport match
    case Sport.Running => 20
    case Sport.Cycling => 30

  /** How long a sport's only session of the week must be to count as a long one (ASSISTANT §2.3). */
  def longFrom(sport: Sport): Int = sport match
    case Sport.Running => 60
    case Sport.Cycling => 90

  /** Of every week, by time. */
  val MinEasyShare = 0.80

  /** Load is rounded through five-minute steps, so a week may miss its target by this. */
  val TargetTolerance = 4.0

  /**
   * The most hard work of one kind in a week, as a share of all its time: it
   * gives §5.3's week its 4 × 8 and 9 × 2 minutes, and keeps hard below
   * moderate. Race pace is hard for an event of an hour or less, else moderate.
   */
  def workShare(purpose: Purpose, zone: Zone): Double = (purpose, zone) match
    case (Purpose.Intervals, _)         => 0.045
    case (Purpose.EventPace, Zone.Hard) => 0.05
    case _                              => 0.08

  /**
   * The longest run allowed after these, the runs of the 30 days before it, in
   * minutes. Whole ones where 10% is at least a minute; below that in seconds,
   * as rounding down to minutes would keep very short runs from ever growing.
   */
  def runLimit(recentMinutes: Iterable[Double]): Double =
    recentMinutes.map(m => math.round(m * 60)).maxOption.filter(_ > 0).fold(FirstRunMinutes.toDouble) { longest =>
      val allowed = math.floor(longest * RunGrowth + 1e-6).toLong
      if longest >= 600 then (allowed / 60).toDouble else allowed / 60.0
    }

  def startLoad(inputs: PlanInputs, sport: Sport): Double =
    math.max(weeklyMinutes(inputs, sport) / 60 * LoadPerHour, Intensity.Easy.load(FloorMinutes))

  /** The average of the last four weeks. */
  def weeklyMinutes(inputs: PlanInputs, sport: Sport): Double =
    val last = inputs.recent.weeklyHours.getOrElse(sport, Nil).takeRight(4)
    if last.isEmpty then 0 else last.sum / last.size * 60

  def loadCeiling(start: Double, sport: Sport, p: PyramidParameters): Double =
    math.max(start, math.min(start * p.ceiling, weeklyLoadCap(sport)))

  /** How long the event is likely to take, when its size is known at all. */
  def expectedMinutes(event: Goal.Event): Option[Int] =
    val kmPerHour = event.sport match
      case Sport.Running => 10.0
      case Sport.Cycling => 25.0
    event.targetMinutes.orElse(event.distanceMetres.map(m => math.round(m / 1000.0 / kmPerHour * 60).toInt))
      .filter(_ > 0)

  /** An hour or less: raced above threshold, so its last phase may turn polarized (§5.1). */
  def isShort(event: Goal.Event): Boolean = expectedMinutes(event).exists(_ <= 60)
