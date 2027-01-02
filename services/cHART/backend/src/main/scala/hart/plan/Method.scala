package hart.plan

import java.time.LocalDate

/**
 * A planning method: rules and parameters, never tables of its own
 * (PLANNING §6.3). Its parameters belong to the instance.
 *
 * The third operation named there, `repair`, comes with catching up after
 * missed workouts (roadmap 5.5).
 */
trait Method:
  def id: MethodId

  def generate(goal: Goal, inputs: PlanInputs): Either[Refusal, Plan]

  /**
   * The method's rules that a plan breaks. Plans changed by hand are asked too,
   * so this looks at the plan alone and trusts nothing about how it was made.
   */
  def check(plan: Plan): List[BrokenRule]

/** Why a method makes no plan from these inputs. */
enum Refusal:
  case NoSport
  case TooFewDays(days: Int, needed: Int)
  case TooLittleTraining(weeklyMinutes: Int, needed: Int)
  case EventSportNotPlanned(sport: Sport)
  case EventBeforeStart(date: LocalDate, start: LocalDate)
  case EventWithoutSize

enum BrokenRule:
  case HardDaysInARow(first: LocalDate, second: LocalDate)
  /** A hard day beside a long session, though the same workouts could be spaced. */
  case HardBesideLong(hard: LocalDate, long: LocalDate)
  case TooManyHardDays(monday: LocalDate, days: Int, allowed: Int)
  case DayNotAvailable(day: LocalDate)
  case LongerThanTheDayAllows(day: LocalDate, minutes: Int, allowed: Int)
  case RunTooLong(day: LocalDate, minutes: Int, allowed: Int)
  case LongSessionTooBig(monday: LocalDate, sport: Sport)
  case OffTarget(monday: LocalDate, sport: Sport, planned: Double, target: Double)
  case GrowsTooFast(monday: LocalDate, sport: Sport, target: Double, allowed: Double)
  case NoLighterWeek(monday: LocalDate)
  case TooLittleEasy(monday: LocalDate, share: Double)
  /** More of one kind of hard work than its share of the week's time. */
  case TooMuchHardWork(monday: LocalDate, purpose: Purpose, minutes: Double, allowed: Double)
  case MoreHardThanModerate(monday: LocalDate)
  case NotTapered(monday: LocalDate, sport: Sport)
  case HardTooCloseToEvent(day: LocalDate)
  case NoEvent(date: LocalDate)
  case OutsideItsWeek(day: LocalDate)
  case AfterTheEvent(day: LocalDate)
