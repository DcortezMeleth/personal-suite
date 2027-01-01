package hart.metrics

import hart.metrics.Properties.*
import org.scalacheck.{Gen, Prop}
import org.scalatest.Assertion
import org.scalatest.funsuite.AnyFunSuite

class BanisterLoadSpec extends AnyFunSuite:

  private val method = BanisterLoad(BanisterLoad.MenB)
  private val scale = EffortScale.from(Seq.fill(5)(rated(effort = 5, minutes = 60, load = 60)))
  private val athlete = Athlete(Some(thresholds), thresholdSpeed = Some(4.0), effortScale = scale)

  private def rated(effort: Double, minutes: Int, load: Double, sport: Sport = Sport.Run) =
    RatedActivity(sport, minutes * 60, effort, Load.Measured(load, 1))

  private def activity(stretches: (Int, Double)*) =
    ActivityInput(Sport.Other, stretches.map(_._1).sum * 60, recording(stretches*))

  private def measured(load: Load): Double = load match
    case Load.Measured(value, _) => value
    case other                   => fail(s"not measured: $other")

  private def assertLoad(load: Load, expected: Double): Assertion =
    assert(math.abs(measured(load) - expected) < 0.05, load)

  // ── METRICS §2.4 ──────────────────────────────────────────────────────────

  test("worked examples: an hour at threshold is 100, easy time costs less") {
    assertLoad(method.load(activity(60 -> 170), athlete), 100.0)
    assertLoad(method.load(activity(60 -> 134), athlete), 42.7)
    assertLoad(method.load(activity(120 -> 134), athlete), 85.4)
  }

  test("worked examples: a session with hard minutes costs more than its average says") {
    val stretches = Seq[(Int, Double)](15 -> 134, 30 -> 168, 10 -> 140, 10 -> 125)
    val average = stretches.map((minutes, bpm) => minutes * bpm).sum / 65
    assertLoad(method.load(activity(stretches*), athlete), 72.4)
    assertLoad(method.load(activity(65 -> average), athlete), 67.4)
  }

  // ── Properties ────────────────────────────────────────────────────────────

  private val anyB = Gen.oneOf(BanisterLoad.MenB, BanisterLoad.WomenB)

  test("property: an hour at threshold is 100 for anyone") {
    holds(Prop.forAll(anyThresholds, anyB) { (rates, b) =>
      val load = BanisterLoad(b).load(activity(60 -> rates.threshold), Athlete(Some(rates)))
      math.abs(measured(load) - 100) < 1e-6
    })
  }

  test("property: load grows with time") {
    holds(Prop.forAll(anyThresholds, anyB, Gen.choose(1, 120), Gen.choose(1, 60), Gen.choose(90, 200)) {
      (rates, b, minutes, more, bpm) =>
        val load = (m: Int) => measured(BanisterLoad(b).load(activity(m -> bpm), Athlete(Some(rates))))
        load(minutes + more) > load(minutes)
    })
  }

  test("property: load grows with heart rate") {
    holds(Prop.forAll(anyThresholds, anyB, Gen.choose(1, 120), Gen.choose(90, 200), Gen.choose(1, 30)) {
      (rates, b, minutes, bpm, more) =>
        val load = (r: Int) => measured(BanisterLoad(b).load(activity(minutes -> r), Athlete(Some(rates))))
        load(bpm + more) > load(bpm)
    })
  }

  // ── What to fall back on ──────────────────────────────────────────────────

  /** Heart rate for the first part only: minutes with it, then minutes without. */
  private def partly(sport: Sport, withRate: Int, without: Int) =
    val lost = (withRate * 60 until (withRate + without) * 60).map(HeartRateSample(_, None))
    ActivityInput(sport, (withRate + without) * 60, recording(withRate -> 150.0) ++ lost)

  test("heart rate is used when it covers most of the activity, and says how much") {
    method.load(partly(Sport.Run, 54, 6), athlete) match
      case Load.Measured(_, coverage) => assert(math.abs(coverage - 0.9) < 1e-9)
      case other                      => fail(s"not measured: $other")
  }

  test("short dropouts are not bridged: a reading every 30 seconds among gaps is too little") {
    val samples = (0 to 3600).map(s => HeartRateSample(s, Option.when(s % 30 == 0)(170.0)))
    val zeros = samples.map(s => s.copy(bpm = s.bpm.orElse(Some(0.0))))
    Seq(samples, zeros).foreach { rates =>
      assert(method.load(ActivityInput(Sport.Other, 3600, rates), athlete) ==
        Load.Unknown(List(Missing.HeartRateCoverage, Missing.Effort)))
    }
  }

  test("a pause adds no load, even if the watch wrote through it") {
    val paused = ActivityInput(
      Sport.Other,
      60 * 60,
      recording(30 -> 170, 10 -> 120, 30 -> 170),
      // Two that overlap are one pause of ten minutes.
      pauses = Seq(Pause(2000, 2400), Pause(1800, 2100))
    )
    assertLoad(method.load(paused, athlete), 100.0)
  }

  test("the last reading counts up to the end of the activity") {
    // Without its last five seconds this would be 75% covered: too little.
    val samples = (0 to 15 by 5).map(s => HeartRateSample(s, Some(170.0)))
    method.load(ActivityInput(Sport.Other, 20, samples), athlete) match
      case Load.Measured(value, coverage) =>
        assert(math.abs(value - 100.0 * 20 / 3600) < 1e-9 && coverage == 1.0)
      case other => fail(s"not measured: $other")
  }

  test("the last reading does not stand for a long silence before the end") {
    val samples = (0 to 3000).map(s => HeartRateSample(s, Some(170.0)))
    method.load(ActivityInput(Sport.Other, 3600, samples), athlete) match
      case Load.Measured(_, coverage) => assert(coverage == 3000.0 / 3600)
      case other                      => fail(s"not measured: $other")
  }

  test("a heart rate from the pause does not stand for the time after it") {
    // Written through the pause (600 to 900), then nothing until ten seconds after it.
    val samples = recording(10 -> 170, 5 -> 200, 10 -> 170)
      .filterNot(s => s.second >= 900 && s.second < 910)
    method.load(ActivityInput(Sport.Other, 1200, samples, Seq(Pause(600, 900))), athlete) match
      case Load.Measured(value, coverage) =>
        assert(math.abs(value - 100.0 * 1190 / 3600) < 1e-9 && coverage == 1190.0 / 1200)
      case other => fail(s"not measured: $other")
  }

  test("readings past the recorded time add nothing") {
    val samples = (0 to 90 by 10).map(s => HeartRateSample(s, Some(170.0)))
    method.load(ActivityInput(Sport.Other, 60, samples), athlete) match
      case Load.Measured(value, coverage) =>
        assert(math.abs(value - 100.0 / 60) < 1e-9 && coverage == 1.0)
      case other => fail(s"not measured: $other")
  }

  test("a run with too little heart rate takes pace, before effort") {
    val run = partly(Sport.Run, 30, 30).copy(gradeAdjustedSpeed = Some(3.2), effort = Some(5))
    // An hour at 80% of threshold speed: 100 × 0.8².
    method.load(run, athlete) match
      case Load.Estimated(value, EstimateSource.Pace) => assert(math.abs(value - 64) < 1e-9)
      case other                                      => fail(s"not from pace: $other")
  }

  test("a ride ignores speed and takes effort") {
    val ride =
      ActivityInput(Sport.Ride, 30 * 60, gradeAdjustedSpeed = Some(8), effort = Some(4))
    // The scale: 60 for an hour at 5 is 0.2 per effort-minute.
    method.load(ride, athlete) match
      case Load.Estimated(value, EstimateSource.Effort) => assert(math.abs(value - 24) < 1e-9)
      case other                                        => fail(s"not from effort: $other")
  }

  test("strength takes effort first, and heart rate without one") {
    val strength = activity(40 -> 110).copy(sport = Sport.Strength)
    assert(method.load(strength.copy(effort = Some(7)), athlete) match
      case Load.Estimated(_, EstimateSource.Effort) => true
      case _                                        => false
    )
    assert(measured(method.load(strength, athlete)) > 0)
  }

  test("with nothing to go by it cannot tell, and says what was missing") {
    assert(method.load(ActivityInput(Sport.Run, 3600), athlete) ==
      Load.Unknown(List(Missing.HeartRate, Missing.Pace, Missing.Effort)))
    assert(method.load(partly(Sport.Ride, 10, 50), athlete) ==
      Load.Unknown(List(Missing.HeartRateCoverage, Missing.Effort)))
  }

  test("missing settings are named, not guessed") {
    val run = activity(60 -> 150)
      .copy(sport = Sport.Run, gradeAdjustedSpeed = Some(3), effort = Some(5))
    assert(method.load(run, Athlete()) == Load.Unknown(
      List(Missing.HeartRateThresholds, Missing.ThresholdPace, Missing.EffortScale)))
  }

  test("values that mean nothing count as missing") {
    val run = ActivityInput(Sport.Run, 3600, gradeAdjustedSpeed = Some(0), effort = Some(70))
    assert(method.load(run, athlete) ==
      Load.Unknown(List(Missing.HeartRate, Missing.Pace, Missing.Effort)))
    assert(method.load(run.copy(seconds = 0), athlete) == Load.Unknown(List(Missing.Duration)))
  }

  test("heart rates out of order are refused") {
    assert(HeartRateThresholds.of(50, 190, 170).isLeft)
    assert(HeartRateThresholds.of(170, 170, 190).isLeft)
    assert(HeartRateThresholds.of(0, 170, 190).isLeft)
  }

  // ── The effort scale ──────────────────────────────────────────────────────

  test("the effort scale is the median, so one odd workout does not move it") {
    val usual = Seq.fill(5)(rated(effort = 5, minutes = 60, load = 60))
    val odd = rated(effort = 1, minutes = 60, load = 200)
    assert(EffortScale.from(usual :+ odd) == EffortScale.from(usual))
  }

  test("the effort scale needs enough activities, and leaves strength out") {
    val four = Seq.fill(4)(rated(effort = 5, minutes = 60, load = 60))
    assert(EffortScale.from(four).isEmpty)
    assert(EffortScale.from(four :+ rated(5, 60, 20, Sport.Strength)).isEmpty)
    assert(EffortScale.from(four :+ rated(5, 60, 60, Sport.Ride)).nonEmpty)
  }
