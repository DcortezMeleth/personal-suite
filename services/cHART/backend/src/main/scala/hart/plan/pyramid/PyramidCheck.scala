package hart.plan.pyramid

import hart.metrics.{LongRunCheck, RunLength}
import hart.plan.*
import hart.plan.BrokenRule.*
import java.time.temporal.ChronoUnit

/**
 * Pyramid's rules, asked of a finished plan.
 *
 * Apart from the generator on purpose: it reads only the workouts, so a
 * mistake there shows up here instead of being made twice. They share the
 * numbers in [[PyramidRules]] and nothing else.
 */
private[pyramid] final class PyramidCheck(plan: Plan, parameters: PyramidParameters):

  import PyramidRules.*

  private val sports   = plan.inputs.sports.toList.sortBy(_.ordinal)
  private val weeks    = plan.weeks
  private val workouts = plan.workouts.sortBy(_.day)
  private val event    = plan.goal match
    case e: Goal.Event       => Some(e)
    case Goal.GeneralFitness => None

  def broken: List[BrokenRule] =
    hardInARow ++ weeks.flatMap(besideLong) ++ weeks.flatMap(hardDays) ++ availability ++ runs ++
      weeks.flatMap(longShare) ++ weeks.flatMap(target) ++ growth ++ lighter ++
      weeks.flatMap(distribution) ++ taper ++ aroundEvent ++ weeks.flatMap(placed)

  private def isFull(week: Week) = week.kind == WeekKind.Building || week.kind == WeekKind.Holding

  private def hardInARow: List[BrokenRule] =
    val days = workouts.filter(_.purpose.hard).map(_.day).distinct
    days.zip(days.drop(1)).collect { case (a, b) if a.plusDays(1) == b => HardDaysInARow(a, b) }

  /** Hard and long on neighbouring days, when moving this week's workouts would part more of them. */
  private def besideLong(week: Week): List[BrokenRule] =
    val before = workouts.filter(_.day == week.monday.minusDays(1))
    def offset(w: Workout) = ChronoUnit.DAYS.between(week.monday, w.day).toInt
    def pairs(placed: List[(Int, Workout)]) =
      val all = before.map(-1 -> _) ++ placed
      for
        (d, h) <- all if h.purpose.hard
        (e, l) <- all if l.purpose == Purpose.Long && math.abs(d - e) == 1
      yield (h, l)
    val now = pairs(week.workouts.map(w => offset(w) -> w))
    if now.isEmpty then Nil
    else
      val fixed = week.workouts.filter(_.purpose == Purpose.Event).map(w => offset(w) -> w)
      val after = workouts.filter(_.day == week.monday.plusDays(7)).map(7 -> _)
      val days  = plan.inputs.availability.toList.map((d, m) => (d.getValue - 1) -> m)
        .filter((d, _) => fixed.forall(d < _._1))
      def hardApart(placed: List[(Int, Workout)]) =
        val hard = (before.map(-1 -> _) ++ placed ++ after).filter(_._2.purpose.hard).map(_._1)
        hard.forall(d => !hard.contains(d + 1)) &&
        event.forall(e => placed.filter(_._2.purpose.hard).forall((d, w) =>
          w.purpose == Purpose.Event ||
            ChronoUnit.DAYS.between(week.monday.plusDays(d), e.date) >= HardBeforeEventDays))
      // Only where the hard and long ones go matters; the easy ones must still fit.
      val (important, easy) = week.training.partition(_.purpose != Purpose.Easy)
      def arrange(todo: List[Workout], placed: List[(Int, Workout)]): Iterator[List[(Int, Workout)]] =
        todo match
          case Nil       => Iterator(placed)
          case w :: rest =>
            days.iterator.filter((d, m) => m >= w.minutes && !placed.exists(_._1 == d))
              .flatMap((d, _) => arrange(rest, (d -> w) :: placed))
      val better = arrange(important, fixed).exists(p =>
        pairs(p).size < now.size && hardApart(p) && arrange(easy, p).hasNext)
      if better then now.map((h, l) => HardBesideLong(h.day, l.day)) else Nil

  private def hardDays(week: Week): List[BrokenRule] =
    val days = week.training.filter(_.purpose.hard).map(_.day).distinct.size
    Option.when(days > 2)(TooManyHardDays(week.monday, days, 2)).toList

  private def availability: List[BrokenRule] =
    plan.weeks.flatMap(_.training).groupBy(_.day).toList.sortBy(_._1).flatMap { (day, done) =>
      val minutes = math.round(done.map(_.minutes).sum).toInt
      plan.inputs.availability.get(day.getDayOfWeek).filter(_ > 0) match
        case None                     => List(DayNotAvailable(day))
        case Some(m) if minutes > m   => List(LongerThanTheDayAllows(day, minutes, m))
        case _                        => Nil
    }

  /** The same question as of a run already done; only a first run has a limit of its own. */
  private def runs: List[BrokenRule] =
    val planned = workouts.filter(w => w.sport == Sport.Running && w.purpose != Purpose.Event)
      .map(w => RunLength(w.day, w.steps.map(_.seconds).sum, None))
    val all = plan.inputs.recent.runs ++ planned
    planned.flatMap { run =>
      val minutes = math.round(run.seconds / 60.0).toInt
      LongRunCheck.of(run, all) match
        case LongRunCheck.Fine => None
        case LongRunCheck.NoRecentRun =>
          Option.when(run.seconds > FirstRunMinutes * 60)(RunTooLong(run.day, minutes, FirstRunMinutes))
        case LongRunCheck.RiskyJump(by, _) =>
          Some(RunTooLong(run.day, minutes, math.floor(run.seconds / 60.0 / (1 + by) * RunGrowth + 1e-6).toInt))
    }

  /** "About a third": with four sessions or more, never over half. Always the longest. */
  private def longShare(week: Week): List[BrokenRule] =
    sports.flatMap { s =>
      val mine  = week.training.filter(_.sport == s)
      val longs = mine.filter(_.purpose == Purpose.Long)
      val heavy = mine.size >= 4 && longs.map(_.load).sum > mine.map(_.load).sum * 0.5
      val over  = longs.exists(_.minutes > longCap(s))
      val small = longs.nonEmpty && mine.exists(w => w.purpose == Purpose.Easy && w.minutes > longs.map(_.minutes).max)
      Option.when(heavy || over || small)(LongSessionTooBig(week.monday, s))
    }

  private def target(week: Week): List[BrokenRule] =
    sports.flatMap { s =>
      val planned = week.training.filter(_.sport == s).map(_.load).sum
      val wanted  = week.targets.get(s).fold(0.0)(_.load)
      Option.when(math.abs(planned - wanted) > TargetTolerance + 1e-6)(
        OffTarget(week.monday, s, planned, wanted))
    }

  /** From the usual load or the best week so far, whichever is more. */
  private def growth: List[BrokenRule] =
    sports.flatMap { s =>
      val start   = startLoad(plan.inputs, s)
      val ceiling = loadCeiling(start, s, parameters)
      weeks.filter(isFull).foldLeft((Option.empty[Double], List.empty[BrokenRule])) {
        case ((best, found), week) =>
          val load    = week.targets.get(s).fold(0.0)(_.load)
          val allowed = best.fold(start)(b => math.min(ceiling, math.max(b, start) * (1 + parameters.growth)))
          val rule    = Option.when(load > allowed + 1e-6)(GrowsTooFast(week.monday, s, load, allowed))
          (Some(math.max(load, best.getOrElse(0.0))), found ++ rule)
      }._2
    }

  private def bestBefore(week: Week, sport: Sport): Double =
    weeks.filter(w => isFull(w) && w.monday.isBefore(week.monday)).map(_.targets.get(sport).fold(0.0)(_.load))
      .maxOption.getOrElse(startLoad(plan.inputs, sport))

  /** At most three full weeks in a row, and a lighter week is really lighter. */
  private def lighter: List[BrokenRule] =
    val tooLong = weeks.sliding(parameters.lighterEvery)
      .filter(ws => ws.size == parameters.lighterEvery && ws.forall(isFull)).map(ws => NoLighterWeek(ws.last.monday))
    val notLight = weeks.filter(w => w.kind == WeekKind.Lighter && sports.exists(s =>
      w.targets.get(s).fold(0.0)(_.load) > bestBefore(w, s) * parameters.lighterShare + 1e-6))
    tooLong.toList ++ notLight.map(w => NoLighterWeek(w.monday))

  private def distribution(week: Week): List[BrokenRule] =
    val all       = week.training.map(_.minutes).sum
    val easy      = week.training.map(_.minutesIn(Zone.Easy)).sum / math.max(all, 1)
    val tooLittle = Option.when(all > 0 && easy < MinEasyShare - 1e-6)(TooLittleEasy(week.monday, easy))
    // Strides are not a hard session. Before a short event the plan may turn polarized (§5.1).
    val sessions  = week.training.filter(_.purpose.hard)
    val mayTurn   = event.exists(isShort) && plan.phases.exists(p =>
      (p.focus == Focus.Specific || p.focus == Focus.Taper) && p.weeks.contains(week))
    val topHeavy  = !mayTurn &&
      sessions.map(_.minutesIn(Zone.Hard)).sum > sessions.map(_.minutesIn(Zone.Moderate)).sum + 1e-6
    val work      = sessions.flatMap(w => w.steps.filter(_.role == StepRole.Work).map(s => (w.purpose, s.intensity.zone) -> s.minutes))
    val tooMuch   = work.groupMapReduce(_._1)(_._2)(_ + _).toList.collect {
      case ((purpose, zone), minutes) if minutes > all * workShare(purpose, zone) + 1e-6 =>
        TooMuchHardWork(week.monday, purpose, minutes, all * workShare(purpose, zone))
    }
    tooLittle.toList ++ tooMuch ++ Option.when(topHeavy)(MoreHardThanModerate(week.monday))

  /** Less in every week of the taper, and 41–60% less in the last full one (§3.3). */
  private def taper: List[BrokenRule] =
    event.toList.flatMap { e =>
      val lastFull = if Season.eventWeekIsShort(e.date) then weeks.size - 2 else weeks.size - 1
      weeks.zipWithIndex.filter((_, i) => i >= lastFull - 1).flatMap { (w, i) =>
        val share = if i >= lastFull then 0.59 else 0.75
        sports.filter(s => w.targets.get(s).fold(0.0)(_.load) > bestBefore(w, s) * share + 1e-6)
          .map(NotTapered(w.monday, _))
      }
    }

  private def aroundEvent: List[BrokenRule] =
    event.toList.flatMap { e =>
      val missing = Option.unless(workouts.exists(w => w.purpose == Purpose.Event && w.day == e.date))(NoEvent(e.date))
      val close   = workouts.filter(w => w.purpose.hard && w.purpose != Purpose.Event && !w.day.isAfter(e.date) &&
        ChronoUnit.DAYS.between(w.day, e.date) < HardBeforeEventDays).map(w => HardTooCloseToEvent(w.day))
      val after   = workouts.filter(_.day.isAfter(e.date)).map(w => AfterTheEvent(w.day))
      missing.toList ++ close ++ after
    }

  private def placed(week: Week): List[BrokenRule] =
    week.workouts.filter(w => w.day.isBefore(week.monday) || w.day.isAfter(week.monday.plusDays(6)))
      .map(w => OutsideItsWeek(w.day))
