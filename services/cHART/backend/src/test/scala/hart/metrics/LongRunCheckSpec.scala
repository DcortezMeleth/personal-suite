package hart.metrics

import java.time.LocalDate
import org.scalatest.funsuite.AnyFunSuite

class LongRunCheckSpec extends AnyFunSuite:

  private val today = LocalDate.of(2026, 6, 30)

  private def run(daysAgo: Int, metres: Int, minutes: Int = 60) =
    RunLength(today.minusDays(daysAgo), minutes * 60, Some(metres))

  private def untracked(daysAgo: Int, minutes: Int) =
    RunLength(today.minusDays(daysAgo), minutes * 60, None)

  private def longerBy(check: LongRunCheck, by: RunMeasure): Double = check match
    case LongRunCheck.RiskyJump(share, `by`) => share
    case other                               => fail(s"no jump by $by: $other")

  test("more than 10% longer than the longest recent run is a risky jump") {
    val history = Seq(run(3, 8000), run(10, 10000))
    val jump = LongRunCheck.of(run(0, 12500), history)
    assert(math.abs(longerBy(jump, RunMeasure.Distance) - 0.25) < 1e-9)
    assert(LongRunCheck.of(run(0, 11001), history) != LongRunCheck.Fine)
  }

  test("exactly 10% longer is still fine, as is anything shorter") {
    assert(LongRunCheck.of(run(0, 11000), Seq(run(10, 10000))) == LongRunCheck.Fine)
    assert(LongRunCheck.of(run(0, 5000), Seq(run(10, 10000))) == LongRunCheck.Fine)
  }

  test("only the 30 days before count") {
    val long = (daysAgo: Int) => Seq(run(daysAgo, 20000), run(5, 10000))
    assert(LongRunCheck.of(run(0, 15000), long(30)) == LongRunCheck.Fine)
    assert(LongRunCheck.of(run(0, 15000), long(31)) != LongRunCheck.Fine)
  }

  test("the run itself and later ones are not compared with") {
    val planned = run(0, 15000)
    val history = Seq(run(5, 10000), planned, run(-2, 20000))
    assert(LongRunCheck.of(planned, history) != LongRunCheck.Fine)
  }

  test("without a recent run there is nothing to compare with") {
    assert(LongRunCheck.of(run(0, 15000), Nil) == LongRunCheck.NoRecentRun)
    assert(LongRunCheck.of(run(0, 15000), Seq(run(40, 15000))) == LongRunCheck.NoRecentRun)
  }

  test("runs are compared by time when one of them has no distance") {
    val jump = LongRunCheck.of(untracked(0, 90), Seq(run(5, 10000, minutes = 60)))
    assert(math.abs(longerBy(jump, RunMeasure.Time) - 0.5) < 1e-9)
    val treadmill = Seq(run(5, 5000, minutes = 30), untracked(8, 90))
    assert(LongRunCheck.of(run(0, 15000, minutes = 90), treadmill) == LongRunCheck.Fine)
  }
