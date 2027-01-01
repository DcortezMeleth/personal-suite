package hart.metrics

import hart.metrics.Properties.*
import java.time.LocalDate
import org.scalacheck.{Gen, Prop}
import org.scalatest.funsuite.AnyFunSuite

class AverageLoadModelSpec extends AnyFunSuite:

  private val model = AverageLoadModel()
  private val start = LocalDate.of(2026, 1, 1)
  private val cannotTell = Load.Unknown(List(Missing.HeartRate))

  private def measured(value: Double) = Load.Measured(value, 1)

  /** One activity a day, from `start` on. */
  private def daily(loads: Load*) =
    loads.zipWithIndex.map((load, i) => start.plusDays(i) -> load)

  private def lastDay(loads: Load*) =
    model.curve(daily(loads*), start.plusDays(loads.size - 1)).last

  private def close(a: Double, b: Double, within: Double = 1e-9) = math.abs(a - b) < within

  test("42 days of load 50 from zero give fitness 31.8 and fatigue 49.9 (METRICS §3.3)") {
    val day = lastDay(Seq.fill(42)(measured(50))*)
    assert(close(day.fitness, 31.8, 0.05) && close(day.fatigue, 49.9, 0.05), day)
  }

  test("form is the morning's: yesterday's fitness minus yesterday's fatigue") {
    val days = model.curve(daily(measured(84), measured(300)), start.plusDays(2))
    assert(days.map(_.form).head == 0)
    assert(close(days(1).form, 84.0 / 42 - 84.0 / 7))
    assert(close(days(2).form, days(1).fitness - days(1).fatigue))
  }

  test("a rest day is a zero, and every day up to the last one asked for is there") {
    val days = model.curve(Seq(start -> measured(70)), start.plusDays(3))
    assert(days.map(_.day) == Vector.tabulate(4)(i => start.plusDays(i)))
    assert(days(1).load == DayLoad.Rest)
    assert(close(days(1).fatigue, 10 - 10.0 / 7))
  }

  test("activities of one day add up, in any order of days") {
    val days = model.curve(
      Seq(
        start.plusDays(1) -> Load.Estimated(20, EstimateSource.Effort),
        start -> measured(50),
        start.plusDays(1) -> measured(30)
      ),
      start.plusDays(1)
    )
    assert(days.map(_.load) == Vector(DayLoad(50, 0, 0), DayLoad(50, estimated = 1, unknown = 0)))
  }

  test("a day that cannot be told is marked and leaves the averages where they were") {
    val days = model.curve(daily(measured(70), cannotTell, measured(0)), start.plusDays(2))
    assert(days.map(_.load.unknown) == Vector(0, 1, 0))
    assert(days(1).fitness == days(0).fitness && days(1).fatigue == days(0).fatigue)
    assert(days(2).fatigue < days(1).fatigue)
  }

  test("the known part of a partly unknown day can raise the averages, not lower them") {
    def second(known: Double) = model.curve(
      Seq(start -> measured(70), start.plusDays(1) -> measured(known), start.plusDays(1) -> cannotTell),
      start.plusDays(1)
    )
    assert(close(second(150)(1).fatigue, 10 + 140.0 / 7))
    assert(second(5)(1).fatigue == second(5)(0).fatigue)
  }

  test("what comes after the last day asked for is ignored; no activities, no curve") {
    val past = daily(measured(50), measured(60))
    val future = start.plusDays(9) -> measured(500)
    assert(model.curve(past :+ future, start.plusDays(1)) == model.curve(past, start.plusDays(1)))
    assert(model.curve(Nil, start).isEmpty)
    assert(model.curve(past, start.minusDays(1)).isEmpty)
  }

  test("the periods are settings") {
    val days = AverageLoadModel(fitnessDays = 50, fatigueDays = 10)
      .curve(Seq(start -> measured(100)), start)
    assert(close(days.head.fitness, 2) && close(days.head.fatigue, 10))
  }

  test("property: the averages stay between zero and the heaviest day") {
    holds(Prop.forAll(Gen.nonEmptyListOf(Gen.choose(0, 400))) { loads =>
      val days = model.curve(daily(loads.map(l => measured(l))*), start.plusDays(loads.size - 1))
      days.size == loads.size && days.forall { d =>
        Seq(d.fitness, d.fatigue).forall(v => v >= 0 && v <= loads.max + 1e-9)
      }
    })
  }
