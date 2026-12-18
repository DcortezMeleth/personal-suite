package bel.solver

import bel.domain.{LessonDescription, Placement, SchoolSnapshot}

/**
 * Which of today's lessons were where in an earlier version (REPLAN.md §3).
 *
 * Re-planning asks FET to keep each lesson where the base version had it, so
 * first it has to know which lesson was which. Ids answer that while the
 * planner edits in the app; after a fresh arkusz import, or for a plan that
 * came from Vulcan, only what the lessons are can.
 */
object Replan:

  /**
   * The outcome: today's lessons with the base placement each keeps, today's
   * lessons the base never had, and base placements with no lesson today.
   */
  case class Matching(
    kept: Map[LessonRef, Placement],
    fresh: List[LessonRef],
    removed: List[Placement]
  )

  def matching(snapshot: SchoolSnapshot, today: List[LessonRef], base: List[Placement]): Matching =
    val describe = LessonDescription.describer(snapshot)
    val described = today.map(ref => ref -> describe(placementOf(ref)))
    val todayById = described.map((ref, d) => idOf(ref) -> (ref, d)).toMap

    // 1. By id — exact, and the common case. A block whose length changed
    //    is not the same block, though: a double that became a single has
    //    nothing to keep.
    val byId: List[(LessonRef, Placement)] = base.flatMap { p =>
      todayById.get(idOf(p)).collect {
        case (ref, d) if sameLength(p.lesson, d) => ref -> p
      }
    }
    val takenRefs = byId.map(_._1).toSet
    val takenBase = byId.map(_._2).toSet

    // 2. By what the lesson is, whoever teaches it. Among several candidates
    //    the same teacher pairs first, then the rest in block order.
    val leftToday = described.collect {
      case (ref, Some(d)) if !takenRefs(ref) => (ref, d)
    }
    val leftBase = base.filterNot(takenBase).flatMap(p => p.lesson.map(p -> _))
    val todayByKey = leftToday.groupBy(_._2.withoutTeacher)
    val baseByKey = leftBase.groupBy(_._2.withoutTeacher)
    val byDescription: List[(LessonRef, Placement)] = todayByKey.toList.flatMap { (key, todays) =>
      pair(
        todays.sortBy((ref, _) => blockOf(ref)),
        baseByKey.getOrElse(key, Nil).sortBy((p, _) => p.blockIndex))
    }

    val kept = (byId ++ byDescription).toMap
    val used = kept.values.toSet
    Matching(kept, today.filterNot(kept.contains), base.filterNot(used))

  /** Same teacher first, then in order; each side used once. */
  private def pair(todays: List[(LessonRef, LessonDescription)],
                   bases: List[(Placement, LessonDescription)]): List[(LessonRef, Placement)] =
    val sameTeacher = todays.foldLeft((List.empty[(LessonRef, Placement)], bases)) {
      case ((acc, left), (ref, d)) =>
        left.indexWhere((_, b) => b.teacher == d.teacher) match
          case -1 => (acc, left)
          case i  => ((ref -> left(i)._1) :: acc, left.patch(i, Nil, 1))
    }
    val (first, leftBases) = sameTeacher
    val paired = first.map(_._1).toSet
    val rest = todays.filterNot((ref, _) => paired(ref)).map(_._1).zip(leftBases.map(_._1))
    first.reverse ++ rest

  private def sameLength(stored: Option[LessonDescription], today: Option[LessonDescription]) =
    (stored, today) match
      case (Some(a), Some(b)) => a.length == b.length
      case _                  => true

  /** A placement's identity without a time: what the describer reads. */
  private def placementOf(ref: LessonRef): Placement = ref match
    case LessonRef.Line(line, block)                  => Placement(Some(line), None, None, block, 0, 0, None)
    case LessonRef.CrossClassGroupRef(_, group, block) => Placement(None, Some(group), None, block, 0, 0, None)
    case LessonRef.Individual(lesson, block)          => Placement(None, None, Some(lesson), block, 0, 0, None)

  private type Id = (Option[java.util.UUID], Option[java.util.UUID], Option[java.util.UUID], Int)

  private def idOf(p: Placement): Id =
    (p.lessonLineId, p.crossClassGroupId, p.individualLessonId, p.blockIndex)

  private def idOf(ref: LessonRef): Id = idOf(placementOf(ref))

  private def blockOf(ref: LessonRef) = placementOf(ref).blockIndex
