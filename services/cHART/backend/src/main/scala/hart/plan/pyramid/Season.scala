package hart.plan.pyramid

import hart.plan.*
import java.time.{DayOfWeek, LocalDate}
import java.time.temporal.ChronoUnit

/** How much of its volume a week carries. */
private[pyramid] enum Volume:
  /** Grows, until something stops it. */
  case Grow
  /** Stays at the starting load. */
  case Hold
  case Lighter
  /** Less than the best week; `long` says whether the long session is still there. */
  case Taper(share: Double, long: Boolean)

/** One week of the season, before it has any workouts. */
private[pyramid] final case class WeekShape(
    index: Int,
    monday: LocalDate,
    focus: Focus,
    volume: Volume,
    hardDays: Int)

/** Which weeks there are, and what each is for (PLANNING §5.2). */
private[pyramid] object Season:

  def withoutEvent(start: LocalDate, weeks: Int, p: PyramidParameters): List[WeekShape] =
    List.tabulate(weeks) { i =>
      val lighter = (i + 1) % p.lighterEvery == 0
      val twoHard = (i / p.lighterEvery) % 2 == 1
      WeekShape(i, start.plusWeeks(i), Focus.Cycle,
        if lighter then Volume.Lighter else Volume.Grow,
        if twoHard && !lighter then 2 else 1)
    }

  /** Weeks from the first to the event's own, both counted. */
  def weeksTo(start: LocalDate, event: LocalDate): Int =
    (ChronoUnit.DAYS.between(start, event) / 7).toInt + 1

  /**
   * An event before Friday leaves its own week too short to be a taper week.
   * The taper is then the two weeks before, and the days left are an extra.
   */
  def eventWeekIsShort(event: LocalDate): Boolean =
    event.getDayOfWeek.getValue < DayOfWeek.FRIDAY.getValue

  /** The weeks that count towards a build: a short last one does not. */
  def fullWeeks(start: LocalDate, event: LocalDate): Int =
    weeksTo(start, event) - (if eventWeekIsShort(event) then 1 else 0)

  def towards(start: LocalDate, event: LocalDate, p: PyramidParameters): List[WeekShape] =
    val full = fullWeeks(start, event)
    val focuses =
      if full < PyramidRules.MinWeeksToBuild then
        List.fill(full - 2)(Focus.Maintain)
      else
        // Two weeks specific and two of taper; of the rest the base is cut
        // first, down to four weeks, then the build.
        val build = math.min(4, full - 8)
        List.fill(full - 4 - build)(Focus.Base) ++ List.fill(build)(Focus.Build) ++
          List.fill(2)(Focus.Specific)

    val beforeSpecific = focuses.count(_ != Focus.Specific)
    val sinceLighter   = beforeSpecific % p.lighterEvery
    // Specific weeks build too, so the week before them is lighter when the
    // run of building weeks would otherwise be longer than any other.
    val extraLighter =
      focuses.contains(Focus.Specific) && sinceLighter + 2 > p.lighterEvery - 1

    val training = focuses.zipWithIndex.map { (focus, i) =>
      val lighter = (i + 1) % p.lighterEvery == 0 || (extraLighter && i == beforeSpecific - 1)
      val volume  =
        if lighter then Volume.Lighter
        else if focus == Focus.Maintain then Volume.Hold
        else Volume.Grow
      val two = focus == Focus.Build || focus == Focus.Specific
      (focus, volume, if two && !lighter then 2 else 1)
    }
    val taper = List(
      (Focus.Taper, Volume.Taper(PyramidRules.WeekTaperShare, long = true), 2),
      (Focus.Taper, Volume.Taper(PyramidRules.EventTaperShare, long = false), 1)).takeRight(full)
    val lastDays =
      if eventWeekIsShort(event) then
        val share = PyramidRules.EventTaperShare * (event.getDayOfWeek.getValue - 1) / 7
        List((Focus.Taper, Volume.Taper(share, long = false), 0))
      else Nil

    (training ++ taper ++ lastDays).zipWithIndex.map { case ((focus, volume, hard), i) =>
      WeekShape(i, start.plusWeeks(i), focus, volume, hard)
    }
