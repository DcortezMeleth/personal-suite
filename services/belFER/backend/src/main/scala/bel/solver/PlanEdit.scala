package bel.solver

import bel.domain.*
import java.util.UUID

/**
 * A saved week, changed by hand one lesson at a time (MANUAL_EDITS.md).
 *
 * Every change is allowed, short of putting a lesson outside the week: the
 * planner breaks a rule on purpose and fixes it with the next move, so what
 * this owes them is not a refusal but an exact account of what each change
 * breaks. That account comes from PlanCheck — the same checker that judges
 * every generated week (ADR 0004) — run over the week before and after, plus
 * the conflicts at the new hour named in words, which is what a person can
 * act on.
 */
object PlanEdit:

  /** Where one placement is and which room it has — what an undo puts back. */
  case class At(lesson: String, day: Int, position: Int, room: Option[UUID])

  /** Days and positions zero-based, as the screen has them. */
  enum Edit:
    case Move(lesson: String, day: Int, position: Int)
    /** Each takes the other's hour and keeps its own room. */
    case Swap(lesson: String, other: String)
    case SetRoom(lesson: String, room: Option[UUID])
    /** Puts placements back exactly as they were: the undo of any of the above. */
    case Restore(placements: List[At])

  /** A placement, with what the school says it is. */
  case class Known(
    placement: Placement,
    subjectId: UUID,
    classIds: Set[UUID],
    /** Which halves of its classes it takes; both for a whole-class lesson. */
    halves: Set[Int],
    optional: Boolean,
    teacherIds: Set[UUID],
    length: Int,
    /** A cross-class group's unit and block: every group of it moves as one. */
    unitBlock: Option[(UUID, Int)]
  ):
    def key: String = placement.key
    def day: Int = placement.dayOfWeek - 1
    def from: Int = placement.position - 1
    def hours: Range = from until from + length
    def overlaps(other: Known): Boolean = day == other.day && hours.exists(other.hours.contains)

  /**
   * The placements the school can still read. One naming a lesson since
   * deleted is left out here, as everywhere a plan is read, and left alone by
   * every edit.
   */
  def known(s: SchoolSnapshot, placements: List[Placement]): List[Known] =
    val lines = s.lessonLines.map(l => l.id -> l).toMap
    val groups = s.crossClassUnits.flatMap(u => u.groups.map(g => g.id -> (u, g))).toMap
    val tuition = s.individualPlans.flatMap(_.lessons).map(l => l.id -> l).toMap
    val optional = s.subjects.filter(_.optional).map(_.id).toSet
    placements.flatMap { p =>
      p.lessonLineId.flatMap(lines.get).flatMap(l =>
        l.blocks.lift(p.blockIndex).map(length =>
          Known(p, l.subjectId, Set(l.classId),
            l.audience match
              case LessonAudience.GROUP_1 => Set(1)
              case LessonAudience.GROUP_2 => Set(2)
              case _                      => Set(1, 2),
            optional(l.subjectId), (l.teacherId.toList ++ l.supportTeacherId.toList).toSet,
            length, None)))
        .orElse(p.crossClassGroupId.flatMap(groups.get).flatMap((u, g) =>
          u.blocks.lift(p.blockIndex).map(length =>
            Known(p, u.subjectId, u.classIds.toSet, Set(1, 2), optional(u.subjectId),
              g.teacherId.toSet, length, Some(u.id -> p.blockIndex)))))
        .orElse(p.individualLessonId.flatMap(tuition.get).flatMap(l =>
          l.blocks.lift(p.blockIndex).map(length =>
            Known(p, l.subjectId, Set.empty, Set.empty, false, l.teacherId.toSet, length, None))))
    }

  /** The edited placements, or why the edit makes no sense. */
  def apply(s: SchoolSnapshot, placements: List[Placement], edit: Edit,
            rooms: List[Room] = Nil, suitable: Option[Suitability] = None): Either[String, List[Placement]] =
    val all = known(s, placements)
    def rerooms(after: List[Placement], moved: List[String], prefer: Map[String, UUID]) =
      reroom(s, rooms, after, moved, prefer, suitable.getOrElse(Suitability(s, rooms)))
    val byKey = all.map(k => k.key -> k).toMap
    def find(key: String) = byKey.get(key).toRight("Nie ma takiej lekcji w tym planie")
    def together(k: Known) = k.unitBlock.fold(List(k))(ub => all.filter(_.unitBlock.contains(ub)))
    def fits(day: Int, from: Int, length: Int) =
      day >= 0 && day < s.teachingDays && from >= 0 && from + length <= s.slotsPerDay
    def at(ks: List[Known], day: Int, from: Int) =
      ks.map(k => k.key -> k.placement.copy(dayOfWeek = day + 1, position = from + 1)).toMap
    def replaced(changes: Map[String, Placement]) =
      placements.map(p => changes.getOrElse(p.key, p))

    edit match
      case Edit.Move(key, day, from) =>
        for
          k <- find(key)
          _ <- Either.cond(fits(day, from, k.length), (), "Lekcja nie zmieści się w tym dniu")
        yield rerooms(replaced(at(together(k), day, from)), together(k).map(_.key), Map.empty)

      case Edit.Swap(a, b) =>
        for
          x  <- find(a)
          y  <- find(b)
          _  <- Either.cond(x.length == y.length, (), "Zamienić można tylko lekcje tej samej długości")
          xs  = together(x)
          ys  = together(y)
          _  <- Either.cond(xs.map(_.key).intersect(ys.map(_.key)).isEmpty, (), "To ta sama lekcja")
        yield
          // Each would rather have the other's room, which is free at that
          // hour now — unless its own is free there too.
          val partnerRoom =
            (xs.flatMap(k => y.placement.roomId.map(k.key -> _)) ++
              ys.flatMap(k => x.placement.roomId.map(k.key -> _))).toMap
          rerooms(replaced(at(xs, y.day, y.from) ++ at(ys, x.day, x.from)),
            (xs ++ ys).map(_.key), partnerRoom)

      case Edit.SetRoom(key, room) =>
        find(key).map(k => replaced(Map(key -> k.placement.copy(roomId = room))))

      case Edit.Restore(back) =>
        val keys = placements.map(_.key).toSet
        for
          _ <- Either.cond(back.forall(b => keys(b.lesson)), (), "Nie ma takiej lekcji w tym planie")
          _ <- Either.cond(back.forall(b => b.day >= 0 && b.day < s.teachingDays && b.position >= 0),
                 (), "Lekcja nie zmieści się w tym dniu")
        yield
          val byLesson = back.map(b => b.lesson -> b).toMap
          placements.map(p => byLesson.get(p.key).fold(p)(b =>
            p.copy(dayOfWeek = b.day + 1, position = b.position + 1, roomId = b.room)))

  /**
   * A moved lesson whose room is in use at its new hour gets one that is free
   * and suits it — the preferred one first (a swap partner's), then the rest
   * in number order. Without this nearly every move and swap of a full week
   * is a room clash: a room is rarely free at another hour just because its
   * lesson moved there. When nothing is free the room stays and the clash is
   * reported, as any other.
   */
  private def reroom(s: SchoolSnapshot, rooms: List[Room], after: List[Placement],
                     moved: List[String], prefer: Map[String, UUID], suitable: Suitability): List[Placement] =
    if rooms.isEmpty then after
    else
      val movedSet = moved.toSet
      moved.foldLeft(after) { (week, key) =>
        val all = known(s, week)
        all.find(_.key == key) match
          case Some(k) if k.placement.roomId.nonEmpty =>
            val there = all.filter(o => o.key != key && o.overlaps(k))
            def taken(room: UUID) = there.exists(_.placement.roomId.contains(room))
            if !taken(k.placement.roomId.get) then week
            else
              val choices = prefer.get(key).toList ++ rooms.sortBy(_.number).map(_.id)
              choices.distinct.find(r => !taken(r) && suitable(k.placement, r)) match
                case Some(free) => week.map(p => if p.key == key then p.copy(roomId = Some(free)) else p)
                case None       => week
          case _ => week
      }

  /**
   * Whether a lesson may use a room: the checker's R3b and R3c, asked of it
   * alone. The answer depends on the lesson and the room, not the hour, so
   * one request works each out once however many hours it tries.
   */
  final class Suitability(s: SchoolSnapshot, rooms: List[Room]):
    // Concurrent: the preview judges its hours in parallel.
    private val memo = scala.collection.concurrent.TrieMap.empty[(String, UUID), Boolean]
    def apply(placement: Placement, room: UUID): Boolean =
      memo.getOrElseUpdate((placement.key, room),
        check(s, rooms, List(placement.copy(roomId = Some(room)))).rules
          .filter(r => r.code == "R3b" || r.code == "R3c").forall(_.ok))

  /** The placements an edit changed, as they were before it: its undo. */
  def undo(before: List[Placement], after: List[Placement]): Edit.Restore =
    val now = after.map(p => p.key -> p).toMap
    Edit.Restore(before.filter(p => now.get(p.key).exists(_ != p)).map(p =>
      At(p.key, p.dayOfWeek - 1, p.position - 1, p.roomId)))

  /** A saved week, judged the way a generated one is (FetRunner). */
  def check(s: SchoolSnapshot, rooms: List[Room], placements: List[Placement]): PlanCheck.Report =
    PlanCheck(s, FetImport.expand(s, placedOf(s, rooms, placements), rooms), rooms)

  /** Placements as FET's answers come back, which is what the checker reads. */
  private def placedOf(s: SchoolSnapshot, rooms: List[Room], placements: List[Placement]) =
    val unitOf = s.crossClassUnits.flatMap(u => u.groups.map(_.id -> u.id)).toMap
    val number = rooms.map(r => r.id -> r.number).toMap
    placements.flatMap { p =>
      val ref =
        p.lessonLineId.map(LessonRef.Line(_, p.blockIndex))
          .orElse(p.crossClassGroupId.flatMap(g => unitOf.get(g).map(LessonRef.CrossClassGroupRef(_, g, p.blockIndex))))
          .orElse(p.individualLessonId.map(LessonRef.Individual(_, p.blockIndex)))
      ref.map(FetImport.Placed(_, p.dayOfWeek - 1, p.position - 1, 1, p.roomId.flatMap(number.get)))
    }

  /** The rules an edit made worse: newly broken, or broken more often. */
  def worse(before: PlanCheck.Report, after: PlanCheck.Report): List[PlanCheck.Rule] =
    val was = before.rules.map(r => r.code -> r).toMap
    after.broken.filter(r => was.get(r.code).forall(b => b.ok || count(r.detail) > count(b.detail)))

  private def count(detail: String): Int = detail.takeWhile(_.isDigit).toIntOption.getOrElse(0)

  /**
   * What sits in the way of the changed lessons at their new hours, said so a
   * person can act on it: the class already has something, the teacher
   * teaches elsewhere or is away, the room is taken.
   *
   * Two optional subjects at one hour are not a clash — religia and etyka
   * are for different pupils (RULES S2) — and two halves of a class are not
   * either. Anything subtler than that is in the rules PlanCheck reports.
   */
  def conflicts(s: SchoolSnapshot, rooms: List[Room], placements: List[Placement],
                changed: Set[String]): List[String] =
    val all = known(s, placements)
    val (moved, others) = all.partition(k => changed(k.key))
    val className = s.classes.map(c => c.id -> c.name).toMap
    val subjectName = s.subjects.map(x => x.id -> x.name).toMap
    val teacher = s.teachers.map(t => t.id -> t).toMap
    val roomNumber = rooms.map(r => r.id -> r.number).toMap
    def classes(ids: Set[UUID]) = ids.toList.flatMap(className.get).sorted.mkString(", ")
    def what(k: Known) =
      val who = if k.classIds.isEmpty then "nauczanie indywidualne" else classes(k.classIds)
      s"${subjectName.getOrElse(k.subjectId, "?")} ($who)"
    def named(t: UUID) = teacher.get(t).fold("?")(PlanLayout.fullName)
    def away(t: UUID, day: Int, hour: Int) =
      teacher.get(t).exists(_.unavailability.exists(u =>
        u.dayOfWeek - 1 == day && hour >= u.fromPosition - 1 && hour <= u.toPosition - 1))

    moved.flatMap { m =>
      val there = others.filter(_.overlaps(m))
      val classClash = there.filter(o =>
        (o.classIds & m.classIds).nonEmpty && (o.halves & m.halves).nonEmpty && !(o.optional && m.optional))
        .map(o => s"${classes(o.classIds & m.classIds)} ma wtedy już ${what(o)}")
      val teacherClash =
        for o <- there; t <- (o.teacherIds & m.teacherIds).toList
        yield s"${named(t)} uczy wtedy ${what(o)}"
      val roomClash = m.placement.roomId.toList.flatMap(r =>
        there.filter(_.placement.roomId.contains(r)).map(o =>
          s"Sala ${roomNumber.getOrElse(r, "?")} jest wtedy zajęta: ${what(o)}"))
      val unavailable = m.teacherIds.toList.filter(t => m.hours.exists(away(t, m.day, _)))
        .map(t => s"${named(t)} — ta godzina jest oznaczona jako niedostępna")
      classClash ++ teacherClash ++ roomClash ++ unavailable
    }.distinct

  /**
   * Rules about the shape of a day — free periods, for teachers and pupils,
   * and how long days are. Worth a warning, not an alarm: the school's limits
   * on them are tight enough that almost any change of a finished week
   * touches one, and a planner trades them knowingly.
   */
  val ShapeOfDay: Set[String] = Set("R9", "R15", "R15b", "R15c", "R17", "R19")

  enum Level:
    /** Nothing newly broken. */
    case Ok
    /** Only free periods or the length of a day got worse. */
    case Warn
    /** A clash, or any other rule broken. */
    case Bad

  /** What one edit would do, in the words the screen shows. */
  case class Verdict(conflicts: List[String], worse: List[PlanCheck.Rule], report: PlanCheck.Report):
    def clean: Boolean = conflicts.isEmpty && worse.isEmpty
    def level: Level =
      if conflicts.nonEmpty || worse.exists(r => !ShapeOfDay(r.code)) then Level.Bad
      else if worse.nonEmpty then Level.Warn
      else Level.Ok

  def judge(s: SchoolSnapshot, rooms: List[Room], before: List[Placement], beforeReport: PlanCheck.Report,
            after: List[Placement]): Verdict =
    val was = before.map(p => p.key -> p).toMap
    val changed = after.filter(p => was.get(p.key).exists(_ != p)).map(_.key).toSet
    val report = check(s, rooms, after)
    Verdict(conflicts(s, rooms, after, changed), worse(beforeReport, report), report)

  /** Where a picked lesson could go, and what each place would break. */
  case class MoveOption(day: Int, position: Int, verdict: Verdict)
  case class SwapOption(other: String, verdict: Verdict)

  /**
   * Every hour of the week the lesson fits at, and every lesson of its
   * classes it could swap with (same length), each judged as if done.
   */
  def preview(s: SchoolSnapshot, rooms: List[Room], placements: List[Placement],
              key: String): Either[String, (List[MoveOption], List[SwapOption])] =
    val all = known(s, placements)
    all.find(_.key == key).toRight("Nie ma takiej lekcji w tym planie").map { k =>
      val report = check(s, rooms, placements)
      val suitable = Suitability(s, rooms)
      def judged(edit: Edit) =
        apply(s, placements, edit, rooms, Some(suitable)).toOption.map(after => judge(s, rooms, placements, report, after))
      val hours =
        for
          day  <- (0 until s.teachingDays).toList
          from <- (0 to s.slotsPerDay - k.length).toList
          if !(day == k.day && from == k.from)
        yield (day, from)
      val partners = all.filter(o =>
        o.key != key && o.length == k.length && (o.classIds & k.classIds).nonEmpty &&
          !k.unitBlock.exists(o.unitBlock.contains))
      // Each candidate is a whole check of the week, and a class's week has
      // dozens: judged side by side, which on the home lab's cores is the
      // difference between a pause and a wait.
      import scala.concurrent.{Await, ExecutionContext, Future}
      import scala.concurrent.duration.Duration
      given ExecutionContext = ExecutionContext.global
      val moves = Future.traverse(hours)((day, from) =>
        Future(judged(Edit.Move(key, day, from)).map(MoveOption(day, from, _))))
      val swaps = Future.traverse(partners)(o =>
        Future(judged(Edit.Swap(key, o.key)).map(SwapOption(o.key, _))))
      (Await.result(moves, Duration.Inf).flatten, Await.result(swaps, Duration.Inf).flatten)
    }

  /** One room, as an option for a lesson at its hour. */
  case class RoomOption(room: Room, takenBy: Option[String], suitable: Boolean)

  /**
   * The school's rooms for one lesson where it is now: which are free then,
   * and which suit it. Suitability is the checker's own (R3b, R3c), asked of
   * this lesson alone in each room.
   */
  def roomsFor(s: SchoolSnapshot, rooms: List[Room], placements: List[Placement],
               key: String): Either[String, List[RoomOption]] =
    val all = known(s, placements)
    all.find(_.key == key).toRight("Nie ma takiej lekcji w tym planie").map { k =>
      val subjectName = s.subjects.map(x => x.id -> x.name).toMap
      val className = s.classes.map(c => c.id -> c.name).toMap
      val there = all.filter(o => o.key != key && o.overlaps(k))
      val suitable = Suitability(s, rooms)
      rooms.sortBy(_.number).map { room =>
        val taken = there.find(_.placement.roomId.contains(room.id)).map(o =>
          val who = o.classIds.toList.flatMap(className.get).sorted.mkString(", ")
          s"${subjectName.getOrElse(o.subjectId, "?")}${if who.isEmpty then "" else s" ($who)"}")
        RoomOption(room, taken, suitable(k.placement, room.id))
      }
    }
