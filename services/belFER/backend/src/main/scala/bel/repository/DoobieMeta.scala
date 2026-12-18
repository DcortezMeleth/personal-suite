package bel.repository

import bel.domain.{LessonAudience, LessonDescription, LessonKind}
import doobie.*
import doobie.postgres.implicits.*
import io.circe.parser.decode
import io.circe.syntax.*
import org.postgresql.util.PGobject

/**
 * Postgres enum types, mapped centrally so every repository reads them the
 * same way. Mirrors delFIN's `fin.repository.DoobieMeta`.
 */
object DoobieMeta:

  given Meta[LessonAudience] =
    pgEnumStringOpt("lesson_audience", LessonAudience.parse, _.toString)

  given Meta[LessonKind] =
    pgEnumStringOpt("lesson_kind", LessonKind.parse, _.toString)

  private given cats.Show[PGobject] = cats.Show.fromToString

  /** A placement's lesson, kept as jsonb (REPLAN.md §3). */
  given Meta[LessonDescription] =
    Meta.Advanced.other[PGobject]("jsonb").tiemap(o =>
      decode[LessonDescription](o.getValue).left.map(_.getMessage)
    )(d =>
      val o = PGobject()
      o.setType("jsonb")
      o.setValue(d.asJson.noSpaces)
      o)
