package bel.domain

import io.circe.parser.decode
import io.circe.syntax.*
import java.util.UUID
import org.scalatest.funsuite.AnyFunSuite

/** What a placement says its lesson is, once ids stop meaning anything (REPLAN.md §3). */
class LessonDescriptionSpec extends AnyFunSuite:

  private val maths = UUID.randomUUID
  private val pe = UUID.randomUUID
  private val anna = UUID.randomUUID
  private val piotr = UUID.randomUUID

  private val a1 = SchoolClass(UUID.randomUUID, 1, "A", None, None, Some(30), None)
  private val b1 = SchoolClass(UUID.randomUUID, 1, "B", None, None, Some(30), None)

  private def teacher(id: UUID, code: String) =
    Teacher(id, code, "Jan", "Kowalski", None, Nil, None, None, None, Nil)

  private val mathsLine =
    LessonLine(UUID.randomUUID, a1.id, maths, LessonAudience.GROUP_1,
      LessonKind.EXTENSION, Some(anna), None, List(1, 2))
  private val peGroup = CrossClassGroup(UUID.randomUUID, "chłopcy", Some(piotr), List(b1.id, a1.id))
  private val peUnit = CrossClassUnit(UUID.randomUUID, pe, "WF", None, List(2), List(peGroup))
  private val tuition = IndividualLesson(UUID.randomUUID, maths, None, List(1))
  private val tuitionPlan = IndividualPlan(UUID.randomUUID, b1.id, 2, List(tuition))

  private val school = SchoolSnapshot(
    SchedulingSettings(2, 5, 8), slotsPerDay = 8, teachingDays = 5,
    classes = List(a1, b1),
    teachers = List(teacher(anna, "AN"), teacher(piotr, "PI")),
    subjects = List(
      Subject(maths, "mat", "Matematyka", false, None, false),
      Subject(pe, "wf", "Wychowanie fizyczne", false, None, false)),
    lessonLines = List(mathsLine),
    crossClassUnits = List(peUnit),
    individualPlans = List(tuitionPlan),
    teacherSubjects = Map.empty, roomsOfKind = Map.empty, totalRooms = 2)

  private val describe = LessonDescription.describer(school)

  test("a class line: class, part, base or extension, subject, teacher and the block's length"):
    val second = describe(Placement(Some(mathsLine.id), None, None, 1, 3, 4, None))
    assert(second === Some(LessonDescription("line", List("1A"), "mat", Some("AN"), 2,
      part = Some("GROUP_1"), hours = Some("EXTENSION"))))

  test("a cross-class group: its classes in a fixed order, its label, and its unit's subject"):
    assert(describe(Placement(None, Some(peGroup.id), None, 0, 2, 5, None)) ===
      Some(LessonDescription("group", List("1A", "1B"), "wf", Some("PI"), 2, group = Some("chłopcy"))))

  test("tuition: the class and which of its plans, with no teacher when none is set"):
    assert(describe(Placement(None, None, Some(tuition.id), 0, 5, 8, None)) ===
      Some(LessonDescription("individual", List("1B"), "mat", None, 1, plan = Some(2))))

  test("a lesson the school no longer has, or a block it no longer has, is not described"):
    assert(describe(Placement(Some(UUID.randomUUID), None, None, 0, 1, 1, None)).isEmpty)
    assert(describe(Placement(Some(mathsLine.id), None, None, 2, 1, 1, None)).isEmpty)

  test("without its teacher it is still the same lesson"):
    val a = describe(Placement(Some(mathsLine.id), None, None, 0, 1, 1, None)).get
    assert(a.withoutTeacher === a.copy(teacher = Some("ZZ")).withoutTeacher)

  test("it survives being stored"):
    val a = describe(Placement(None, Some(peGroup.id), None, 0, 2, 5, None)).get
    assert(decode[LessonDescription](a.asJson.noSpaces) === Right(a))
