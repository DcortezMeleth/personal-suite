package hart.metrics

import java.time.LocalDate

/**
 * All load of one day. Without activities it is a rest day: a true zero.
 *
 * @param known      the sum of the loads that could be told
 * @param estimated  how many of them were estimates
 * @param unknown    how many activities had a load nobody can tell; above zero,
 *                   `known` is only the least the day can have been
 */
final case class DayLoad(known: Double, estimated: Int, unknown: Int)

object DayLoad:
  val Rest: DayLoad = DayLoad(0, 0, 0)

  def of(loads: Iterable[Load]): DayLoad = loads.foldLeft(Rest) { (day, load) =>
    load match
      case Load.Measured(value, _)  => day.copy(known = day.known + value)
      case Load.Estimated(value, _) =>
        day.copy(known = day.known + value, estimated = day.estimated + 1)
      case Load.Unknown(_)          => day.copy(unknown = day.unknown + 1)
  }

/**
 * @param fitness  at the end of the day
 * @param fatigue  at the end of the day
 * @param form     in the morning, before the day's training: yesterday's
 *                 fitness minus yesterday's fatigue (METRICS §3.3)
 */
final case class FitnessDay(
    day: LocalDate,
    load: DayLoad,
    fitness: Double,
    fatigue: Double,
    form: Double
)

/** Turns load into curves. They are computed when asked for, never stored (decisions/0005). */
trait FitnessModel:

  /**
   * One entry for every day from the first activity to `through`, rest days
   * included. Later activities are ignored. The curves start from zero, so the
   * first four months or so read too low: pass the whole history and show the end.
   */
  def curve(activities: Iterable[(LocalDate, Load)], through: LocalDate): Vector[FitnessDay]

/** Exponential averages of daily load over a long and a short period (METRICS §3.2). */
final class AverageLoadModel(fitnessDays: Int = 42, fatigueDays: Int = 7) extends FitnessModel:
  require(fitnessDays > 0 && fatigueDays > 0, "the periods must be at least a day")

  def curve(activities: Iterable[(LocalDate, Load)], through: LocalDate): Vector[FitnessDay] =
    val byDay = activities.groupMap(_._1)(_._2).view.mapValues(DayLoad.of).toMap
    byDay.keys.minByOption(_.toEpochDay).fold(Vector.empty) { first =>
      Iterator
        .iterate(first)(_.plusDays(1))
        .takeWhile(!_.isAfter(through))
        .foldLeft(Vector.empty[FitnessDay]) { (past, day) =>
          val load = byDay.getOrElse(day, DayLoad.Rest)
          val fitness = past.lastOption.fold(0.0)(_.fitness)
          val fatigue = past.lastOption.fold(0.0)(_.fatigue)
          past :+ FitnessDay(
            day,
            load,
            fitness = next(fitness, load, fitnessDays),
            fatigue = next(fatigue, load, fatigueDays),
            form = fitness - fatigue
          )
        }
    }

  /**
   * A day with an unknown load may raise the average by what is known of it,
   * but never lowers it: that would count the unknown part as zero.
   */
  private def next(average: Double, load: DayLoad, days: Int): Double =
    val moved = average + (load.known - average) / days
    if load.unknown > 0 then math.max(average, moved) else moved
