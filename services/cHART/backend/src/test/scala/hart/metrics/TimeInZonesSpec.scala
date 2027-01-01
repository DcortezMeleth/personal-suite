package hart.metrics

import hart.metrics.Properties.*
import org.scalacheck.{Gen, Prop}
import org.scalatest.funsuite.AnyFunSuite

class TimeInZonesSpec extends AnyFunSuite:

  private def zones(borders: Double*) = HeartRateZones.of(borders).fold(fail(_), identity)

  test("each minute is counted in its zone, and a border belongs to the upper one") {
    val samples = recording(10 -> 120, 20 -> 150, 5 -> 169, 15 -> 170)
    assert(TimeInZones.of(samples, 50 * 60, Nil, zones(150, 170)) ==
      TimeInZones(Vector(600, 1500, 900), unknown = 0))
  }

  test("a watch that writes every few seconds gives the same answer") {
    val sparse = recording(10 -> 120, 20 -> 150).filter(_.second % 5 == 0)
    assert(TimeInZones.of(sparse, 30 * 60, Nil, zones(150)) == TimeInZones(Vector(600, 1200), 0))
  }

  test("a lost strap is unknown time, not time in the lowest zone") {
    val samples = recording(10 -> 120, 10 -> 0, 10 -> 150)
    val result = TimeInZones.of(samples, 30 * 60, Nil, zones(150))
    assert(result == TimeInZones(Vector(600, 600), unknown = 600))
  }

  test("seconds without a rate between good readings are unknown, not bridged") {
    val samples = (0 to 600).map(s => HeartRateSample(s, Option.when(s % 30 == 0)(150.0)))
    assert(TimeInZones.of(samples, 600, Nil, zones(150)) == TimeInZones(Vector(0, 20), 580))
  }

  test("a pause counts in no zone, whether or not the watch wrote through it") {
    val through = recording(10 -> 120, 5 -> 100, 10 -> 160)
    val pause = Pause(600, 900)
    val silent = through.filterNot(s => s.second > pause.start && s.second < pause.end)
    val expected = TimeInZones(Vector(0, 600, 600), unknown = 0)
    assert(TimeInZones.of(through, 1200, Seq(pause), zones(110, 150)) == expected)
    assert(TimeInZones.of(silent, 1200, Seq(pause), zones(110, 150)) == expected)
  }

  test("a heart rate from the pause is not carried into the time after it") {
    // The pause is 600 to 900. Readings stop 5 seconds before it and start 10 after it.
    val samples = recording(10 -> 120, 5 -> 100, 10 -> 160)
      .filterNot(s => (s.second > 595 && s.second < 600) || (s.second >= 900 && s.second < 910))
    assert(TimeInZones.of(samples, 1200, Seq(Pause(600, 900)), zones(110, 150)) ==
      TimeInZones(Vector(0, 600, 590), unknown = 10))
  }

  test("without heart rate everything is unknown") {
    assert(TimeInZones.of(Nil, 1800, Nil, zones(150, 170)) == TimeInZones(Vector(0, 0, 0), 1800))
  }

  test("the order of the samples does not matter") {
    val samples = recording(3 -> 120, 3 -> 160)
    assert(TimeInZones.of(samples.reverse, 360, Nil, zones(150)) ==
      TimeInZones.of(samples, 360, Nil, zones(150)))
  }

  test("the three zones split at 88% of threshold and at threshold") {
    assert(HeartRateZones.easyModerateHard(thresholds).borders.map(_.round) == Vector(150L, 170L))
  }

  test("borders that do not rise are refused") {
    assert(HeartRateZones.of(Nil).isLeft)
    assert(HeartRateZones.of(Seq(150, 150)).isLeft)
    assert(HeartRateZones.of(Seq(170, 150)).isLeft)
    assert(HeartRateZones.of(Seq(0, 150)).isLeft)
  }

  test("property: the zones and the unknown part add up to the recorded time") {
    val reading = Gen.zip(Gen.choose(1, 60), Gen.option(Gen.choose(0.0, 250.0)))
    val pause = Gen.zip(Gen.choose(0, 900), Gen.choose(0, 300)).map((s, n) => Pause(s, s + n))
    // The recorded time is drawn on its own: sources do not always agree with themselves.
    holds(Prop.forAll(Gen.listOf(reading), Gen.listOf(pause), Gen.choose(0, 1800)) {
      (readings, pauses, recorded) =>
        val seconds = readings.map(_._1).scanLeft(0)(_ + _)
        val samples = seconds.zip(readings.map(_._2)).map((s, bpm) => HeartRateSample(s, bpm))
        val result = TimeInZones.of(samples, recorded, pauses, zones(120, 150, 170))
        result.seconds.sum + result.unknown == recorded && result.unknown >= 0
    })
  }
