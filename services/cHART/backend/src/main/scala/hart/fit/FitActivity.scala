package hart.fit

import java.time.{Duration, Instant, ZoneOffset}

/**
 * One activity as its FIT file tells it. Anything a file may leave out is an
 * `Option`: a missing value is never a zero.
 */
final case class FitActivity(
  file: FitFileId,
  summary: FitSummary,
  laps: Vector[FitLap],
  samples: Vector[FitSample],
  pauses: Vector[FitPause]
)

/** What tells one recording from another: the device and when it made the file. */
final case class FitFileId(serialNumber: Option[Long], createdAt: Option[Instant])

/**
 * The whole activity, in the watch's own numbers rather than recomputed from
 * the samples.
 *
 * @param sport     FIT's name in lower case: `running`, `cycling`, `hiking`;
 *                  `multisport` when the file holds several different ones
 * @param subSport  FIT's finer name, such as `trail`; none when it is `generic`
 * @param utcOffset the watch's time zone, for the local date
 * @param elapsed   from start to stop, pauses included
 * @param timer     while the watch was recording, pauses left out. A file may
 *                  give only one of the two; neither stands in for the other
 */
final case class FitSummary(
  sport: String,
  subSport: Option[String],
  start: Instant,
  utcOffset: Option[ZoneOffset],
  elapsed: Option[Duration],
  timer: Option[Duration],
  distanceM: Option[Double],
  calories: Option[Int],
  ascentM: Option[Int],
  descentM: Option[Int],
  avgHeartRate: Option[Int],
  maxHeartRate: Option[Int],
  avgSpeedMps: Option[Double],
  maxSpeedMps: Option[Double]
)

final case class FitLap(
  start: Instant,
  elapsed: Option[Duration],
  timer: Option[Duration],
  distanceM: Option[Double],
  avgHeartRate: Option[Int],
  maxHeartRate: Option[Int],
  avgSpeedMps: Option[Double]
)

/**
 * One recorded moment. They are about a second apart, but a watch on "smart"
 * recording leaves seconds out, and a pause leaves a gap; [[FitPause]] tells
 * the two apart.
 *
 * @param cadence turns of the crank a minute, and in running the strides of
 *                one leg, as FIT has it: double it for steps
 */
final case class FitSample(
  time: Instant,
  heartRate: Option[Int],
  speedMps: Option[Double],
  cadence: Option[Double],
  altitudeM: Option[Double],
  distanceM: Option[Double],
  position: Option[FitPosition]
)

/** Degrees, north and east positive. */
final case class FitPosition(latitude: Double, longitude: Double)

/** The watch was stopped, by hand or by itself, and started again. */
final case class FitPause(start: Instant, end: Instant)
