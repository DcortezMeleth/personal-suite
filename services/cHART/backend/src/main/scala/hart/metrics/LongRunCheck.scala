package hart.metrics

import java.time.LocalDate

/** A run that was done or is planned. */
final case class RunLength(day: LocalDate, seconds: Int, metres: Option[Int])

enum RunMeasure:
  case Distance, Time

/** Is a run much longer than the recent ones? That went with more injuries (METRICS §4.2). */
enum LongRunCheck:
  /** No run in the last 30 days, so there is nothing to compare with. */
  case NoRecentRun
  case Fine
  /** `longerBy` is a share of the longest recent run: 0.25 is 25% longer. */
  case RiskyJump(longerBy: Double, by: RunMeasure)

object LongRunCheck:

  val RecentDays = 30
  val AllowedPercent = 10

  /**
   * Compares `run` with the runs of the 30 days before its own day; others in
   * `history` are ignored, so the run itself may be among them. By distance, or
   * by time if any of the runs compared has no distance.
   */
  def of(run: RunLength, history: Iterable[RunLength]): LongRunCheck =
    val recent = history.filter { r =>
      r.day.isBefore(run.day) && !r.day.isBefore(run.day.minusDays(RecentDays))
    }.toVector
    val distances = (run +: recent).flatMap(_.metres.filter(_ > 0))
    if recent.isEmpty then NoRecentRun
    else if distances.size == recent.size + 1 then
      compare(distances.head, distances.tail.max, RunMeasure.Distance)
    else compare(run.seconds, recent.map(_.seconds).max, RunMeasure.Time)

  private def compare(length: Int, longest: Int, by: RunMeasure): LongRunCheck =
    if longest <= 0 then NoRecentRun
    // Whole numbers, so that exactly 10% longer is not a matter of rounding.
    else if length.toLong * 100 > longest.toLong * (100 + AllowedPercent) then
      RiskyJump(length.toDouble / longest - 1, by)
    else Fine
