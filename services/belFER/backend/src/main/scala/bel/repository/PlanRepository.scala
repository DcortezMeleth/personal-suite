package bel.repository

import bel.domain.*
import cats.effect.IO
import doobie.*
import doobie.implicits.*
import doobie.postgres.implicits.*
import java.util.UUID
import DoobieMeta.given

class PlanRepository(xa: Transactor[IO]):

  // Qualified, because `current` joins two tables that both carry a school.
  private val columns =
    fr"""plan.id, plan.school_id, plan.name, plan.created_at, plan.made_by,
         plan.took_millis, plan.rules_kept, plan.rules_total, plan.random_seed,
         plan.made_on, plan.based_on"""

  def list(schoolId: UUID): IO[List[Plan]] =
    (fr"SELECT" ++ columns ++
      fr"FROM plan WHERE plan.school_id = $schoolId ORDER BY plan.created_at DESC")
      .query[Plan].to[List].transact(xa)

  def find(id: UUID): IO[Option[Plan]] =
    (fr"SELECT" ++ columns ++ fr"FROM plan WHERE plan.id = $id")
      .query[Plan].option.transact(xa)

  def placements(planId: UUID): IO[List[Placement]] =
    sql"""
      SELECT lesson_line_id, cross_class_group_id, individual_lesson_id, block_index,
             day_of_week, position, room_id, lesson
      FROM plan_placement WHERE plan_id = $planId
      ORDER BY day_of_week, position
    """.query[Placement].to[List].transact(xa)

  /**
   * A school's placements that do not yet say what their lesson is, by their
   * own id — plans saved before placements described themselves (V23).
   */
  def undescribed(schoolId: UUID): IO[List[(UUID, Placement)]] =
    sql"""
      SELECT pp.id, pp.lesson_line_id, pp.cross_class_group_id, pp.individual_lesson_id,
             pp.block_index, pp.day_of_week, pp.position, pp.room_id, pp.lesson
      FROM plan_placement pp JOIN plan ON plan.id = pp.plan_id
      WHERE plan.school_id = $schoolId AND pp.lesson IS NULL
    """.query[(UUID, Placement)].to[List].transact(xa)

  def describe(lessons: List[(UUID, LessonDescription)]): IO[Int] =
    Update[(LessonDescription, UUID)]("UPDATE plan_placement SET lesson = ? WHERE id = ?")
      .updateMany(lessons.map(_.swap)).transact(xa)

  /**
   * A plan and everything in it, or neither.
   *
   * One transaction on purpose: a timetable missing a hundred of its lessons
   * is worse than no timetable, because it looks like one.
   */
  def save(schoolId: UUID, plan: NewPlan): IO[Plan] =
    val insert =
      sql"""
        INSERT INTO plan (school_id, name, made_by, took_millis, rules_kept,
                          rules_total, random_seed, made_on, based_on)
        VALUES ($schoolId, ${plan.name.trim}, ${plan.madeBy},
                ${plan.tookMillis}, ${plan.rulesKept}, ${plan.rulesTotal},
                ${plan.randomSeed}, ${plan.madeOn}, ${plan.basedOn})
      """.update.withUniqueGeneratedKeys[UUID]("id")

    val tx = for
      id <- insert
      _  <- Update[(UUID, Placement)](
              """INSERT INTO plan_placement
                   (plan_id, lesson_line_id, cross_class_group_id, individual_lesson_id,
                    block_index, day_of_week, position, room_id, lesson)
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)"""
            ).updateMany(plan.placements.map(id -> _))
      saved <- (fr"SELECT" ++ columns ++ fr"FROM plan WHERE plan.id = $id").query[Plan].unique
    yield saved
    tx.transact(xa)

  /**
   * A hand edit, saved (MANUAL_EDITS.md): the placements it changed at their
   * new hours and rooms, and what the checker now makes of the week — in one
   * transaction, so the "reguły" a version shows are always its own.
   */
  def edit(planId: UUID, changed: List[Placement], rulesKept: Int, rulesTotal: Int): IO[Unit] =
    def by(column: String, rows: List[(Int, Int, Option[UUID], UUID, Int)]) =
      Update[(Int, Int, Option[UUID], UUID, UUID, Int)](
        s"""UPDATE plan_placement SET day_of_week = ?, position = ?, room_id = ?
            WHERE plan_id = ? AND $column = ? AND block_index = ?"""
      ).updateMany(rows.map((d, p, r, id, b) => (d, p, r, planId, id, b)))
    def rows(id: Placement => Option[UUID]) =
      changed.flatMap(p => id(p).map(i => (p.dayOfWeek, p.position, p.roomId, i, p.blockIndex)))
    val tx = for
      _ <- by("lesson_line_id", rows(_.lessonLineId))
      _ <- by("cross_class_group_id", rows(_.crossClassGroupId))
      _ <- by("individual_lesson_id", rows(_.individualLessonId))
      _ <- sql"UPDATE plan SET rules_kept = $rulesKept, rules_total = $rulesTotal WHERE id = $planId".update.run
    yield ()
    tx.transact(xa)

  /** Which plan the school is actually running. */
  def current(schoolId: UUID): IO[Option[Plan]] =
    (fr"SELECT" ++ columns ++ fr"""
       FROM plan JOIN plan_current ON plan_current.plan_id = plan.id
       WHERE plan.school_id = $schoolId""")
      .query[Plan].option.transact(xa)

  def makeCurrent(schoolId: UUID, planId: UUID): IO[Unit] =
    sql"""
      INSERT INTO plan_current (school_id, plan_id) VALUES ($schoolId, $planId)
      ON CONFLICT (school_id) DO UPDATE SET plan_id = EXCLUDED.plan_id
    """.update.run.transact(xa).void

  def rename(id: UUID, name: String): IO[Unit] =
    sql"UPDATE plan SET name = ${name.trim} WHERE id = $id".update.run.transact(xa).void

  /**
   * Deletes a plan the school is not running. The check and the delete are one
   * statement, so a plan made current a moment earlier is not lost: false
   * when it is (or has become) the current one, or does not exist.
   */
  def deleteUnlessCurrent(schoolId: UUID, id: UUID): IO[Boolean] =
    sql"""
      DELETE FROM plan WHERE id = $id AND school_id = $schoolId
        AND NOT EXISTS (SELECT 1 FROM plan_current WHERE plan_current.plan_id = plan.id)
    """.update.run.transact(xa).map(_ > 0)

  def delete(id: UUID): IO[Boolean] =
    sql"DELETE FROM plan WHERE id = $id".update.run.transact(xa).map(_ > 0)
