package hart.metrics

import org.scalacheck.{Gen, Prop, Test}
import org.scalacheck.util.Pretty
import org.scalatest.Assertion
import org.scalatest.Assertions.*

/** ScalaCheck inside a ScalaTest test, and the invented data the metrics' tests share. */
object Properties:

  def holds(property: Prop): Assertion =
    val result = Test.check(Test.Parameters.default, property)
    assert(result.passed, Pretty.pretty(result))

  /** METRICS §2.4's invented athlete. */
  val thresholds: HeartRateThresholds = rates(50, 170, 190)

  def rates(resting: Double, threshold: Double, maximum: Double): HeartRateThresholds =
    HeartRateThresholds.of(resting, threshold, maximum).fold(fail(_), identity)

  val anyThresholds: Gen[HeartRateThresholds] =
    for
      resting <- Gen.choose(35, 80)
      threshold <- Gen.choose(120, 185)
      above <- Gen.choose(0, 30)
    yield rates(resting, threshold, threshold + above)

  /** A reading every second: (minutes, beats per minute), one stretch after another. */
  def recording(stretches: (Int, Double)*): Vector[HeartRateSample] =
    val rates = stretches.toVector.flatMap((minutes, bpm) => Vector.fill(minutes * 60)(bpm))
    rates.zipWithIndex.map((bpm, second) => HeartRateSample(second, Some(bpm)))
