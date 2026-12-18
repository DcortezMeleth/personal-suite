package bel.solver

import bel.domain.*
import java.util.UUID
import org.scalatest.funsuite.AnyFunSuite

/** Finding a version's lessons again in today's school (REPLAN.md §3). */
class ReplanSpec extends AnyFunSuite:

  private val maths = UUID.randomUUID
  private val anna = UUID.randomUUID
  private val piotr = UUID.randomUUID
  private val ewa = UUID.randomUUID
  private val a1 = SchoolClass(UUID.randomUUID, 1, "A", None, None, Some(30), None)

  private def teacher(id: UUID, code: String) =
    Teacher(id, code, "Jan", "Kowalski", None, Nil, None, None, None, Nil)

  private def line(teacherId: UUID, blocks: List[Int]) =
    LessonLine(UUID.randomUUID, a1.id, maths, LessonAudience.WHOLE_CLASS,
      LessonKind.BASE, Some(teacherId), None, blocks)

  private def school(lines: LessonLine*) = SchoolSnapshot(
    SchedulingSettings(2, 5, 8), slotsPerDay = 8, teachingDays = 5,
    classes = List(a1),
    teachers = List(teacher(anna, "AN"), teacher(piotr, "PI"), teacher(ewa, "EW")),
    subjects = List(Subject(maths, "mat", "Matematyka", false, None, false)),
    lessonLines = lines.toList, crossClassUnits = Nil,
    teacherSubjects = Map.empty, roomsOfKind = Map.empty, totalRooms = 2)

  private def refs(lines: LessonLine*) =
    lines.toList.flatMap(l => l.blocks.indices.map(i => LessonRef.Line(l.id, i)))

  /** A version saved against `s`, each block at its own day. */
  private def saved(s: SchoolSnapshot, lines: LessonLine*): List[Placement] =
    val placed = lines.toList.zipWithIndex.flatMap { (l, n) =>
      l.blocks.indices.map(i => Placement(Some(l.id), None, None, i, n + 1, i + 1, None))
    }
    bel.solver.PlanGenerator.described(s, placed)

  test("nothing changed: every lesson keeps its place, by id"):
    val l = line(anna, List(1, 1, 2))
    val s = school(l)
    val m = Replan.matching(s, refs(l), saved(s, l))
    assert(m.kept.size == 3 && m.fresh.isEmpty && m.removed.isEmpty)
    assert(m.kept(LessonRef.Line(l.id, 2)).position == 3)

  test("a teacher replaced in the app: the lesson is still the lesson"):
    val l = line(anna, List(1, 1))
    val base = saved(school(l), l)
    val replaced = l.copy(teacherId = Some(ewa))
    val m = Replan.matching(school(replaced), refs(replaced), base)
    assert(m.kept.size == 2 && m.fresh.isEmpty)

  test("after a fresh import every id is new, and lessons are found by what they are"):
    val l = line(anna, List(1, 2))
    val base = saved(school(l), l)
    val again = l.copy(id = UUID.randomUUID)
    val m = Replan.matching(school(again), refs(again), base)
    assert(m.kept.size == 2 && m.removed.isEmpty)
    assert(m.kept(LessonRef.Line(again.id, 1)).blockIndex == 1, "the double keeps the double's place")

  test("after an import, a replacement teacher still takes the old lesson's hour"):
    val l = line(anna, List(1))
    val base = saved(school(l), l)
    val again = l.copy(id = UUID.randomUUID, teacherId = Some(ewa))
    val m = Replan.matching(school(again), refs(again), base)
    assert(m.kept.keySet == Set(LessonRef.Line(again.id, 0)))

  test("two lines alike but for the teacher each find their own teacher's hour"):
    val byAnna = line(anna, List(1))
    val byPiotr = line(piotr, List(1))
    val base = saved(school(byAnna, byPiotr), byAnna, byPiotr)
    val annaAgain = byAnna.copy(id = UUID.randomUUID)
    val piotrAgain = byPiotr.copy(id = UUID.randomUUID)
    // Listed the other way round, so order alone would pair them wrongly.
    val m = Replan.matching(school(piotrAgain, annaAgain), refs(piotrAgain, annaAgain), base)
    assert(m.kept(LessonRef.Line(annaAgain.id, 0)).dayOfWeek == 1)
    assert(m.kept(LessonRef.Line(piotrAgain.id, 0)).dayOfWeek == 2)

  test("a block of another length is another lesson"):
    val l = line(anna, List(1, 1))
    val base = saved(school(l), l)
    val reshaped = l.copy(blocks = List(1, 2))
    val m = Replan.matching(school(reshaped), refs(reshaped), base)
    assert(m.kept.keySet == Set(LessonRef.Line(l.id, 0)))
    assert(m.fresh == List(LessonRef.Line(l.id, 1)))
    assert(m.removed.map(_.blockIndex) == List(1))

  test("a new lesson is new and a dropped one is removed"):
    val stays = line(anna, List(1))
    val goes = line(piotr, List(1))
    val base = saved(school(stays, goes), stays, goes)
    val added = line(ewa, List(2)).copy(subjectId = maths, audience = LessonAudience.GROUP_1)
    val m = Replan.matching(school(stays, added), refs(stays, added), base)
    assert(m.kept.keySet == Set(LessonRef.Line(stays.id, 0)))
    assert(m.fresh == List(LessonRef.Line(added.id, 0)))
    assert(m.removed.flatMap(_.lessonLineId) == List(goes.id))

  test("a placement from before descriptions, whose lesson is gone, is simply removed"):
    val l = line(anna, List(1))
    val orphan = Placement(Some(UUID.randomUUID), None, None, 0, 1, 1, None)
    val m = Replan.matching(school(l), refs(l), List(orphan))
    assert(m.fresh == refs(l) && m.removed == List(orphan))

  test("what changed between two versions: stayed, moved, room only, new and gone"):
    val stays = line(anna, List(1, 1))
    val goes = line(piotr, List(1))
    val s = school(stays, goes)
    val was = saved(s, stays, goes)
    val added = line(ewa, List(1)).copy(audience = LessonAudience.GROUP_2)
    val now = PlanGenerator.described(school(stays, added), List(
      was(0).copy(roomId = Some(UUID.randomUUID)),            // same hour, other room
      was(1).copy(dayOfWeek = 5),                              // moved
      Placement(Some(added.id), None, None, 0, 4, 4, None)))   // new
    val c = Replan.changes(now, was)
    assert((c.total, c.stayed, c.roomOnly) == (3, 1, 1))
    assert(c.moved.map((n, w) => (w.dayOfWeek, n.dayOfWeek)) == List((1, 5)))
    assert(c.added.flatMap(_.lessonLineId) == List(added.id))
    assert(c.removed.flatMap(_.lessonLineId) == List(goes.id))
