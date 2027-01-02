package hart.plan.pyramid

import hart.plan.*
import java.time.{DayOfWeek, LocalDate}
import java.time.temporal.{ChronoUnit, TemporalAdjusters}

/**
 * Pyramid (*Piramida*), the default method: mostly easy, a long session every
 * week, one or two harder days around threshold (PLANNING §5.2).
 *
 * Weeks are made in order, because each depends on those before it: load
 * grows from the best week so far, and the long run from the last 30 days.
 */
final class Pyramid(parameters: PyramidParameters = PyramidParameters()) extends Method:

  import PyramidRules.*

  val id: MethodId = MethodId("pyramid", 1)

  def check(plan: Plan): List[BrokenRule] = PyramidCheck(plan, parameters).broken

  def generate(goal: Goal, inputs: PlanInputs): Either[Refusal, Plan] =
    val start = inputs.from.`with`(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
    refusal(goal, inputs, start).toLeft {
      val event  = eventOf(goal)
      val shapes = event.fold(Season.withoutEvent(start, inputs.weeksAhead, parameters))(e =>
        Season.towards(start, e.date, parameters))
      val made   = Maker(inputs, event, start).make(shapes)
      val phases = shapes.map(_.focus).distinct.map(f =>
        Phase(f, shapes.zip(made.weeks).collect { case (s, w) if s.focus == f => w }))
      val plan =
        Plan(goal, id, inputs, start, event.map(_.date), phases, made.heldBack.map(PlanNote.VolumeHeldBack(_)))
      plan.copy(notes = event.toList.flatMap(eventNotes(_, plan)) ++ plan.notes)
    }

  private def eventOf(goal: Goal): Option[Goal.Event] = goal match
    case e: Goal.Event       => Some(e)
    case Goal.GeneralFitness => None

  private def refusal(goal: Goal, inputs: PlanInputs, start: LocalDate): Option[Refusal] =
    val days    = inputs.availability.count(_._2 >= MinDayMinutes)
    val minutes = inputs.sports.toList.map(weeklyMinutes(inputs, _))
    val forEvent = eventOf(goal).flatMap { e =>
      if !inputs.sports(e.sport) then Some(Refusal.EventSportNotPlanned(e.sport))
      else if e.date.isBefore(start) then Some(Refusal.EventBeforeStart(e.date, start))
      else if expectedMinutes(e).isEmpty then Some(Refusal.EventWithoutSize)
      else None
    }
    if inputs.sports.isEmpty then Some(Refusal.NoSport)
    else if days < MinDays then Some(Refusal.TooFewDays(days, MinDays))
    else if minutes.sum < MinWeeklyMinutes - 1e-6 || minutes.max < MinMinutesInOneSport - 1e-6 then
      Some(Refusal.TooLittleTraining(minutes.sum.toInt, MinWeeklyMinutes))
    else forEvent

  private def eventNotes(event: Goal.Event, plan: Plan): List[PlanNote] =
    val weeks    = Season.fullWeeks(plan.startsOn, event.date)
    val tooClose = Option.when(weeks < MinWeeksToBuild)(PlanNote.EventTooClose(weeks, MinWeeksToBuild))
    val expected = expectedMinutes(event).getOrElse(0)
    val longest  = plan.weeks.flatMap(_.training).filter(_.sport == event.sport).map(_.minutes)
      .maxOption.getOrElse(0.0).toInt
    val short    = Option.when(longest < expected * 0.6)(PlanNote.ShortOfEvent(longest, expected))
    tooClose.toList ++ short

  private final case class Made(weeks: List[Week], best: Map[Sport, Double], heldBack: List[Sport])

  private final class Maker(inputs: PlanInputs, event: Option[Goal.Event], start: LocalDate):

    private val sports   = inputs.sports.toList.sortBy(_.ordinal)
    private val first    = sports.map(s => s -> startLoad(inputs, s)).toMap
    private val limits   = inputs.availability.filter(_._2 >= MinDayMinutes).map((d, m) => (d.getValue - 1) -> m)
    private val sessions = sessionsPerSport
    private val mainSport = event.fold(sports.maxBy(first))(_.sport)

    def make(shapes: List[WeekShape]): Made =
      shapes.foldLeft(Made(Nil, Map.empty, Nil)) { (made, shape) =>
        val wanted  = sports.map(s => s -> wantedLoad(shape, s, made.best.get(s))).toMap
        val trained = builder(shape, wanted, made.weeks.flatMap(_.workouts)).build
        val targets = sports.map { s =>
          val mine    = trained.filter(_.sport == s)
          val planned = mine.map(_.load).sum
          // What the days cannot hold is not asked for.
          s -> WeekTarget(
            if planned < wanted(s) - TargetTolerance then planned else wanted(s),
            math.round(mine.map(_.minutes).sum).toInt)
        }.toMap
        val theEvent = event.filter(e => Season.weeksTo(start, e.date) - 1 == shape.index).map(e =>
          Workout(e.date, e.sport, Purpose.Event, Importance.Key, Sessions.event(e)))
        val total    = targets.values.map(_.load).sum
        val previous = made.weeks.filter(w => isFull(w.kind)).map(_.targetLoad).maxOption
        val kind     = shape.volume match
          case _ if theEvent.isDefined => WeekKind.Event
          case Volume.Taper(_, _)      => WeekKind.Taper
          case Volume.Lighter          => WeekKind.Lighter
          case Volume.Hold             => WeekKind.Holding
          case Volume.Grow if previous.forall(total > _ * 1.005) => WeekKind.Building
          case Volume.Grow             => WeekKind.Holding
        val week = Week(shape.monday, kind, targets, trained ++ theEvent)
        if !isFull(kind) then made.copy(weeks = made.weeks :+ week)
        else
          Made(
            made.weeks :+ week,
            sports.map(s => s -> math.max(targets(s).load, made.best.getOrElse(s, 0.0))).toMap,
            // Judged by the last full week: the long-run rule may hold back the first ones only.
            sports.filter(s => targets(s).load < wanted(s) - TargetTolerance))
      }

    private def isFull(kind: WeekKind) = kind == WeekKind.Building || kind == WeekKind.Holding

    private def wantedLoad(shape: WeekShape, sport: Sport, best: Option[Double]): Double =
      val reached = best.getOrElse(first(sport))
      shape.volume match
        case Volume.Hold            => first(sport)
        case Volume.Lighter         => reached * parameters.lighterShare
        case Volume.Taper(share, _) => reached * share
        case Volume.Grow            =>
          best.fold(first(sport))(b =>
            math.min(
              math.max(b, first(sport)) * (1 + parameters.growth),
              loadCeiling(first(sport), sport, parameters)))

    /**
     * Days are shared in proportion to load, each sport getting at least one.
     * A small volume is not cut into more sessions than it can fill. The
     * event's sport gets two when it can fill them, however little of the
     * training it is: with one there is no room for its race pace.
     */
    private def sessionsPerSport: Map[Sport, Int] =
      val days  = math.min(MaxSessions, limits.size)
      val fills = sports.map(s => s -> math.max(1, (first(s) / LoadPerHour * 60 / 30 + 1e-6).toInt)).toMap
      sports match
        case List(a, b) =>
          def least(s: Sport) = if event.exists(_.sport == s) then math.min(2, fills(s)) else 1
          val forA = math.round(days * first(a) / (first(a) + first(b))).toInt.max(least(a)).min(days - least(b))
          val a1   = math.min(forA, fills(a))
          val b1   = math.min(days - a1, fills(b))
          Map(a -> math.min(days - b1, fills(a)), b -> b1)
        case only => only.map(s => s -> math.min(days, fills(s))).toMap

    private def builder(shape: WeekShape, wanted: Map[Sport, Double], earlier: List[Workout]) =
      val toEvent = event.map(e => ChronoUnit.DAYS.between(shape.monday, e.date).toInt)
      val eventIn = toEvent.filter(_ < 7)
      val runs    = runsBefore(shape.monday, earlier)
      val counts  = eventIn.fold(sessions)(_ => event.fold(sessions)(e =>
        sessions.updated(e.sport, math.max(1, sessions(e.sport) - 1))))
      WeekBuilder(
        monday = shape.monday,
        limits = limits.filter((d, _) => toEvent.forall(d < _)),
        sessions = counts,
        targets = wanted,
        hard = hardSets(shape, counts),
        withLong = shape.volume match
          case Volume.Taper(_, long) => long
          case _                     => true,
        lastHard = toEvent.fold(6)(_ - HardBeforeEventDays),
        runLimit = runs.limit,
        firstRuns = runs.first,
        before = earlier.find(_.day == shape.monday.minusDays(1)).map(_.purpose),
        mainSport = mainSport)

    /** @param first no earlier run counts on the week's last day, so its own runs must limit each other */
    private final case class RunsBefore(limit: Double, first: Boolean)

    /**
     * The longest run each day of the week allows, by the runs of the 30 days
     * before that day, and of those the least: one limit that holds all week.
     */
    private def runsBefore(monday: LocalDate, earlier: List[Workout]): RunsBefore =
      val done = inputs.recent.runs.filter(_.day.isBefore(start)).map(r => r.day -> r.seconds / 60.0) ++
        earlier.filter(_.sport == Sport.Running).map(w => w.day -> w.minutes)
      def counting(day: LocalDate) =
        done.collect { case (d, minutes) if !d.isBefore(day.minusDays(RunWindowDays)) && minutes > 0 => minutes }
      val days = List.tabulate(7)(i => monday.plusDays(i))
      RunsBefore(days.map(d => runLimit(counting(d))).min, counting(days.last).isEmpty)

    /**
     * The hard sessions to try for, best first. Towards an event its own sport's
     * main session comes before everything, a second hard day included. Without
     * one the two sports take turns, and share the weeks that have two.
     */
    private def hardSets(shape: WeekShape, counts: Map[Sport, Int]): List[List[Sessions.Wanted]] =
      val turn   = event.fold(sports.drop(shape.index % sports.size) ++ sports.take(shape.index % sports.size))(
        e => e.sport :: sports.filter(_ != e.sport))
      val others = turn.drop(1)
      val near   = shape.focus == Focus.Specific || shape.focus == Focus.Taper
      def main(s: Sport) =
        val towards = event.filter(e => near && e.sport == s)
        Sessions.Wanted(s, if towards.isDefined then Purpose.EventPace else Purpose.Threshold,
          shape.focus == Focus.Base || shape.focus == Focus.Maintain, uphill = false, towards)
      def second(s: Sport) =
        Sessions.Wanted(s, Purpose.Intervals, shortRepeats = false,
          // By pairs of weeks, as the sports already swap every week.
          uphill = !near && shape.index / 2 % 2 == 0, event = None)

      val same  = turn.filter(counts(_) >= 4).map(s => List(main(s), second(s)))
      val mixed =
        if turn.forall(counts(_) >= 2) then others.flatMap(o =>
          List(List(main(turn.head), second(o)), List(main(o), second(turn.head))))
        else Nil
      val ones  = turn.filter(counts(_) >= 2).map(s => List(main(s)))
      val pairs = if limits.size < 4 then Nil else if event.isDefined then same ++ mixed else mixed ++ same
      shape.hardDays match
        case 0 => Nil
        case 1 => ones
        case _ =>
          val (specific, rest) = (pairs ++ ones).partition(set => event.forall(e => set.contains(main(e.sport))))
          specific ++ rest
