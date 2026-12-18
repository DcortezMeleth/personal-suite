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
    val todays = today.map { ref =>
      val p = placementOf(ref)
      ref -> p.copy(lesson = describe(p))
    }
    val refOf = todays.map((ref, p) => idOf(p) -> ref).toMap
    val paired = pairs(todays.map(_._2), base)
    val kept = paired.pairs.map((now, was) => refOf(idOf(now)) -> was).toMap
    Matching(kept, today.filterNot(kept.contains), paired.removed)

  /** Two lists of placements paired lesson for lesson; what neither side has a partner for, apart. */
  case class Pairs(pairs: List[(Placement, Placement)], added: List[Placement], removed: List[Placement])

  /**
   * Pairs each placement of `now` with the one in `was` that is the same
   * lesson — by id first, then by what it is (REPLAN.md §3). Used to re-plan
   * (today's lessons against a version) and to say what moved (one version
   * against another). Each side carries its descriptions; `now`'s may be
   * freshly made, `was`'s are what was stored.
   */
  def pairs(now: List[Placement], was: List[Placement]): Pairs =
    val nowById = now.map(p => idOf(p) -> p).toMap

    // 1. By id — exact, and the common case. A block whose length changed
    //    is not the same block, though: a double that became a single has
    //    nothing to keep.
    val byId: List[(Placement, Placement)] = was.flatMap { w =>
      nowById.get(idOf(w)).collect { case n if sameLength(w.lesson, n.lesson) => n -> w }
    }
    val takenNow = byId.map(_._1).toSet
    val takenWas = byId.map(_._2).toSet

    // 2. By what the lesson is, whoever teaches it. Among several candidates
    //    the same teacher pairs first, then the rest in block order.
    val leftNow = now.filterNot(takenNow).flatMap(p => p.lesson.map(p -> _))
    val leftWas = was.filterNot(takenWas).flatMap(p => p.lesson.map(p -> _))
    val wasByKey = leftWas.groupBy(_._2.withoutTeacher)
    val byDescription = leftNow.groupBy(_._2.withoutTeacher).toList.flatMap { (key, nows) =>
      pair(nows.sortBy(_._1.blockIndex), wasByKey.getOrElse(key, Nil).sortBy(_._1.blockIndex))
    }

    val all = byId ++ byDescription
    val pairedNow = all.map(_._1).toSet
    val pairedWas = all.map(_._2).toSet
    Pairs(all, now.filterNot(pairedNow), was.filterNot(pairedWas))

  /** Same teacher first, then in order; each side used once. */
  private def pair(nows: List[(Placement, LessonDescription)],
                   wases: List[(Placement, LessonDescription)]): List[(Placement, Placement)] =
    val (first, leftWas) = nows.foldLeft((List.empty[(Placement, Placement)], wases)) {
      case ((acc, left), (n, d)) =>
        left.indexWhere((_, w) => w.teacher == d.teacher) match
          case -1 => (acc, left)
          case i  => ((n -> left(i)._1) :: acc, left.patch(i, Nil, 1))
    }
    val paired = first.map(_._1).toSet
    val rest = nows.map(_._1).filterNot(paired).zip(leftWas.map(_._1))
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

  /**
   * What changed from one version to another, lesson by lesson: moved to
   * another hour, new, or gone. A lesson at the same hour in another room
   * is counted, not listed — the timetable people carry is hours.
   */
  case class Changes(
    total: Int,
    stayed: Int,
    moved: List[(Placement, Placement)],
    roomOnly: Int,
    added: List[Placement],
    removed: List[Placement]
  )

  def changes(now: List[Placement], was: List[Placement]): Changes =
    val p = pairs(now, was)
    val (same, moved) = p.pairs.partition((n, w) => n.dayOfWeek == w.dayOfWeek && n.position == w.position)
    Changes(now.size, same.size, moved, same.count((n, w) => n.roomId != w.roomId), p.added, p.removed)
