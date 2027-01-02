package hart.plan.pyramid

import hart.plan.*

/** What Pyramid's workouts consist of. Sizes start from ASSISTANT §3.4's table. */
private[pyramid] object Sessions:

  /** A hard session before it has a day. */
  final case class Hard(sport: Sport, purpose: Purpose, zone: Zone, blocks: List[Block], workMinutes: Int):
    private val steps   = blocks.flatMap(_.flat)
    val minutes: Double = steps.map(_.seconds).sum / 60.0
    val load: Double    = steps.map(_.load).sum

  /** What kind of hard session a week wants, before its size is known. */
  final case class Wanted(
      sport: Sport,
      purpose: Purpose,
      shortRepeats: Boolean,
      uphill: Boolean,
      event: Option[Goal.Event])

  private val StrideCount = 6

  val StridesMinutes: Double = StrideCount / 3.0
  /** What strides add to an easy run of the same length. */
  val StridesLoad: Double = Intensity.Hard.load(StridesMinutes) - Intensity.Easy.load(StridesMinutes)
  /** The shortest run strides go into. */
  val StridesFrom = 35

  private def time(minutes: Double) = Extent.Time(math.round(minutes * 60).toInt)

  private def easyGuide = Guide.HeartRate(70, 88)

  private def easyStep(role: StepRole, minutes: Double) =
    Step(role, time(minutes), Intensity.Easy, easyGuide)

  def easy(minutes: Double): List[Block] = List(Block(1, List(easyStep(StepRole.Work, minutes))))

  /** An easy run with six short, relaxed accelerations near its end. */
  def easyWithStrides(minutes: Double): List[Block] =
    val stride = Step(StepRole.Work, Extent.Time(20), Intensity.Hard, Guide.Effort(7, 8))
    List(
      Block(1, List(easyStep(StepRole.Work, minutes - StrideCount * 4 / 3.0))),
      Block(StrideCount, List(stride, easyStep(StepRole.Recovery, 1))))

  def eventIntensity(event: Goal.Event): Intensity =
    val minutes = PyramidRules.expectedMinutes(event).getOrElse(120)
    if minutes <= 60 then Intensity.Hard
    else if minutes <= 180 then Intensity.Event
    else Intensity.LongEvent

  private def eventGuide(event: Goal.Event): Guide =
    (event.sport, eventIntensity(event)) match
      case (Sport.Running, Intensity.Hard)      => Guide.Pace(100, 106)
      case (Sport.Running, Intensity.LongEvent) => Guide.Pace(85, 93)
      case (Sport.Running, _)                   => Guide.Pace(94, 99)
      case (Sport.Cycling, Intensity.Hard)      => Guide.HeartRate(98, 104)
      case (Sport.Cycling, Intensity.LongEvent) => Guide.HeartRate(80, 89)
      case (Sport.Cycling, _)                   => Guide.HeartRate(89, 95)

  def event(event: Goal.Event): List[Block] =
    val seconds = PyramidRules.expectedMinutes(event).getOrElse(0) * 60
    val extent  = event.distanceMetres.fold(Extent.Time(seconds))(Extent.Distance(_, seconds))
    List(Block(1, List(Step(StepRole.Work, extent, eventIntensity(event), eventGuide(event)))))

  /**
   * The sizes a hard session may have in a week of so many minutes, best
   * first. Repeats go before the warm-up is shortened (ASSISTANT F1). Empty
   * when the week is too small for one: the work never takes more than its
   * share of the week, so a small week gets short repeats.
   */
  def sizes(wanted: Wanted, weekMinutes: Double): List[Hard] =
    val run = wanted.sport == Sport.Running
    val zone   = wanted.event.filter(_ => wanted.purpose == Purpose.EventPace).fold(Zone.Moderate)(eventIntensity(_).zone)
    val budget = weekMinutes * PyramidRules.workShare(wanted.purpose, zone)
    val (lengths, times, rest) = wanted.purpose match
      case Purpose.Intervals if wanted.uphill && run => (List(2), 5 to 10, 2)
      case Purpose.Intervals if run                  => (List(3, 4), 3 to 6, 2)
      case Purpose.Intervals                         => (List(4), 3 to 6, 3)
      case Purpose.EventPace if wanted.event.exists(PyramidRules.isShort) =>
        (if budget < 9 then List(1, 2) else List(3, 4, 5), 3 to 5, if run then 2 else 3)
      case _ =>
        val lengths =
          if budget < 10 then List(2, 3, 4)
          else if run then List(5, 6, 8) ++ (if wanted.shortRepeats then Nil else List(10, 12))
          else List(5, 6, 8, 10) ++ (if wanted.shortRepeats then Nil else List(12, 15))
        (lengths, 2 to 5, if run then 2 else 3)

    val repeats =
      (for
        length <- lengths
        n      <- times
        if length * n <= math.min(budget, 45)
      yield (n, length)).sortBy { (n, length) =>
        // After the base, threshold work comes in longer pieces where the week has room for them.
        val tooShort = wanted.purpose != Purpose.Intervals && !wanted.shortRepeats && length < 8
        (tooShort, -n * length, -length)
      }

    val (intensity, guide) = (wanted.purpose, wanted.event) match
      case (Purpose.EventPace, Some(e))         => (eventIntensity(e), eventGuide(e))
      case (Purpose.Intervals, _) if wanted.uphill || !run =>
        (Intensity.Hard, Guide.Effort(8, 9))
      case (Purpose.Intervals, _)               => (Intensity.Hard, Guide.Pace(104, 110))
      case _ if run                             => (Intensity.Threshold, Guide.Pace(97, 101))
      case _                                    => (Intensity.Threshold, Guide.HeartRate(95, 100))

    for
      (warmUp, coolDown) <- List((15, 10), (10, 5))
      (n, length)        <- repeats
    yield
      val work = Step(StepRole.Work, time(length), intensity, guide, wanted.uphill)
      Hard(
        wanted.sport,
        wanted.purpose,
        intensity.zone,
        List(
          Block(1, List(easyStep(StepRole.WarmUp, warmUp))),
          Block(n - 1, List(work, easyStep(StepRole.Recovery, rest))),
          Block(1, List(work, easyStep(StepRole.CoolDown, coolDown)))),
        n * length)
