package bel.api

import bel.domain.*
import bel.repository.*
import bel.solver.PlanEdit
import cats.effect.IO
import io.circe.{Decoder, DecodingFailure, Encoder, Json}
import io.circe.generic.semiauto.*
import io.circe.syntax.*
import org.http4s.*
import org.http4s.circe.CirceEntityCodec.*
import org.http4s.dsl.io.*
import java.util.UUID
import suite.server.ApiError

/**
 * Moving lessons by hand (MANUAL_EDITS.md).
 *
 * A generated week is never changed in place: editing starts by copying it
 * into a version of its own, and only such a copy takes edits. Every edit is
 * saved at once and answered with what it broke, and with its undo.
 */
object PlanEditView:
  import PlanView.given

  /** "ręcznie": the plan was copied for editing, and may be edited. */
  val ByHand = "ręcznie"

  given Encoder[PlanEdit.At] = deriveEncoder
  given Decoder[PlanEdit.At] = deriveDecoder

  /** `{kind: "move" | "swap" | "room" | "restore", …}` — one shape both ways. */
  given Encoder[PlanEdit.Edit] = Encoder.instance {
    case PlanEdit.Edit.Move(lesson, day, position) =>
      Json.obj("kind" -> "move".asJson, "lesson" -> lesson.asJson, "day" -> day.asJson, "position" -> position.asJson)
    case PlanEdit.Edit.Swap(lesson, other) =>
      Json.obj("kind" -> "swap".asJson, "lesson" -> lesson.asJson, "other" -> other.asJson)
    case PlanEdit.Edit.SetRoom(lesson, room) =>
      Json.obj("kind" -> "room".asJson, "lesson" -> lesson.asJson, "room" -> room.asJson)
    case PlanEdit.Edit.Restore(placements) =>
      Json.obj("kind" -> "restore".asJson, "placements" -> placements.asJson)
  }

  given Decoder[PlanEdit.Edit] = Decoder.instance { c =>
    c.get[String]("kind").flatMap {
      case "move" =>
        for l <- c.get[String]("lesson"); d <- c.get[Int]("day"); p <- c.get[Int]("position")
        yield PlanEdit.Edit.Move(l, d, p)
      case "swap" =>
        for l <- c.get[String]("lesson"); o <- c.get[String]("other") yield PlanEdit.Edit.Swap(l, o)
      case "room" =>
        for l <- c.get[String]("lesson"); r <- c.get[Option[UUID]]("room") yield PlanEdit.Edit.SetRoom(l, r)
      case "restore" =>
        c.get[List[PlanEdit.At]]("placements").map(PlanEdit.Edit.Restore(_))
      case other =>
        Left(DecodingFailure(s"unknown edit: $other", c.history))
    }
  }

  case class Started(id: UUID, name: String)

  /** What an edit did: the week's rules now, what got worse, and how to undo it. */
  case class Done(
    level: String,
    rulesKept: Int,
    rulesTotal: Int,
    conflicts: List[String],
    worse: List[PlanView.RuleResult],
    undo: PlanEdit.Edit
  )

  case class Picked(lesson: String)
  /** `level`: "ok", "warn" (only free periods or day length) or "bad". */
  case class MoveOption(day: Int, position: Int, level: String, problems: List[String])
  case class SwapOption(lesson: String, level: String, problems: List[String])
  case class Preview(moves: List[MoveOption], swaps: List[SwapOption])

  case class RoomOption(id: UUID, number: String, name: Option[String],
                        takenBy: Option[String], suitable: Boolean)

  given Encoder[Started]     = deriveEncoder
  given Encoder[Done]        = deriveEncoder
  given Decoder[Picked]      = deriveDecoder
  given Encoder[MoveOption]  = deriveEncoder
  given Encoder[SwapOption]  = deriveEncoder
  given Encoder[Preview]     = deriveEncoder
  given Encoder[RoomOption]  = deriveEncoder

  /** A rule as one line: what it says, and how often it is broken now. */
  def problem(r: PlanCheck.Rule): String =
    if r.detail.isEmpty then r.what else s"${r.what} (${r.detail})"

  def problems(v: PlanEdit.Verdict): List[String] = v.conflicts ++ v.worse.map(problem)

  def level(v: PlanEdit.Verdict): String = v.level match
    case PlanEdit.Level.Ok   => "ok"
    case PlanEdit.Level.Warn => "warn"
    case PlanEdit.Level.Bad  => "bad"

private object LessonParam extends QueryParamDecoderMatcher[String]("lesson")

