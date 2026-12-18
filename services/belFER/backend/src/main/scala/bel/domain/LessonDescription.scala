package bel.domain

import io.circe.{Decoder, Encoder}
import io.circe.generic.semiauto.{deriveDecoder, deriveEncoder}
import java.util.UUID

/**
 * What a placed lesson is, in words that outlive our ids (REPLAN.md §3).
 *
 * A placement names its lesson by id, which is exact while the planner edits
 * in the app and useless after a fresh arkusz import, which recreates every
 * lesson. So a plan also keeps this: the class, subject and teacher by their
 * codes — which come from the arkusz and survive it — the part of the class,
 * and the block's length. A plan imported from Vulcan will be described the
 * same way, having no ids of ours at all.
 *
 * Three kinds, told apart by `kind`; a field that does not apply to a kind is
 * empty rather than a separate type, because the point of the thing is to be
 * compared and stored, and one flat shape does both simply.
 */
case class LessonDescription(
  /** "line", "group" (cross-class) or "individual" (tuition). */
  kind: String,
  /** Class names: one for a line or tuition, the drawn-from classes for a group. */
  classes: List[String],
  subject: String,
  teacher: Option[String],
  length: Int,
  /** A line's part of the class: WHOLE_CLASS, GROUP_1, GROUP_2. */
  part: Option[String] = None,
  /** A line's BASE or EXTENSION hours, kept apart as the lines are. */
  hours: Option[String] = None,
  /** A cross-class group's label. */
  group: Option[String] = None,
  /** Which of a class's tuition plans. */
  plan: Option[Int] = None
):
  /**
   * The same lesson whoever teaches it. A teacher on long leave hands their
   * hours to a replacement, and the lesson is still the lesson — the
   * replacement should take it at the same hour if they can.
   */
  def withoutTeacher: LessonDescription = copy(teacher = None)

object LessonDescription:
  given Encoder[LessonDescription] = deriveEncoder
  given Decoder[LessonDescription] = deriveDecoder

  /**
   * Describes placements against a school as it is now. A placement whose
   * lesson the school no longer has is not described: nothing true can be
   * said about it any more.
   */
  def describer(s: SchoolSnapshot): Placement => Option[LessonDescription] =
    val className   = s.classes.map(c => c.id -> c.name).toMap
    val subjectCode = s.subjects.map(x => x.id -> x.code).toMap
    val teacherCode = s.teachers.map(t => t.id -> t.code).toMap
    val lines       = s.lessonLines.map(l => l.id -> l).toMap
    val groups      = s.crossClassUnits.flatMap(u => u.groups.map(g => g.id -> (u, g))).toMap
    val tuition     = s.individualPlans.flatMap(p => p.lessons.map(l => l.id -> (p, l))).toMap

    def length(blocks: List[Int], index: Int) = blocks.lift(index)

    placement =>
      val block = placement.blockIndex
      (placement.lessonLineId, placement.crossClassGroupId, placement.individualLessonId) match
        case (Some(lineId), _, _) =>
          for
            line    <- lines.get(lineId)
            cls     <- className.get(line.classId)
            subject <- subjectCode.get(line.subjectId)
            len     <- length(line.blocks, block)
          yield LessonDescription("line", List(cls), subject, line.teacherId.flatMap(teacherCode.get),
            len, part = Some(line.audience.toString), hours = Some(line.kind.toString))
        case (_, Some(groupId), _) =>
          for
            (unit, group) <- groups.get(groupId)
            subject       <- subjectCode.get(unit.subjectId)
            len           <- length(unit.blocks, block)
          yield LessonDescription("group", group.classIds.flatMap(className.get).sorted, subject,
            group.teacherId.flatMap(teacherCode.get), len, group = Some(group.label))
        case (_, _, Some(lessonId)) =>
          for
            (plan, lesson) <- tuition.get(lessonId)
            cls            <- className.get(plan.classId)
            subject        <- subjectCode.get(lesson.subjectId)
            len            <- length(lesson.blocks, block)
          yield LessonDescription("individual", List(cls), subject,
            lesson.teacherId.flatMap(teacherCode.get), len, plan = Some(plan.ordinal))
        case _ => None
