package hart.plan.pyramid

import hart.plan.*
import java.time.LocalDate
import scala.annotation.tailrec
import scala.math.Ordering.Implicits.seqOrdering

/**
 * Puts one week together: which sessions, how long, on which days.
 *
 * Seven days and at most six sessions are few enough to try every arrangement
 * and keep the best, so a rule is broken only when nothing avoids it.
 *
 * @param limits    minutes for each day that can be used, Monday = 0
 * @param sessions  how many sessions each sport gets
 * @param targets   the load wanted from each sport
 * @param hard      the hard sessions to try for, the best set first
 * @param withLong  whether the week has long sessions
 * @param lastHard  the last day a hard session may be on
 * @param runLimit  the longest run the 30 days before the week allow
 * @param firstRuns whether the week's runs have none before them that counts to
 *                  its end, so that each is held by the earlier ones of the week
 * @param before    what the Sunday before held
 * @param mainSport whose long session is the key one
 */
private[pyramid] final class WeekBuilder(
    monday: LocalDate,
    limits: Map[Int, Int],
    sessions: Map[Sport, Int],
    targets: Map[Sport, Double],
    hard: List[List[Sessions.Wanted]],
    withLong: Boolean,
    lastHard: Int,
    runLimit: Double,
    firstRuns: Boolean,
    before: Option[Purpose],
    mainSport: Sport):

  import PyramidRules.*

  private enum Session:
    case HardOne(session: Sessions.Hard)
    case LongOne(sport: Sport, minutes: Double)
    case EasyOne(sport: Sport, minutes: Double, strides: Boolean)

    def load: Double = this match
      case HardOne(s)          => s.load
      case LongOne(_, m)       => Intensity.Easy.load(m)
      case EasyOne(_, m, fast) => Intensity.Easy.load(m) + (if fast then Sessions.StridesLoad else 0)

    def minutesNotEasy: Double = this match
      case HardOne(s)          => s.workMinutes
      case LongOne(_, _)       => 0
      case EasyOne(_, _, fast) => if fast then Sessions.StridesMinutes else 0

    def minutesLong: Double = this match
      case HardOne(s)       => s.minutes
      case LongOne(_, m)    => m
      case EasyOne(_, m, _) => m

  private type Days = Map[Int, Session]

  private type Sizes = Map[Sessions.Wanted, List[Sessions.Hard]]

  private val sports = sessions.keys.toList.sortBy(_.ordinal)
  private val usable = limits.keys.toList.sorted

  def build: List[Workout] =
    val expected = targets.values.sum / LoadPerHour * 60
    workouts(withinShares(arrange(expected), expected))

  private def minutesOf(days: Days): Double = days.values.map(_.minutesLong).sum

  /**
   * Hard work is a share of the week, whose length is known only once it is
   * arranged: the days may hold less than was wanted. What turns out to be too
   * much is made smaller, or left out.
   */
  @tailrec
  private def withinShares(days: Days, expected: Double): Days =
    val minutes  = minutesOf(days)
    val notEasy  = days.values.map(_.minutesNotEasy).sum
    val tooMuch  = days.values.exists {
      case Session.HardOne(h) => h.workMinutes > minutes * workShare(h.purpose, h.zone) + 1e-6
      case _                  => false
    }
    if !tooMuch && notEasy <= minutes * (1 - MinEasyShare) then days
    else
      val less = math.min(expected * 0.97, minutes)
      withinShares(arrange(less), less)

  private def arrange(weekMinutes: Double): Days =
    val sizes = hard.flatten.distinct.map(w => w -> Sessions.sizes(w, weekMinutes)).toMap
    // No hard session at all is the last resort, and always possible.
    (hard :+ Nil).distinct.iterator.flatMap(best(_, sizes)).nextOption().getOrElse(Map.empty)

  /**
   * The best arrangement with exactly these hard sessions, if there is one.
   *
   * What the other days of a sport can hold is known only once every session of
   * both sports has its day. A long session that turns out to be more than half
   * of its sport's week is cut to half, and the week is arranged again.
   */
  @tailrec
  private def best(
      wanted: List[Sessions.Wanted],
      sizes: Sizes,
      longest: Map[Sport, Int] = Map.empty): Option[Days] =
    val found = arranged(wanted, sizes, longest)
    val half  = found.toList.flatMap(tooLong).toMap
    if half.isEmpty then found else best(wanted, sizes, longest ++ half)

  /** Long sessions over half of a week of four sessions or more, and what half would be. */
  private def tooLong(days: Days): Map[Sport, Int] =
    days.values.collect { case Session.LongOne(s, minutes) =>
      val others = days.values.filter(o => sportOf(o) == s).toList.diff(List(Session.LongOne(s, minutes)))
      val load   = others.map(_.load).sum
      Option.when(others.size >= 3 && Intensity.Easy.load(minutes) > load + 1e-6)(
        s -> (toMinutes(load) / 5 + 1e-6).toInt * 5)
    }.flatten.toMap

  private def arranged(
      wanted: List[Sessions.Wanted],
      sizes: Sizes,
      longest: Map[Sport, Int]): Option[Days] =
    val important = placeHard(wanted, sizes).flatMap(placeLongs(_, longest))
      .map(p => (besideLong(p.days), repeatedClash(p.days)) -> p)
      // A second hard day is only worth having when everything is spaced.
      .filter((clashes, _) => wanted.size < 2 || clashes._1 == 0)
    // Easy sessions cannot change the spacing, so only the best spaced go on.
    important.map(_._1).minOption.flatMap { least =>
      important.iterator.filter(_._1 == least).flatMap((_, p) => placeEasy(p)).flatMap(heldByEarlierRuns)
        .map(d => d -> cost(d)).minByOption(_._2).map(_._1)
    }

  private def placeHard(wanted: List[Sessions.Wanted], sizes: Sizes): List[Map[Int, Sessions.Hard]] =
    wanted.foldLeft(List(Map.empty[Int, Sessions.Hard])) { (placed, next) =>
      for
        sofar <- placed
        day   <- usable
        if day <= lastHard && !sofar.contains(day)
        if !sofar.contains(day - 1) && !sofar.contains(day + 1)
        if day > 0 || !before.exists(_.hard)
        size <- sizes(next).find(s => fits(s, day, sofar.values.toList))
      yield sofar + (day -> size)
    }

  private def fits(s: Sessions.Hard, day: Int, others: List[Sessions.Hard]): Boolean =
    val taken = others.filter(_.sport == s.sport)
    val left  = targets(s.sport) - s.load - taken.map(_.load).sum
    val free  = sessions(s.sport) - 1 - taken.size
    // More at threshold than above it, also where the days cut threshold short.
    val topHeavy = s.purpose == Purpose.Intervals &&
      others.exists(o => o.zone == Zone.Moderate && o.workMinutes < s.workMinutes)
    val needed =
      if withLong then
        Intensity.Easy.load(MinDayMinutes) + (if free >= 2 then easyLoad(s.sport) else 0)
      else easyLoad(s.sport)
    s.minutes <= limits(day) && (s.sport != Sport.Running || s.minutes <= runLimit) &&
    free >= 1 && left >= needed && !topHeavy

  /** The shortest session worth its day, or as long as runs may be yet when that is less. */
  private def shortest(sport: Sport): Double = math.min(minEasy(sport).toDouble, longestRun(sport))

  private def easyLoad(sport: Sport) = Intensity.Easy.load(shortest(sport))

  private def toMinutes(load: Double) = load / Intensity.Easy.loadPerHour * 60

  /** Hard and long sessions with their days, and what is left to do in each sport. */
  private final case class Important(
      days: Days,
      longs: Map[Sport, Double],
      left: Map[Sport, Double],
      easys: List[Sport])

  /** Adds the long sessions in every way the days allow. */
  private def placeLongs(hardDays: Map[Int, Sessions.Hard], longest: Map[Sport, Int]): List[Important] =
    val taken = sports.map(s => s -> hardDays.values.filter(_.sport == s).toList).toMap
    val left  = sports.map(s => s -> (targets(s) - taken(s).map(_.load).sum)).toMap
    val longs = longSessions(taken, left, longest)
    val rest  = left.map((s, load) => s -> (load - longs.find(_._1 == s).fold(0.0)((_, m) => Intensity.Easy.load(m))))
    val easys = sports.flatMap { s =>
      val free = sessions(s) - taken(s).size - (if longs.exists(_._1 == s) then 1 else 0)
      List.fill(math.min(free, (rest(s) / easyLoad(s) + 1e-6).toInt))(s)
    }
    val start: Days = hardDays.view.mapValues(Session.HardOne(_)).toMap
    longs.foldLeft(List(start)) { case (placed, (sport, minutes)) =>
      for
        sofar <- placed
        day   <- usable
        if !sofar.contains(day) && limits(day) >= minutes
      yield sofar + (day -> Session.LongOne(sport, minutes))
    }.map(Important(_, longs.toMap, rest, easys))

  private def placeEasy(p: Important): List[Days] =
    val free = usable.filterNot(p.days.contains)
    arrangements(p.easys.take(free.size), free).map(easy => p.days ++ fill(easy, p))

  /**
   * With no earlier run to compare with, the week's first run sets the limit
   * for the next, and so on. Easy and long runs are cut to it; a hard one that
   * does not fit makes the arrangement impossible.
   */
  private def heldByEarlierRuns(days: Days): Option[Days] =
    if !firstRuns then Some(days)
    else
      val runs = days.toList.filter((_, s) => sportOf(s) == Sport.Running).sortBy(_._1)
      runs.foldLeft(Option((days, List.empty[Double], Double.MaxValue))) { case (sofar, (day, run)) =>
        sofar.flatMap { (held, earlier, long) =>
          val limit = if earlier.isEmpty then runLimit else PyramidRules.runLimit(earlier)
          val cut   = run match
            case Session.HardOne(h)        => Option.when(h.minutes <= limit)(run)
            case Session.LongOne(s, m)     => Some(Session.LongOne(s, math.min(m, limit)))
            // Never longer than the long run, which may have been cut.
            case Session.EasyOne(s, m, fast) =>
              val minutes = List(m, limit, long).min
              Some(Session.EasyOne(s, minutes, fast && minutes >= Sessions.StridesFrom - 5))
          cut.map { c =>
            val longNow = c match
              case Session.LongOne(_, m) => m
              case _                     => long
            (held + (day -> c), earlier :+ c.minutesLong, longNow)
          }
        }
      }.map(_._1)

  /** Every different way to give these sports a day each. */
  private def arrangements(easys: List[Sport], free: List[Int]): List[Map[Int, Sport]] =
    free.combinations(easys.size).toList.flatMap(days => easys.permutations.map(s => days.zip(s).toMap))

  /**
   * How long each sport's long session is: about a third of its week, more when
   * it has few sessions. The longer one may use the longest day, the other the
   * next longest, so that there is always room for both.
   */
  private def longSessions(
      taken: Map[Sport, List[Sessions.Hard]],
      left: Map[Sport, Double],
      longest: Map[Sport, Int]): List[(Sport, Double)] =
    if !withLong then Nil
    else
      val wanted = sports.flatMap { s =>
        val others = sessions(s) - 1 - taken(s).size
        val share  = math.min(1.0, math.max(LongShare, 1.25 / sessions(s)))
        // One easy session is always left room for, also by the rounding.
        val room    = toMinutes(left(s) - (if others <= 0 then 0 else easyLoad(s)))
        val minutes = if others <= 0 then room else math.min(toMinutes(targets(s) * share), room)
        val rounded = roundToFive(minutes)
        val fitting = if others > 0 && rounded > room + 1e-6 then rounded - 5 else rounded
        val length  = math.max(fitting.toDouble, shortest(s))
        val only    = sessions(s) == 1
        Option.when(minutes >= (if only then longFrom(s).toDouble else shortest(s)))(s -> length)
      }
      wanted.sortBy((s, m) => (-m, s.ordinal))
        .zip(limits.values.toList.sorted.reverse)
        .map { case ((s, minutes), dayLimit) =>
          val cap = List(longCap(s), dayLimit, longest.getOrElse(s, Int.MaxValue)).min
          s -> math.min(minutes, math.min(cap, longestRun(s)))
        }

  private def longestRun(sport: Sport): Double = if sport == Sport.Running then runLimit else Double.MaxValue

  private def roundToFive(minutes: Double): Int = (math.round(minutes / 5) * 5).toInt

  /** Spreads what is left of each sport's target over its easy days. */
  private def fill(easyDays: Map[Int, Sport], p: Important): Days =
    easyDays.groupMap(_._2)(_._1).flatMap { (sport, days) =>
      val cap = List(
        if withLong then easyCap(sport).toDouble else 60.0,
        longestRun(sport),
        p.longs.getOrElse(sport, Double.MaxValue)).min
      val load    = p.left(sport)
      val strides = sport == Sport.Running && toMinutes(load) / days.size >= Sessions.StridesFrom
      val minutes = toMinutes(load - (if strides then Sessions.StridesLoad else 0))
      // After runs shorter than an ordinary easy one, the 10% rule comes first.
      val least   = math.min(shortest(sport), cap)
      // The shortest days first: what they cannot hold moves on to the others.
      val byRoom = days.toList.sortBy(d => (limits(d), d))
      val filled = byRoom.zipWithIndex.foldLeft((minutes, Map.empty[Int, Double])) { case ((rest, done), (day, i)) =>
        val even = rest / (byRoom.size - i)
        val m    = math.max(least, math.min(math.min(cap, limits(day)), roundToFive(even)))
        (rest - m, done + (day -> m))
      }._2
      // The last easy run that is long enough gets them.
      val fast = filled.filter((_, m) => strides && m >= Sessions.StridesFrom - 5).keys.maxOption
      filled.map((day, m) => day -> Session.EasyOne(sport, m, fast.contains(day)))
    }

  private def purposeOf(s: Session): Purpose = s match
    case Session.HardOne(h)    => h.purpose
    case Session.LongOne(_, _) => Purpose.Long
    case Session.EasyOne(_, _, _) => Purpose.Easy

  private def clash(a: Purpose, b: Purpose) =
    (a.hard && b == Purpose.Long) || (a == Purpose.Long && b.hard)

  private def besideLong(days: Days): Int =
    val inside = days.count((d, s) => days.get(d + 1).exists(n => clash(purposeOf(s), purposeOf(n))))
    inside + before.count(b => days.get(0).exists(m => clash(b, purposeOf(m))))

  /** Would this week clash with itself if it were repeated, Sunday against Monday? */
  private def repeatedClash(days: Days): Boolean =
    (days.get(6).map(purposeOf), days.get(0).map(purposeOf)) match
      case (Some(a), Some(b)) => clash(a, b) || (a.hard && b.hard)
      case _                  => false

  /**
   * Lower is better, compared from the left, among weeks spaced equally well:
   * the volume, the hard work, then the long session on the day with most room.
   * The rest only settles ties, always the same way, so that weeks resemble
   * each other.
   */
  private def cost(days: Days): Vector[Double] =
    val short = targets.values.sum - days.values.map(_.load).sum
    val work  = days.values.collect { case Session.HardOne(h) => h.workMinutes }.sum
    val long  = days.collectFirst { case (d, Session.LongOne(s, _)) if s == mainSport => d }
      .orElse(days.collectFirst { case (d, Session.LongOne(_, _)) => d })
    val hardOnes = days.collect { case (d, Session.HardOne(h)) => d -> h }.toList.sortBy(_._1)
    val order    = hardOnes.map(_._2.purpose) match
      case Purpose.Intervals :: _ :: Nil => 1
      case _                             => 0
    val streak = (0 to 6).map(d => Iterator.from(d).takeWhile(days.contains).size).max
    Vector[Double](
      math.floor(math.max(0, short) / 5), -work,
      -long.fold(0)(limits), -long.getOrElse(0).toDouble, order, streak) ++
      hardOnes.map(_._1.toDouble) ++
      days.toList.sortBy(_._1).flatMap((d, s) => List(d.toDouble, sportOf(s).ordinal.toDouble))

  private def sportOf(s: Session): Sport = s match
    case Session.HardOne(h)        => h.sport
    case Session.LongOne(sport, _) => sport
    case Session.EasyOne(sport, _, _) => sport

  private def workouts(days: Days): List[Workout] =
    days.toList.sortBy(_._1).map { (d, session) =>
      val day = monday.plusDays(d)
      session match
        case Session.HardOne(h) =>
          val importance =
            if h.purpose == Purpose.Intervals then Importance.Supporting else Importance.Key
          Workout(day, h.sport, h.purpose, importance, h.blocks)
        case Session.LongOne(sport, m) =>
          val importance = if sport == mainSport then Importance.Key else Importance.Supporting
          Workout(day, sport, Purpose.Long, importance, Sessions.easy(m))
        case Session.EasyOne(sport, m, strides) =>
          val blocks = if strides then Sessions.easyWithStrides(m) else Sessions.easy(m)
          Workout(day, sport, Purpose.Easy, Importance.Optional, blocks)
    }