class PlanEditRoutes(plans: PlanRepository, loader: SnapshotLoader):
  import PlanEditView.{*, given}

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {

    // Starting a session: the shown version, copied, made current. The base
    // stays in the history, and "Co się zmieniło" compares against it.
    case POST -> Root / "schools" / UUIDVar(schoolId) / "plans" / UUIDVar(planId) / "edit" =>
      withPlan(schoolId, planId) { (base, s, rooms) =>
        for
          placements <- plans.placements(planId)
          report = PlanEdit.check(s, rooms, placements)
          copy <- plans.save(schoolId, NewPlan(
                    name = s"Zmiany ręczne w „${base.name.take(90)}”",
                    madeBy = ByHand,
                    tookMillis = None,
                    rulesKept = Some(report.kept),
                    rulesTotal = Some(report.rules.size),
                    randomSeed = None,
                    placements = placements,
                    basedOn = Some(base.id)))
          _ <- plans.makeCurrent(schoolId, copy.id)
          response <- Created(Started(copy.id, copy.name).asJson)
        yield response
      }

    case req @ POST -> Root / "schools" / UUIDVar(schoolId) / "plans" / UUIDVar(planId) / "edits" =>
      editable(schoolId, planId) { (_, s, rooms) =>
        req.as[PlanEdit.Edit].flatMap { edit =>
          plans.placements(planId).flatMap { before =>
            PlanEdit(s, before, edit, rooms) match
              case Left(why) => UnprocessableContent(ApiError.body(why))
              case Right(after) =>
                val verdict = PlanEdit.judge(s, rooms, before, PlanEdit.check(s, rooms, before), after)
                val was = before.map(p => p.key -> p).toMap
                val changed = after.filter(p => was.get(p.key).exists(_ != p))
                for
                  _ <- plans.edit(planId, changed, verdict.report.kept, verdict.report.rules.size)
                  response <- Ok(Done(
                    level(verdict), verdict.report.kept, verdict.report.rules.size, verdict.conflicts,
                    verdict.worse.map(r => PlanView.RuleResult(r.code, r.what, r.ok, r.detail)),
                    PlanEdit.undo(before, after)).asJson)
                yield response
          }
        }
      }

    // Where a picked lesson could go. Judged on the plan being edited, so it
    // is offered only there.
    case req @ POST -> Root / "schools" / UUIDVar(schoolId) / "plans" / UUIDVar(planId) / "preview" =>
      editable(schoolId, planId) { (_, s, rooms) =>
        req.as[Picked].flatMap { picked =>
          plans.placements(planId).flatMap { placements =>
            IO.blocking(PlanEdit.preview(s, rooms, placements, picked.lesson)).flatMap {
              case Left(why) => NotFound(ApiError.body(why))
              case Right((moves, swaps)) =>
                Ok(Preview(
                  moves.map(m => MoveOption(m.day, m.position, level(m.verdict), problems(m.verdict))),
                  swaps.map(x => SwapOption(x.other, level(x.verdict), problems(x.verdict)))).asJson)
            }
          }
        }
      }

    case GET -> Root / "schools" / UUIDVar(schoolId) / "plans" / UUIDVar(planId) / "rooms" :? LessonParam(lesson) =>
      withPlan(schoolId, planId) { (_, s, rooms) =>
        plans.placements(planId).flatMap { placements =>
          PlanEdit.roomsFor(s, rooms, placements, lesson) match
            case Left(why) => NotFound(ApiError.body(why))
            case Right(options) =>
              Ok(options.map(o => RoomOption(o.room.id, o.room.number, o.room.name, o.takenBy, o.suitable)).asJson)
        }
      }
  }

  private def withPlan(schoolId: UUID, planId: UUID)(
      f: (Plan, SchoolSnapshot, List[Room]) => IO[Response[IO]]): IO[Response[IO]] =
    plans.find(planId).flatMap {
      case Some(plan) if plan.schoolId == schoolId =>
        loader.loadWithRooms(schoolId).flatMap {
          case Some((s, rooms)) => f(plan, s, rooms)
          case None             => NotFound(ApiError.body("Nie ma takiej szkoły"))
        }
      case _ => NotFound(ApiError.body("Nie ma takiej wersji planu"))
    }

  /** Only a copy made for editing: a generated week stays as it was found. */
  private def editable(schoolId: UUID, planId: UUID)(
      f: (Plan, SchoolSnapshot, List[Room]) => IO[Response[IO]]): IO[Response[IO]] =
    withPlan(schoolId, planId) { (plan, s, rooms) =>
      if plan.madeBy == ByHand then f(plan, s, rooms)
      else Conflict(ApiError.body("Tę wersję zmienia się przez „Edytuj plan”, które robi jej kopię"))
    }
