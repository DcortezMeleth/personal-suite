package hart.metrics

/**
 * What one activity cost, on a scale where an hour at threshold is 100.
 * "Cannot tell" is a case of its own, so that it can never pass for a zero.
 */
enum Load:
  /** From heart rate. `coverage` is the share of the activity that had one, 0 to 1. */
  case Measured(value: Double, coverage: Double)
  case Estimated(value: Double, from: EstimateSource)
  /** `missing` says what would have been needed, for each way that was tried. */
  case Unknown(missing: List[Missing])

enum EstimateSource:
  case Pace, Effort

enum Missing:
  case Duration, HeartRate, HeartRateCoverage, HeartRateThresholds, Pace, ThresholdPace, Effort,
    EffortScale

/** The sports that load treats differently. Hiking, volleyball and the rest are `Other`. */
enum Sport:
  case Run, Ride, Strength, Other

/**
 * One activity as far as load is concerned.
 *
 * @param seconds             recorded time, pauses left out
 * @param pauses              when the watch was stopped; without them, heart rate after a
 *                            pause is taken for later than it was
 * @param gradeAdjustedSpeed  average metres per second, corrected for hills; runs only
 * @param effort              how hard it felt: above 0, up to 10
 */
final case class ActivityInput(
    sport: Sport,
    seconds: Int,
    heartRate: Seq[HeartRateSample] = Nil,
    pauses: Seq[Pause] = Nil,
    gradeAdjustedSpeed: Option[Double] = None,
    effort: Option[Double] = None
)

/** The owner's settings for the activity's sport, valid on its date. */
final case class Athlete(
    heartRate: Option[HeartRateThresholds] = None,
    thresholdSpeed: Option[Double] = None,
    effortScale: Option[EffortScale] = None
)

/** Resting, threshold and maximum heart rate, known to be in that order. */
final case class HeartRateThresholds private (resting: Double, threshold: Double, maximum: Double):

  /** The share of the heart-rate reserve in use: 0 at rest, 1 at the maximum. */
  def reserve(bpm: Double): Double = math.max(0.0, (bpm - resting) / (maximum - resting))

object HeartRateThresholds:
  def of(resting: Double, threshold: Double, maximum: Double): Either[String, HeartRateThresholds] =
    Either.cond(
      0 < resting && resting < threshold && threshold <= maximum,
      HeartRateThresholds(resting, threshold, maximum),
      s"heart rates must rise from resting ($resting) through threshold ($threshold) to maximum ($maximum)"
    )

/**
 * A way to compute load (decisions/0005). Loads are stored under `name` and
 * `version`, so another method's stand beside them. A change that gives other
 * numbers for the same input needs a new version.
 */
trait LoadMethod:
  def name: String
  def version: Int
  def load(activity: ActivityInput, athlete: Athlete): Load
