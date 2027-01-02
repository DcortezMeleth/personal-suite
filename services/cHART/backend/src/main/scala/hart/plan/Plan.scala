package hart.plan

import hart.metrics.RunLength
import java.time.{DayOfWeek, LocalDate}

/**
 * The plan model of PLANNING §6.1: goal, phases, weeks, workouts, steps.
 *
 * Nothing here belongs to one method. A day may hold several workouts and a
 * plan may have no end, because methods still to come need both.
 */
enum Sport:
  case Running, Cycling

/** METRICS §7: easy is below the first threshold, hard above the second. */
enum Zone:
  case Easy, Moderate, Hard

/**
 * How hard a step is. Loads use METRICS §2.3's scale, where an hour at
 * threshold is 100; easy is its worked example, the others are estimates to be
 * replaced by the owner's own heart rates when there are any.
 */
enum Intensity(val zone: Zone, val loadPerHour: Double):
  case Easy extends Intensity(Zone.Easy, 42.7)
  /** An event of more than three hours. */
  case LongEvent extends Intensity(Zone.Moderate, 70)
  /** An event of one to three hours. */
  case Event extends Intensity(Zone.Moderate, 90)
  case Threshold extends Intensity(Zone.Moderate, 100)
  case Hard extends Intensity(Zone.Hard, 110)

  def load(minutes: Double): Double = loadPerHour * minutes / 60

/**
 * What to hold during a step. Always relative, so that a new threshold moves
 * every workout still to come (PLANNING §6.2).
 */
enum Guide:
  /** Percent of the sport's threshold heart rate. */
  case HeartRate(from: Int, to: Int)
  /** Percent of threshold speed: above 100 is faster. */
  case Pace(from: Int, to: Int)
  /** How hard it feels, 0 to 10. */
  case Effort(from: Int, to: Int)

enum StepRole:
  case WarmUp, Work, Recovery, CoolDown

enum Extent:
  case Time(seconds: Int)
  /** `expectedSeconds` is what load and the length of the day are worked out from. */
  case Distance(metres: Int, expectedSeconds: Int)

  def expected: Int = this match
    case Time(s)        => s
    case Distance(_, s) => s

final case class Step(
    role: StepRole,
    extent: Extent,
    intensity: Intensity,
    guide: Guide,
    uphill: Boolean = false):
  def seconds: Int    = extent.expected
  def minutes: Double = seconds / 60.0
  def load: Double    = intensity.load(minutes)

/** Steps done `times` over. A step done once is a block of one. */
final case class Block(times: Int, steps: List[Step]):
  def flat: List[Step] = List.fill(times)(steps).flatten

enum Purpose:
  case Easy, Long, Threshold, Intervals, EventPace, Event

  def hard: Boolean = this match
    case Threshold | Intervals | EventPace | Event => true
    case Easy | Long                              => false

/** What may be given up first when a week goes wrong (PLANNING §5.5). */
enum Importance:
  case Key, Supporting, Optional

final case class Workout(
    day: LocalDate,
    sport: Sport,
    purpose: Purpose,
    importance: Importance,
    blocks: List[Block]):
  def steps: List[Step]             = blocks.flatMap(_.flat)
  def minutes: Double               = steps.map(_.seconds).sum / 60.0
  def load: Double                  = steps.map(_.load).sum
  def minutesIn(zone: Zone): Double = steps.filter(_.intensity.zone == zone).map(_.seconds).sum / 60.0

/** What the week's workouts in one sport add up to. An event is not counted. */
final case class WeekTarget(load: Double, minutes: Int)

enum WeekKind:
  case Building, Holding, Lighter, Taper, Event

final case class Week(
    monday: LocalDate,
    kind: WeekKind,
    targets: Map[Sport, WeekTarget],
    workouts: List[Workout]):
  def targetLoad: Double = targets.values.map(_.load).sum
  /** The week's own training, without the event it may end in. */
  def training: List[Workout] = workouts.filter(_.purpose != Purpose.Event)

enum Focus:
  case Base, Build, Specific, Taper
  /** Too close to an event to build: hold what there is. */
  case Maintain
  /** No event: four-week cycles without an end. */
  case Cycle

final case class Phase(focus: Focus, weeks: List[Week])

enum Goal:
  case GeneralFitness
  /** At least one of distance and time: a ride is mostly known by its time. */
  case Event(
      sport: Sport,
      date: LocalDate,
      distanceMetres: Option[Int],
      targetMinutes: Option[Int])

/** @param version raised when a method's rules change, so an old plan says what built it */
final case class MethodId(name: String, version: Int)

/** @param endsOn empty for a plan without an end, whose weeks are made a few ahead */
final case class Plan(
    goal: Goal,
    method: MethodId,
    inputs: PlanInputs,
    startsOn: LocalDate,
    endsOn: Option[LocalDate],
    phases: List[Phase],
    notes: List[PlanNote]):
  def weeks: List[Week]       = phases.flatMap(_.weeks)
  def workouts: List[Workout] = weeks.flatMap(_.workouts)

/**
 * What the owner has been doing lately.
 *
 * @param weeklyHours per sport, one number a week, oldest first; the last four count
 * @param runs        the runs of the last 30 days or more, with their days, because
 *                    each stops counting for the long run 30 days after it was done
 */
final case class RecentTraining(weeklyHours: Map[Sport, List[Double]], runs: List[RunLength])

/**
 * Everything a method needs beside the goal. Kept with the plan, so that the
 * app can say why it looks as it does.
 *
 * @param availability the longest session in minutes, for each day there can be one
 * @param from         plans start on a Monday: this day, or the first one after it
 * @param weeksAhead   how many weeks to make when there is no event to end at
 */
final case class PlanInputs(
    sports: Set[Sport],
    availability: Map[DayOfWeek, Int],
    recent: RecentTraining,
    from: LocalDate,
    weeksAhead: Int = 12)

/** What the owner should know about a plan that was made all the same. */
enum PlanNote:
  /** Too few weeks to build fitness: the plan only maintains and tapers. */
  case EventTooClose(weeks: Int, needed: Int)
  /** The days, the longest sessions or the long-run rule hold less than the method would plan. */
  case VolumeHeldBack(sport: Sport)
  /** The longest session stays well short of the event, and growing faster is not safe. */
  case ShortOfEvent(longestMinutes: Int, eventMinutes: Int)
