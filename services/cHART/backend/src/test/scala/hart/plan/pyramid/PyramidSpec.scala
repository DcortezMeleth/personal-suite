package hart.plan.pyramid

import hart.metrics.RunLength
import hart.plan.*
import java.time.{DayOfWeek, LocalDate}
import java.time.DayOfWeek.*
import java.time.temporal.ChronoUnit
import org.scalatest.funsuite.AnyFunSuite
import scala.jdk.CollectionConverters.*

/** All inputs are invented. */
class PyramidSpec extends AnyFunSuite:

  private val monday  = LocalDate.parse("2027-01-04")
  private val pyramid = Pyramid()

  private val running = Set(Sport.Running)
  private val cycling = Set(Sport.Cycling)
  private val both    = Set(Sport.Running, Sport.Cycling)

  private val fiveDays = Map(TUESDAY -> 75, WEDNESDAY -> 60, THURSDAY -> 75, SATURDAY -> 75, SUNDAY -> 180)
  private val sixDays  = Map(
    TUESDAY -> 90, WEDNESDAY -> 90, THURSDAY -> 90, FRIDAY -> 90, SATURDAY -> 180, SUNDAY -> 240)
  private val threeDays = Map(TUESDAY -> 60, THURSDAY -> 60, SUNDAY -> 120)

  /** One run so many days before the plan, or none. */
  private def ran(minutes: Int, daysBefore: Int = 1): List[RunLength] =
    Option.when(minutes > 0)(RunLength(monday.minusDays(daysBefore), minutes * 60, None)).toList

  private def inputs(
      sports: Set[Sport],
      hours: Double = 5,
      days: Map[DayOfWeek, Int] = sixDays,
      longestRun: Int = 90,
      weeks: Int = 24) =
    PlanInputs(sports, days,
      RecentTraining(sports.map(_ -> List.fill(4)(hours / sports.size)).toMap, ran(longestRun)), monday, weeks)

  private def event(sport: Sport, weeks: Int, on: DayOfWeek = SUNDAY, minutes: Int = 120): Goal.Event =
    new Goal.Event(sport, monday.plusWeeks(weeks - 1L).plusDays(on.getValue - 1L), None, Some(minutes))

  private def plan(goal: Goal, in: PlanInputs): Plan =
    pyramid.generate(goal, in).fold(r => fail(s"refused: $r"), identity)

  private def full(plan: Plan) =
    plan.weeks.filter(w => w.kind == WeekKind.Building || w.kind == WeekKind.Holding)

  /** What is wrong with a plan: its own rules, and the most important said again without the checker. */
  private def wrong(plan: Plan): List[String] =
    val training = plan.weeks.flatMap(_.training)
    val hard     = plan.workouts.filter(_.purpose.hard).map(_.day)
    val started  = plan.inputs.sports.toList.map(s => PyramidRules.startLoad(plan.inputs, s)).sum
    val runs     = training.filter(_.sport == Sport.Running).map(w => w.day -> w.minutes)
    val history  = plan.inputs.recent.runs.map(r => r.day -> r.seconds / 60.0) ++ runs
    val jumps    = runs.filter { (day, minutes) =>
      val before = history.filter((d, _) => d.isBefore(day) && ChronoUnit.DAYS.between(d, day) <= 30).map(_._2)
      minutes > (if before.isEmpty then 30.0 else before.max * 1.1) + 1e-6
    }
    val tooHard  = plan.weeks.flatMap { w =>
      val all = w.training.map(_.minutes).sum
      w.training.filter(_.purpose.hard).filter { x =>
        val work  = x.steps.filter(_.role == StepRole.Work)
        val share = x.purpose match
          case Purpose.Intervals                                             => 0.045
          case Purpose.EventPace if work.exists(_.intensity.zone == Zone.Hard) => 0.05
          case _                                                             => 0.08
        work.map(_.minutes).sum > all * share + 1e-6
      }
    }
    def when(bad: Boolean)(what: => String) = Option.when(bad)(what).toList
    pyramid.check(plan).map(_.toString) ++
      when(training.map(_.day).distinct.size != training.size)("two workouts on a day") ++
      when(hard.exists(d => hard.contains(d.plusDays(1))))("hard days in a row") ++
      training.filter(w => w.minutes > plan.inputs.availability.getOrElse(w.day.getDayOfWeek, 0))
        .map(w => s"no room for $w") ++
      jumps.map((day, minutes) => s"a run of $minutes min on $day is too long") ++
      when(training.exists(_.minutes < 1))("a workout of no length") ++
      tooHard.map(w => s"too much hard work for its week: $w") ++
      when(plan.weeks.exists(_.targetLoad > started * 1.5 + 1e-6))("more than 1.5 times the start") ++
      full(plan).flatMap(w =>
        when(!w.training.exists(_.purpose == Purpose.Long))(s"no long session: ${w.monday}") ++
          when(w.training.size < 3)(s"fewer than three sessions: ${w.monday}"))

  private def holds(plan: Plan): Unit =
    val found = wrong(plan)
    assert(found == Nil, s"${plan.goal} ${plan.inputs}")

  // ---- The three sports, the three goals ------------------------------------

  for
    (name, sports) <- List("running" -> running, "cycling" -> cycling, "both" -> both)
    days           <- List(threeDays, fiveDays, sixDays)
  do
    val main = if sports == cycling then Sport.Cycling else Sport.Running

    test(s"$name on ${days.size} days: an event in 12 weeks has every phase and a taper") {
      val made = plan(event(main, 12), inputs(sports, days = days))
      holds(made)
      assert(made.phases.map(p => p.focus -> p.weeks.size) ==
        List(Focus.Base -> 4, Focus.Build -> 4, Focus.Specific -> 2, Focus.Taper -> 2))
      assert(made.endsOn.contains(made.workouts.last.day))
      assert(made.workouts.last.purpose == Purpose.Event)
      assert(!made.notes.exists { case PlanNote.EventTooClose(_, _) => true; case _ => false })
      assert(full(made).forall(_.training.exists(_.purpose.hard)))
    }

    test(s"$name on ${days.size} days: an event in 4 weeks only maintains and tapers, and says so") {
      val made = plan(event(main, 4), inputs(sports, days = days))
      holds(made)
      assert(made.notes.contains(PlanNote.EventTooClose(4, 8)))
      assert(made.phases.map(p => p.focus -> p.weeks.size) == List(Focus.Maintain -> 2, Focus.Taper -> 2))
      assert(made.weeks.map(_.kind) ==
        List(WeekKind.Holding, WeekKind.Holding, WeekKind.Taper, WeekKind.Event))
    }

    test(s"$name on ${days.size} days: without an event, cycles of three weeks and a lighter one") {
      val made = plan(Goal.GeneralFitness, inputs(sports, hours = days.size, days = days, weeks = 48))
      holds(made)
      assert(made.endsOn.isEmpty)
      assert(made.phases.map(_.focus) == List(Focus.Cycle))
      assert(made.weeks.zipWithIndex.forall((w, i) => (w.kind == WeekKind.Lighter) == (i % 4 == 3)))
      // It grows, reaches a ceiling, and stays there.
      val loads = full(made).map(_.targetLoad)
      assert(loads.max > loads.head)
      assert(full(made).takeRight(6).forall(_.kind == WeekKind.Holding))
    }

  test("the rules hold for every mix of sports, days, volume and date") {
    val dayOptions = List(
      threeDays, fiveDays, sixDays,
      Map(FRIDAY -> 60, SATURDAY -> 150, SUNDAY -> 60),
      Map(SATURDAY -> 120, SUNDAY -> 120, MONDAY -> 60),
      Map(MONDAY -> 45, TUESDAY -> 45, WEDNESDAY -> 45, THURSDAY -> 45),
      Map(MONDAY -> 30, WEDNESDAY -> 30, FRIDAY -> 30, SATURDAY -> 30, SUNDAY -> 150),
      DayOfWeek.values.map(_ -> 60).toMap,
      DayOfWeek.values.map(_ -> 300).toMap)
    val cases =
      for
        days    <- dayOptions
        hours   <- List(2.0, 4.5, 11.0).flatMap(h =>
          List(Map(Sport.Running -> h), Map(Sport.Cycling -> h), Map(Sport.Running -> h, Sport.Cycling -> 0.0),
            Map(Sport.Running -> h * 0.4, Sport.Cycling -> h * 0.9)))
        (longest, ago) <- List((0, 0), (1, 2), (9, 3), (20, 26), (45, 1), (150, 20))
        in       = PlanInputs(hours.keySet, days,
          RecentTraining(hours.view.mapValues(List.fill(4)(_)).toMap, ran(longest, ago)), monday, 24)
        goal    <- Goal.GeneralFitness ::
          (for
            weeks <- List(1, 2, 3, 7, 9, 10, 11, 16, 23)
            on     = DayOfWeek.of(1 + (weeks * 3 + days.size + longest) % 7)
            sport <- hours.keys.toList
          yield event(sport, weeks, on, if weeks % 2 == 0 then 45 else 240))
      yield goal -> in
    // Thousands of plans that do not depend on each other, so side by side.
    val found = cases.asJava.parallelStream()
      .map((goal, in) => wrong(plan(goal, in)).map(w => s"$w: $goal $in"))
      .toList.asScala.toList.flatten
    assert(found.isEmpty, found.take(3))
  }

  // ---- PLANNING §5.3 and §5.4 ------------------------------------------------

  test("the week of PLANNING §5.3: load 340 on five days, in the build phase") {
    val in    = inputs(running, hours = 340 / 47.0 / math.pow(1.04, 3), days = fiveDays, longestRun = 165)
    val made  = plan(event(Sport.Running, 12), in)
    val week  = made.phases.find(_.focus == Focus.Build).get.weeks.head
    val byDay = week.workouts.map(w => w.day.getDayOfWeek -> w).toMap
    assert(math.abs(week.targetLoad - 340) < 1)
    assert(week.workouts.map(w => (w.day.getDayOfWeek, w.purpose, w.importance)) == List(
      (TUESDAY, Purpose.Threshold, Importance.Key),
      (WEDNESDAY, Purpose.Easy, Importance.Optional),
      (THURSDAY, Purpose.Intervals, Importance.Supporting),
      (SATURDAY, Purpose.Easy, Importance.Optional),
      (SUNDAY, Purpose.Long, Importance.Key)))

    def work(w: Workout) = w.steps.filter(s => s.role == StepRole.Work)
    assert(work(byDay(TUESDAY)).map(_.minutes) == List.fill(4)(8.0))
    assert(work(byDay(THURSDAY)).map(_.minutes) == List.fill(9)(2.0))
    assert(work(byDay(THURSDAY)).forall(_.uphill))
    assert(work(byDay(SATURDAY)).count(_.intensity == Intensity.Hard) == 6)

    // The loads in the document. Its easy runs are 32 and 43; here they are of even length.
    val documented = List(List(TUESDAY) -> 75, List(THURSDAY) -> 65, List(SUNDAY) -> 125, List(WEDNESDAY, SATURDAY) -> 75)
    documented.foreach((days, load) => assert(math.abs(days.map(byDay(_).load).sum - load) <= 3, s"$days"))
  }

  test("the plan of PLANNING §5.4: sixteen weeks from a steady 250") {
    val wide  = DayOfWeek.values.filter(_ != MONDAY).map(_ -> 240).toMap
    val made  = plan(event(Sport.Running, 16), inputs(running, hours = 250 / 47.0, days = wide, longestRun = 150))
    val loads = made.weeks.map(w => (math.round(w.targetLoad / 5) * 5).toInt)
    holds(made)
    assert(loads == List(250, 260, 270, 190, 280, 290, 305, 215, 315, 330, 340, 240, 355, 370, 260, 165))
    assert(made.phases.map(p => p.focus -> p.weeks.size) ==
      List(Focus.Base -> 8, Focus.Build -> 4, Focus.Specific -> 2, Focus.Taper -> 2))
    assert(made.weeks.zipWithIndex.collect { case (w, i) if w.kind == WeekKind.Lighter => i + 1 } == List(4, 8, 12))

    // METRICS §3's model over those weeks, each spread evenly over its days.
    val (_, _, atWeekEnd) = loads.foldLeft((250 / 7.0, 250 / 7.0, List.empty[(Long, Long)])) {
      case ((fitness, fatigue, done), load) =>
        val (f, t) = (1 to 7).foldLeft((fitness, fatigue)) { case ((f, t), _) =>
          (f + (load / 7.0 - f) / 42, t + (load / 7.0 - t) / 7)
        }
        (f, t, done :+ (math.round(f), math.round(f - t)))
    }
    assert(atWeekEnd.map(_._1) == List(36, 36, 36, 35, 36, 37, 38, 37, 38, 39, 41, 40, 41, 43, 42, 39))
    assert(atWeekEnd.map(_._2) == List(0, -1, -2, 4, -1, -3, -5, 2, -4, -6, -7, 1, -5, -8, 1, 10))
  }

  // ---- What the workouts are for ----------------------------------------------

  test("one hard day in the base and two in the build, for running five days a week") {
    val made = plan(event(Sport.Running, 16), inputs(running, hours = 6, days = fiveDays))
    def hardDays(focus: Focus) =
      made.phases.filter(_.focus == focus).flatMap(_.weeks).filter(w => full(made).contains(w))
        .map(_.training.count(_.purpose.hard)).distinct
    assert(hardDays(Focus.Base) == List(1))
    assert(hardDays(Focus.Build) == List(2))
    assert(hardDays(Focus.Specific) == List(2))
    assert(made.phases.find(_.focus == Focus.Specific).get.weeks.flatMap(_.training)
      .exists(_.purpose == Purpose.EventPace))
  }

  test("threshold work comes in short pieces in the base and in longer ones in the build") {
    val made = plan(event(Sport.Running, 16), inputs(running, hours = 6, days = fiveDays))
    def pieces(focus: Focus) =
      made.phases.filter(_.focus == focus).flatMap(_.weeks).flatMap(_.training)
        .filter(_.purpose == Purpose.Threshold).flatMap(_.steps).filter(_.role == StepRole.Work).map(_.minutes)
    assert(pieces(Focus.Base).max <= 8)
    assert(pieces(Focus.Build).min >= 8)
  }

  test("without an event, hard days go one in the first cycle, two in the next") {
    val made = plan(Goal.GeneralFitness, inputs(running, hours = 6))
    assert(made.weeks.map(_.training.count(_.purpose.hard)).take(8) == List(1, 1, 1, 1, 2, 2, 2, 1))
  }

  test("an event of an hour or less gets more hard work at the end") {
    def hardIn(minutes: Int) =
      plan(event(Sport.Running, 16, minutes = minutes), inputs(running, hours = 6))
        .phases.find(_.focus == Focus.Specific).get.weeks.flatMap(_.training).map(_.minutesIn(Zone.Hard)).sum
    assert(hardIn(45) > hardIn(120))
  }

  test("both sports share the long sessions and take turns at the hard ones") {
    val made = plan(Goal.GeneralFitness, inputs(both, hours = 8))
    full(made).foreach { w =>
      assert(w.training.filter(_.purpose == Purpose.Long).map(_.sport).toSet == both)
      assert(both.forall(w.targets(_).load > 0))
    }
    assert(made.weeks.take(2).flatMap(_.training).filter(_.purpose.hard).map(_.sport).toSet == both)
    assert(full(made).filter(_.training.count(_.purpose.hard) == 2)
      .forall(_.training.filter(_.purpose.hard).map(_.sport).toSet == both))
  }

  test("easy work is guided by heart rate, threshold runs by pace, threshold rides by heart rate") {
    val made = plan(Goal.GeneralFitness, inputs(both, hours = 8))
    made.workouts.filter(_.purpose == Purpose.Threshold).foreach { w =>
      w.steps.foreach(s => (s.role, w.sport, s.guide) match
        case (StepRole.Work, Sport.Running, Guide.Pace(_, _))      => succeed
        case (StepRole.Work, Sport.Cycling, Guide.HeartRate(_, _)) => succeed
        case (role, _, Guide.HeartRate(_, to)) if role != StepRole.Work => assert(to <= 88)
        case other                                                 => fail(s"$other"))
    }
  }

  // ---- Where it starts ---------------------------------------------------------

  test("it starts from the average of the last four weeks, each sport from its own") {
    val recent = RecentTraining(
      Map(Sport.Running -> List(20, 2, 4, 3, 3), Sport.Cycling -> List(5, 5, 5, 5)), ran(75))
    val made   = plan(Goal.GeneralFitness, inputs(both).copy(recent = recent))
    val first  = made.weeks.head.targets
    assert(math.abs(first(Sport.Running).load - 3 * 47) < 1e-6)
    assert(math.abs(first(Sport.Cycling).load - 5 * 47) < 1e-6)
  }

  private def runsOf(plan: Plan) = plan.weeks.flatMap(_.training).filter(_.sport == Sport.Running)

  test("after short runs the next ones are at most 10% longer, not half an hour at once") {
    val made = plan(Goal.GeneralFitness, inputs(running, hours = 2, longestRun = 20))
    holds(made)
    assert(runsOf(made).filter(_.day.isBefore(monday.plusWeeks(1))).map(_.minutes).max == 22)
    // The checker does not take half an hour for granted either.
    val half = changed(made, 0)(w => w.copy(workouts = w.workouts.map(x =>
      if x.purpose == Purpose.Long then x.copy(blocks = Sessions.easy(30)) else x)))
    assert(pyramid.check(half).exists { case BrokenRule.RunTooLong(_, 30, allowed) => allowed < 30; case _ => false })
  }

  test("very short runs grow too, by 10% at most, until they are ordinary ones") {
    for seconds <- List(50, 9 * 60, 10 * 60 + 59) do
      val in   = inputs(running, hours = 4, weeks = 52)
      val made = plan(Goal.GeneralFitness,
        in.copy(recent = in.recent.copy(runs = List(RunLength(monday.minusDays(1), seconds, None)))))
      assert(pyramid.check(made) == Nil)
      assert(made.weeks.forall(_.training.forall(_.minutes > 0)))
      val longest = made.weeks.map(_.training.map(_.minutes).max)
      assert(longest.head * 60 > seconds && longest.head * 60 <= seconds * 1.1 + 1e-6)
      assert(longest.max >= 60, s"from $seconds seconds")
  }

  test("with no run in the last 30 days, the first is half an hour at most and the rest follow from it") {
    val made = plan(Goal.GeneralFitness, inputs(running, longestRun = 0))
    holds(made)
    assert(runsOf(made).head.minutes <= 30)
  }

  test("a long run counts for 30 days from its own day, not from the start of the plan") {
    def made(daysBefore: Int) =
      val in = inputs(running, hours = 6)
      plan(Goal.GeneralFitness, in.copy(recent = in.recent.copy(runs = ran(60) ++ ran(150, daysBefore))))
    val (old, fresh) = (made(29), made(1))
    List(old, fresh).foreach(holds)
    def longest(p: Plan) = p.weeks.head.training.map(_.minutes).max
    assert(longest(old) <= 66)
    assert(longest(fresh) > 66)
    // The same workouts with the older run: the checker goes by its day as well.
    val moved = fresh.copy(inputs = old.inputs)
    assert(pyramid.check(moved).exists { case BrokenRule.RunTooLong(_, _, 66) => true; case _ => false })
  }

  test("an event in the sport done less still gets the hard days") {
    val in = inputs(both).copy(recent = RecentTraining(
      Map(Sport.Running -> List.fill(4)(2.0), Sport.Cycling -> List.fill(4)(4.0)), ran(75)))
    val made = plan(event(Sport.Running, 12), in)
    holds(made)
    val specific = made.phases.find(_.focus == Focus.Specific).get.weeks
    assert(specific.forall(_.training.count(_.sport == Sport.Running) == 2))
    assert(specific.forall(_.training.exists(w => w.sport == Sport.Running && w.purpose == Purpose.EventPace)))
  }

  test("on three days an event in the sport done less gets two of them, one at its pace") {
    for (sport, other) <- List(Sport.Running -> Sport.Cycling, Sport.Cycling -> Sport.Running) do
      val days = Map(TUESDAY -> 180, THURSDAY -> 180, SUNDAY -> 240)
      val made = plan(event(sport, 12), inputs(both, days = days).copy(recent = RecentTraining(
        Map(sport -> List.fill(4)(2.0), other -> List.fill(4)(4.0)), ran(120))))
      holds(made)
      made.phases.find(_.focus == Focus.Specific).get.weeks.foreach { w =>
        assert(w.training.count(_.sport == sport) == 2)
        assert(w.training.exists(x => x.sport == sport && x.purpose == Purpose.EventPace))
        assert(w.training.exists(_.sport == other))
      }
  }

  test("three days of a small volume are still long, threshold and easy") {
    val days = Map(TUESDAY -> 180, THURSDAY -> 180, SUNDAY -> 240)
    for
      sports <- List(running, cycling)
      tenths <- 20 to 45 // beyond that an easy run reaches its own ceiling
    do
      val made = plan(Goal.GeneralFitness, inputs(sports, hours = tenths / 10.0, days = days, longestRun = 150))
      holds(made)
      assert(made.weeks.head.training.map(_.purpose).toSet ==
        Set(Purpose.Long, Purpose.Threshold, Purpose.Easy), s"$sports ${tenths / 10.0} h")
      // Nothing is taken off the usual volume to get there.
      assert(math.abs(made.weeks.head.targetLoad - tenths / 10.0 * 47) < 1e-6)
  }

  test("hard work keeps to its share of a week the days cut short") {
    val days = Map(TUESDAY -> 30, THURSDAY -> 30, SUNDAY -> 30)
    val made = plan(Goal.GeneralFitness, inputs(cycling, hours = 2, days = days))
    holds(made)
    val week = made.weeks.head.training
    val work = week.filter(_.purpose.hard).flatMap(_.steps).filter(_.role == StepRole.Work).map(_.minutes).sum
    assert(work > 0 && work <= week.map(_.minutes).sum * 0.08)
    // The checker knows the share as well.
    val more = changed(made, 0)(w => w.copy(workouts = w.workouts.map(x =>
      if x.purpose == Purpose.Threshold then x.copy(blocks = x.blocks ++ x.blocks) else x)))
    assert(pyramid.check(more).exists { case BrokenRule.TooMuchHardWork(_, Purpose.Threshold, _, _) => true; case _ => false })
  }

  test("a long run stays within half of its sport's week when the other sport takes the other long day") {
    val days = Map(MONDAY -> 30, TUESDAY -> 30, WEDNESDAY -> 30, SATURDAY -> 180, SUNDAY -> 180)
    val made = plan(Goal.GeneralFitness, inputs(both, days = days).copy(recent = RecentTraining(
      Map(Sport.Running -> List.fill(4)(8.0), Sport.Cycling -> List.fill(4)(3.0)), ran(150))))
    holds(made)
    made.weeks.foreach { w =>
      val runs = w.training.filter(_.sport == Sport.Running)
      assert(runs.size == 4)
      assert(runs.filter(_.purpose == Purpose.Long).map(_.load).sum <= runs.map(_.load).sum / 2 + 1e-6)
    }
  }

  test("a plan starts on a Monday, today if it is one") {
    assert(plan(Goal.GeneralFitness, inputs(running)).startsOn == monday)
    assert(plan(Goal.GeneralFitness, inputs(running).copy(from = monday.minusDays(6))).startsOn == monday)
  }

  test("a longer look ahead leaves the weeks already made as they were") {
    val short = plan(Goal.GeneralFitness, inputs(both, weeks = 6))
    val long  = plan(Goal.GeneralFitness, inputs(both, weeks = 20))
    assert(long.weeks.take(6) == short.weeks)
  }

  test("days too short for the volume hold it back, and the plan says so") {
    val made = plan(Goal.GeneralFitness, inputs(running, hours = 8, days = threeDays))
    holds(made)
    assert(made.notes.contains(PlanNote.VolumeHeldBack(Sport.Running)))
  }

  test("an event far longer than any session is pointed out") {
    val marathon = Goal.Event(Sport.Running, monday.plusWeeks(15).plusDays(6), Some(42195), None)
    val made     = plan(marathon, inputs(running, hours = 3, longestRun = 60))
    assert(made.notes.exists { case PlanNote.ShortOfEvent(_, 253) => true; case _ => false })
  }

  test("an event early in the week still gets a whole taper week before it") {
    val made = plan(event(Sport.Running, 13, MONDAY), inputs(running))
    holds(made)
    assert(made.weeks.takeRight(3).map(_.kind) == List(WeekKind.Taper, WeekKind.Taper, WeekKind.Event))
    val best = full(made).map(_.targetLoad).max
    assert(made.weeks(made.weeks.size - 2).targetLoad <= best * 0.59)
  }

  test("it refuses what the method does not fit, and says why") {
    def refused(goal: Goal, in: PlanInputs) = pyramid.generate(goal, in).left.toOption
    val general = Goal.GeneralFitness
    assert(refused(general, inputs(Set.empty)).contains(Refusal.NoSport))
    assert(refused(general, inputs(running, days = Map(MONDAY -> 60, SUNDAY -> 90, FRIDAY -> 20)))
      .contains(Refusal.TooFewDays(2, 3)))
    assert(refused(general, inputs(running, hours = 1)).contains(Refusal.TooLittleTraining(60, 120)))
    assert(refused(event(Sport.Cycling, 12), inputs(running)).contains(Refusal.EventSportNotPlanned(Sport.Cycling)))
    val past = event(Sport.Running, 0)
    assert(refused(past, inputs(running)).contains(Refusal.EventBeforeStart(past.date, monday)))
    assert(refused(Goal.Event(Sport.Running, monday.plusWeeks(12), None, None), inputs(running))
      .contains(Refusal.EventWithoutSize))
  }

  // ---- The checker notices ------------------------------------------------------

  private def changed(plan: Plan, at: Int)(change: Week => Week): Plan =
    val monday = plan.weeks(at).monday
    plan.copy(phases = plan.phases.map(p => p.copy(weeks = p.weeks.map(w => if w.monday == monday then change(w) else w))))

  private def move(plan: Plan, purpose: Purpose, to: DayOfWeek): Plan =
    changed(plan, 0) { w =>
      val from = w.workouts.find(_.purpose == purpose).get.day
      val day  = w.monday.plusDays(to.getValue - 1L)
      w.copy(workouts = w.workouts.map(x =>
        if x.day == from then x.copy(day = day) else if x.day == day then x.copy(day = from) else x))
    }

  test("check sees a hard day moved beside the long run, and one on a day off") {
    val made = plan(Goal.GeneralFitness, inputs(running))
    assert(pyramid.check(move(made, Purpose.Threshold, SATURDAY)).exists {
      case BrokenRule.HardBesideLong(_, _) => true; case _ => false
    })
    assert(pyramid.check(move(made, Purpose.Threshold, MONDAY)).contains(BrokenRule.DayNotAvailable(monday)))
  }

  test("check sees two hard days in a row across two weeks and two sports") {
    val made = plan(Goal.GeneralFitness, inputs(both))
    def hard(day: LocalDate, sport: Sport) =
      Workout(day, sport, Purpose.Threshold, Importance.Key, Sessions.easy(30))
    val sunday = monday.plusDays(6)
    val bad    = changed(changed(made, 0)(w => w.copy(workouts = w.workouts.filter(_.day != sunday) :+ hard(sunday, Sport.Running))), 1)(
      w => w.copy(workouts = w.workouts.filter(_.day != w.monday) :+ hard(w.monday, Sport.Cycling)))
    assert(pyramid.check(bad).contains(BrokenRule.HardDaysInARow(sunday, sunday.plusDays(1))))
  }

  test("check sees a run that is too long, a week off its target, and growth that is too fast") {
    val made  = plan(Goal.GeneralFitness, inputs(running))
    val long  = changed(made, 0)(w => w.copy(workouts = w.workouts.map(x =>
      if x.purpose == Purpose.Long then x.copy(blocks = Sessions.easy(150)) else x)))
    val found = pyramid.check(long)
    assert(found.exists { case BrokenRule.RunTooLong(_, 150, 99) => true; case _ => false })
    assert(found.exists { case BrokenRule.OffTarget(_, Sport.Running, _, _) => true; case _ => false })
    val fast = changed(made, 1)(w => w.copy(targets = w.targets.view.mapValues(t => t.copy(load = t.load * 1.2)).toMap))
    assert(pyramid.check(fast).exists { case BrokenRule.GrowsTooFast(_, _, _, _) => true; case _ => false })
  }

  test("check sees a missing event, no lighter week, and a taper that is not one") {
    val made = plan(event(Sport.Running, 12), inputs(running))
    val gone = made.copy(phases = made.phases.map(p => p.copy(weeks = p.weeks.map(w => w.copy(workouts = w.training)))))
    assert(pyramid.check(gone).contains(BrokenRule.NoEvent(made.endsOn.get)))
    val never = changed(made, 3)(_.copy(kind = WeekKind.Building))
    assert(pyramid.check(never).contains(BrokenRule.NoLighterWeek(made.weeks(3).monday)))
    val heavy = changed(made, 11)(w => w.copy(targets = made.weeks(9).targets))
    assert(pyramid.check(heavy).contains(BrokenRule.NotTapered(made.weeks(11).monday, Sport.Running)))
    assert(ChronoUnit.DAYS.between(made.startsOn, made.endsOn.get) == 83)
  }
