package hart.metrics

/**
 * One reading. `second` counts from the start of the activity by the wall
 * clock, so it runs on through pauses. `bpm` is empty where the watch recorded
 * without a heart rate; such readings belong in the input, because they end
 * the one before.
 */
final case class HeartRateSample(second: Int, bpm: Option[Double])

/** A stop of the watch, on the same clock as the samples. Overlapping ones count once. */
final case class Pause(start: Int, end: Int)

/** For how long the heart beat at one rate. */
final case class HeldRate(bpm: Double, seconds: Int)

object HeartRate:

  /**
   * A reading stands until the next one, a pause or the end of the activity, if
   * that comes within this time. Watches that save space write one every few
   * seconds; a longer silence is a lost strap, and nothing is known about it.
   */
  val LongestHoldSeconds = 30

  /** Readings outside this range are sensor errors, such as the 0 of a lost strap. */
  val Believable: (Double, Double) = (30.0, 230.0)

  /**
   * The heart rate over the recorded time. What falls into a pause or after
   * the end is left out, so the result never adds up to more than `seconds`.
   *
   * @param seconds  the activity's recorded time, pauses left out
   */
  def held(samples: Seq[HeartRateSample], seconds: Int, pauses: Seq[Pause]): Vector[HeldRate] =
    val inOrder = samples.toVector.sortBy(_.second)
    stretches(seconds, pauses).flatMap { stretch =>
      val readings = inOrder.filter(s => stretch.start <= s.second && s.second < stretch.end)
      // The stretch's end closes its last reading, so none reaches into a pause
      // or out of one. Every reading ends the one before, also a bad one:
      // dropping those first would stretch the good ones over the gap.
      val ends = readings.drop(1).map(_.second) :+ stretch.end
      readings.zip(ends).collect {
        case (HeartRateSample(from, Some(bpm)), to)
            if believable(bpm) && to > from && to - from <= LongestHoldSeconds =>
          HeldRate(bpm, to - from)
      }
    }

  private def believable(bpm: Double): Boolean = bpm >= Believable._1 && bpm <= Believable._2

  /** A part of the activity without a pause, by the wall clock; `end` is no longer in it. */
  private case class Stretch(start: Int, end: Int)

  /** Where the recorded time lies between the pauses, until `seconds` are used up. */
  private def stretches(seconds: Int, pauses: Seq[Pause]): Vector[Stretch] =
    val real = pauses.filter(p => p.end > p.start).sortBy(_.start)
    val (before, resumed, left) = real.foldLeft((Vector.empty[Stretch], 0, seconds)) {
      case ((done, from, left), pause) =>
        val length = math.max(0, math.min(pause.start - from, left))
        (done :+ Stretch(from, from + length), math.max(from, pause.end), left - length)
    }
    (before :+ Stretch(resumed, resumed + left)).filter(s => s.end > s.start)
