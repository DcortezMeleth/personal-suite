package bel.solver

import bel.domain.*
import java.util.UUID
import org.scalatest.funsuite.AnyFunSuite

/** Changing a saved week by hand (MANUAL_EDITS.md). */
class PlanEditSpec extends AnyFunSuite:

  private val maths = UUID.randomUUID
  private val english = UUID.randomUUID
  private val languages = UUID.randomUUID
  private val anna = UUID.randomUUID
  private val piotr = UUID.randomUUID
  private val a1 = SchoolClass(UUID.randomUUID, 1, "A", None, None, Some(30), None)
  private val b1 = SchoolClass(UUID.randomUUID, 1, "B", None, None, Some(30), None)

  private def teacher(id: UUID, code: String, away: List[UnavailabilityBlock] = Nil) =
    Teacher(id, code, "Jan", "Kowalski", None, Nil, None, None, None, away)

  private def line(cls: SchoolClass, subject: UUID, teacherId: UUID, blocks: List[Int]) =
    LessonLine(UUID.randomUUID, cls.id, subject, LessonAudience.WHOLE_CLASS,
      LessonKind.BASE, Some(teacherId), None, blocks)

  private val mathsA = line(a1, maths, anna, List(1, 2))
  private val englishA = line(a1, english, piotr, List(1))
  private val englishB = line(b1, english, piotr, List(1))
  private val unit = CrossClassUnit(UUID.randomUUID, languages, "języki", None, List(1), List(
    CrossClassGroup(UUID.randomUUID, "gr 1", Some(anna), List(a1.id, b1.id)),
    CrossClassGroup(UUID.randomUUID, "gr 2", Some(piotr), List(a1.id, b1.id))))

  private def school(away: List[UnavailabilityBlock] = Nil) = SchoolSnapshot(
    SchedulingSettings(2, 5, 8), slotsPerDay = 8, teachingDays = 5,
    classes = List(a1, b1),
    teachers = List(teacher(anna, "AN"), teacher(piotr, "PI", away)),
    subjects = List(
      Subject(maths, "mat", "Matematyka", false, None, false),
      Subject(english, "ang", "Język angielski", false, None, false),
      Subject(languages, "jęz", "Języki", false, None, false)),
    lessonLines = List(mathsA, englishA, englishB), crossClassUnits = List(unit),
    teacherSubjects = Map.empty, roomsOfKind = Map.empty, totalRooms = 4)

  // Day and position one-based, as stored.
  private def at(l: LessonLine, block: Int, day: Int, position: Int) =
    Placement(Some(l.id), None, None, block, day, position, None)
  private def at(g: CrossClassGroup, day: Int, position: Int) =
    Placement(None, Some(g.id), None, 0, day, position, None)

  /** Monday: A maths 1, A English 2; Tuesday: A maths double 1–2, B English 3, languages 4. */
  private val week = List(
    at(mathsA, 0, 1, 1), at(englishA, 0, 1, 2),
    at(mathsA, 1, 2, 1), at(englishB, 0, 2, 3),
    at(unit.groups(0), 2, 4), at(unit.groups(1), 2, 4))

  private def key(l: LessonLine, block: Int) = Placement(Some(l.id), None, None, block, 0, 0, None).key
  private def where(ps: List[Placement], k: String) = ps.find(_.key == k).map(p => (p.dayOfWeek, p.position))

  test("a move puts the lesson at its new hour and touches nothing else"):
    val after = PlanEdit(school(), week, PlanEdit.Edit.Move(key(englishA, 0), 2, 4)).toOption.get
    assert(where(after, key(englishA, 0)) == Some((3, 5)))
    assert(after.filterNot(_.key == key(englishA, 0)) == week.filterNot(_.key == key(englishA, 0)))

  test("undo puts back exactly what an edit changed"):
    val after = PlanEdit(school(), week, PlanEdit.Edit.Swap(key(englishA, 0), key(mathsA, 0))).toOption.get
    val back = PlanEdit.undo(week, after)
    assert(back.placements.size == 2)
    assert(PlanEdit(school(), after, back).toOption.get == week)

  test("a swap exchanges hours, and lessons of different length cannot swap"):
    val after = PlanEdit(school(), week, PlanEdit.Edit.Swap(key(englishA, 0), key(mathsA, 0))).toOption.get
    assert(where(after, key(englishA, 0)) == Some((1, 1)))
    assert(where(after, key(mathsA, 0)) == Some((1, 2)))
    assert(PlanEdit(school(), week, PlanEdit.Edit.Swap(key(englishA, 0), key(mathsA, 1))).isLeft)

  test("a lesson cannot be put outside the week"):
    assert(PlanEdit(school(), week, PlanEdit.Edit.Move(key(mathsA, 1), 0, 7)).isLeft, "a double from the last hour")
    assert(PlanEdit(school(), week, PlanEdit.Edit.Move(key(englishA, 0), 5, 0)).isLeft, "a sixth day")

  test("a cross-class unit moves as one, whichever group is picked"):
    val after = PlanEdit(school(), week, PlanEdit.Edit.Move(at(unit.groups(1), 0, 0).key, 4, 0)).toOption.get
    assert(unit.groups.map(g => where(after, at(g, 0, 0).key)) == List(Some((5, 1)), Some((5, 1))))

  test("moving into the teacher's other lesson names the clash, and R2 gets worse"):
    val s = school()
    val before = PlanEdit.check(s, Nil, week)
    // B's English is Tuesday 3, with the same teacher.
    val after = PlanEdit(s, week, PlanEdit.Edit.Move(key(englishA, 0), 1, 2)).toOption.get
    val verdict = PlanEdit.judge(s, Nil, week, before, after)
    assert(verdict.conflicts.exists(_.contains("uczy wtedy Język angielski (1B)")))
    assert(verdict.worse.map(_.code).contains("R2"))

  test("moving onto the class's own lesson names the clash"):
    val s = school()
    val after = PlanEdit(s, week, PlanEdit.Edit.Move(key(englishA, 0), 0, 0)).toOption.get
    val verdict = PlanEdit.judge(s, Nil, week, PlanEdit.check(s, Nil, week), after)
    assert(verdict.conflicts.exists(_.startsWith("1A ma wtedy już Matematyka")))
    assert(verdict.worse.map(_.code).contains("R1"))

  test("an hour the teacher is away is named"):
    val s = school(away = List(UnavailabilityBlock(5, 1, 2)))
    val after = PlanEdit(s, week, PlanEdit.Edit.Move(key(englishA, 0), 4, 1)).toOption.get
    val verdict = PlanEdit.judge(s, Nil, week, PlanEdit.check(s, Nil, week), after)
    assert(verdict.conflicts.exists(_.contains("niedostępna")))

  test("the preview offers every hour the lesson fits, and judges each"):
    val s = school()
    val (moves, swaps) = PlanEdit.preview(s, Nil, week, key(englishA, 0)).toOption.get
    assert(moves.size == 5 * 8 - 1, "every hour but its own")
    assert(moves.find(m => m.day == 1 && m.position == 2).exists(!_.verdict.clean), "B's English, same teacher")
    assert(moves.find(m => m.day == 0 && m.position == 0).exists(!_.verdict.clean), "A's maths")
    // A single lesson of A's: the first maths block and the languages unit, not the double.
    assert(swaps.map(_.other).toSet == Set(key(mathsA, 0), at(unit.groups(0), 0, 0).key, at(unit.groups(1), 0, 0).key))

  test("a gap is a warning; a clash is an alarm"):
    val s = school()
    def level(edit: PlanEdit.Edit) =
      val after = PlanEdit(s, week, edit).toOption.get
      PlanEdit.judge(s, Nil, week, PlanEdit.check(s, Nil, week), after).level
    // Monday becomes maths at 1 and English at 4: 1A waits through 2 and 3.
    assert(level(PlanEdit.Edit.Move(key(englishA, 0), 0, 3)) == PlanEdit.Level.Warn)
    assert(level(PlanEdit.Edit.Move(key(englishA, 0), 0, 0)) == PlanEdit.Level.Bad)

  private val r1 = Room(UUID.randomUUID, "1", None, true, Nil)
  private val r2 = Room(UUID.randomUUID, "2", None, true, Nil)
  private val r3 = Room(UUID.randomUUID, "3", None, true, Nil)

  test("a swapped lesson whose room is in use takes its partner's"):
    // Monday 1: A maths in 1, B English in 2. Monday 2: A English in 2.
    val roomed = List(
      at(mathsA, 0, 1, 1).copy(roomId = Some(r1.id)),
      at(englishA, 0, 1, 2).copy(roomId = Some(r2.id)),
      at(englishB, 0, 1, 1).copy(roomId = Some(r2.id)))
    val after = PlanEdit(school(), roomed, PlanEdit.Edit.Swap(key(englishA, 0), key(mathsA, 0)),
      List(r1, r2, r3)).toOption.get
    assert(after.find(_.key == key(englishA, 0)).flatMap(_.roomId) == Some(r1.id), "2 is B's at Monday 1")
    assert(after.find(_.key == key(mathsA, 0)).flatMap(_.roomId) == Some(r1.id), "1 is free at Monday 2")

  test("a moved lesson whose room is in use takes a free one, and keeps its own when free"):
    val roomed = List(
      at(englishA, 0, 1, 2).copy(roomId = Some(r1.id)),
      at(englishB, 0, 3, 1).copy(roomId = Some(r1.id)))
    val rooms = List(r1, r2, r3)
    val clash = PlanEdit(school(), roomed, PlanEdit.Edit.Move(key(englishA, 0), 2, 0), rooms).toOption.get
    assert(clash.find(_.key == key(englishA, 0)).flatMap(_.roomId) == Some(r2.id))
    val free = PlanEdit(school(), roomed, PlanEdit.Edit.Move(key(englishA, 0), 3, 0), rooms).toOption.get
    assert(free.find(_.key == key(englishA, 0)).flatMap(_.roomId) == Some(r1.id))
