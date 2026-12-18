package bel.domain

import java.time.OffsetDateTime
import java.util.UUID

/**
 * A week, as laid out.
 *
 * Kept as a thing in its own right rather than written back over the data it
 * came from: the school builds a plan twice a year and wants to hold what it
 * has against what it might have, and going back to the old one should be a
 * matter of saying so rather than of undoing a thousand edits.
 */
case class Plan(
  id: UUID,
  schoolId: UUID,
  name: String,
  createdAt: OffsetDateTime,
  /** Which program laid it out — "fet" or "belfer". */
  madeBy: String,
  tookMillis: Option[Int],
  /** What the checker made of it when it was saved. */
  rulesKept: Option[Int],
  rulesTotal: Option[Int],
  /**
   * The six components FET was rolled with, comma-separated — null for plans
   * made before they were recorded, which cannot be reproduced and should not
   * pretend otherwise.
   */
  randomSeed: Option[String],
  /** Where it was found: "serwer", or a remote worker's name (ADR 0007). */
  madeOn: Option[String] = None,
  /** The version it was re-planned from (REPLAN.md), if it was. */
  basedOn: Option[UUID] = None
):
  def sound: Boolean = (rulesKept, rulesTotal) match
    case (Some(kept), Some(total)) => kept == total
    case _                         => false

/** One lesson at one hour. Exactly one of the two references is set. */
case class Placement(
  lessonLineId: Option[UUID],
  crossClassGroupId: Option[UUID],
  individualLessonId: Option[UUID],
  blockIndex: Int,
  /** One-based, as the bell schedule is. */
  dayOfWeek: Int,
  position: Int,
  roomId: Option[UUID],
  /**
   * What the lesson is, for when its id no longer finds it (REPLAN.md §3).
   * Written when the plan is saved; empty for a placement made before that
   * whose lesson was gone by the time older plans were described.
   */
  lesson: Option[LessonDescription] = None
):
  /**
   * Which lesson and which block, as the screen names it back when moving
   * one (MANUAL_EDITS.md §5). Unique within a plan: the database holds each
   * of the three to one placement per block.
   */
  def key: String =
    lessonLineId.map(id => s"line|$id|$blockIndex")
      .orElse(crossClassGroupId.map(id => s"group|$id|$blockIndex"))
      .orElse(individualLessonId.map(id => s"individual|$id|$blockIndex"))
      .getOrElse(s"none|$blockIndex")

case class NewPlan(
  name: String,
  madeBy: String,
  tookMillis: Option[Int],
  rulesKept: Option[Int],
  rulesTotal: Option[Int],
  randomSeed: Option[String],
  placements: List[Placement],
  madeOn: Option[String] = None,
  basedOn: Option[UUID] = None
)
