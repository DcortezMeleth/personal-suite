package bel.domain

import java.util.UUID
import org.scalatest.funsuite.AnyFunSuite

/**
 * A lesson of an individual plan as the planner enters it on the tuition page
 * (INDIVIDUAL_TUITION.md §6.5): what may be saved, and what is refused.
 */
class IndividualLessonInputSpec extends AnyFunSuite:

  private val maths = UUID.randomUUID
  private val polish = UUID.randomUUID
  private val anna = UUID.randomUUID
  private val piotr = UUID.randomUUID
  private val c1 = SchoolClass(UUID.randomUUID, 1, "C", None, None, Some(30), None)

  private def teacher(id: UUID) = Teacher(id, "X", "Jan", "Kowalski", None, Nil, None, None, None, Nil)

  private val school = SchoolSnapshot(
    SchedulingSettings(2, 5, 8), slotsPerDay = 8, teachingDays = 5,
    classes = List(c1), teachers = List(teacher(anna), teacher(piotr)),
    subjects = List(
      Subject(maths, "mat", "Matematyka", false, None, false),
      Subject(polish, "pol", "Język polski", false, None, false)),
    lessonLines = Nil, crossClassUnits = Nil, teacherSubjects = Map.empty,
    roomsOfKind = Map.empty, totalRooms = 10)

  private def lesson(subject: UUID, who: Option[UUID], blocks: List[Int] = List(1)) =
    IndividualLesson(UUID.randomUUID, subject, who, blocks)

  private def planOf(lessons: IndividualLesson*) =
    IndividualPlan(UUID.randomUUID, c1.id, 1, lessons.toList)

  private def input(subject: UUID, who: Option[UUID], blocks: List[Int] = List(1)) =
    IndividualLessonInput(subject, who, blocks)

  test("a new subject, with or without a teacher, is accepted"):
    val plan = planOf(lesson(maths, Some(anna)))
    assert(IndividualLessonInput.validate(input(polish, Some(piotr)), school, plan, None).isRight)
    assert(IndividualLessonInput.validate(input(polish, None), school, plan, None).isRight)

  test("blocks follow the same rule as a class's allocation"):
    val plan = planOf()
    assert(IndividualLessonInput.validate(input(maths, None, Nil), school, plan, None).isLeft)
    assert(IndividualLessonInput.validate(input(maths, None, List(0)), school, plan, None).isLeft)
    assert(IndividualLessonInput.validate(input(maths, None, List(9)), school, plan, None).isLeft,
      "longer than the day")
    assert(IndividualLessonInput.validate(input(maths, None, List(1, 1, 2)), school, plan, None).isRight)

  test("a subject or teacher from outside the school is refused"):
    val plan = planOf()
    assert(IndividualLessonInput.validate(input(UUID.randomUUID, None), school, plan, None) ===
      Left("Nie ma takiego przedmiotu w tej szkole"))
    assert(IndividualLessonInput.validate(input(maths, Some(UUID.randomUUID)), school, plan, None) ===
      Left("Nie ma takiego nauczyciela w tej szkole"))

  /** The same subject from the same person is one lesson with more hours. */
  test("the same subject and teacher twice is refused; another teacher is fine"):
    val plan = planOf(lesson(maths, Some(anna)))
    val again = IndividualLessonInput.validate(input(maths, Some(anna), List(2)), school, plan, None)
    assert(again.left.exists(_.startsWith("Ten uczeń ma już ten przedmiot")))
    assert(IndividualLessonInput.validate(input(maths, Some(piotr)), school, plan, None).isRight)

  test("editing a lesson's hours does not collide with the lesson itself"):
    val existing = lesson(maths, Some(anna))
    val plan = planOf(existing)
    assert(IndividualLessonInput.validate(input(maths, Some(anna), List(2, 1)), school, plan,
      Some(existing)).isRight)

  test("editing a lesson into another one's subject and teacher is refused"):
    val maths1 = lesson(maths, Some(anna))
    val polish1 = lesson(polish, Some(anna))
    val plan = planOf(maths1, polish1)
    assert(IndividualLessonInput.validate(input(maths, Some(anna)), school, plan, Some(polish1)).isLeft)

  /**
   * Some imported plans hold one subject from one teacher on two rows. Fixing
   * one row's hours must not first demand merging the two.
   */
  test("an imported pair of the same lesson stays editable"):
    val first = lesson(maths, Some(anna), List(1))
    val second = lesson(maths, Some(anna), List(1, 1, 1))
    val plan = planOf(first, second)
    assert(IndividualLessonInput.validate(input(maths, Some(anna), List(2)), school, plan,
      Some(first)).isRight)

  test("the input decodes from what the page sends, the teacher optional"):
    val json = s"""{"subjectId":"$maths","blocks":[1,2]}"""
    assert(io.circe.parser.decode[IndividualLessonInput](json) ===
      Right(IndividualLessonInput(maths, None, List(1, 2))))
