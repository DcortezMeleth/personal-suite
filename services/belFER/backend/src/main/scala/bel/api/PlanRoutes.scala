package bel.api

import bel.domain.*
import bel.repository.*
import bel.solver.{PlanGenerationRuns, PlanGenerator, RemoteWork, Replan}
import cats.effect.IO
import io.circe.{Decoder, Encoder}
import io.circe.generic.semiauto.*
import io.circe.syntax.*
import org.http4s.*
import org.http4s.circe.CirceEntityCodec.*
import org.http4s.dsl.io.*
import java.util.UUID
import suite.server.ApiError

/**
 * A plan, in the shape a screen needs it.
 *
 * Every name is resolved here rather than in the browser. A timetable is read
 * far more often than it is built, and the four views the school asked for —
 * by class, by teacher, by room, the whole school at once — are the same
 * lessons grouped four ways. Sending them once, with everything already named,
 * lets the screen do nothing but group and draw.
 *
 * The resolving itself is PlanLayout's, in the domain, because the sheet the
 * solver prints needs exactly the same thing and used to do it again.
 */
object PlanView:

  /** One lesson, at one hour, with everyone it concerns. */
  type Entry = PlanLayout.Lesson

  case class Timetable(
    planId: UUID,
    name: String,
    madeBy: String,
    createdAt: String,
    rulesKept: Option[Int],
    rulesTotal: Option[Int],
    /** The dice FET was rolled with, so this week can be had again. */
    randomSeed: Option[String],
    days: List[String],
    slotsPerDay: Int,
    classes: List[String],
    teachers: List[String],
    rooms: List[String],
    entries: List[Entry],
    /**
     * Placements naming a lesson the school no longer has — normally zero.
     * Shown rather than dropped, so that a plan missing hours cannot look
     * like a plan that is simply shorter.
     */
    unresolved: Int
  )

  /**
   * A teacher's idle hours in the finished week.
   *
   * An okienko is an hour with nothing in it between two that have something,
   * on one day. Hours before the first lesson and after the last are not
   * windows — the teacher is simply not in yet, or has gone.
   */
  case class TeacherGaps(
    teacher: String,
    /** Idle hours across the week. */
    gaps: Int,
    /** The longest unbroken run of them, which is what the rule bounds. */
    longestRun: Int,
    /** Days that have at least one. */
    days: Int
  )

  /** One rule, as the generate screen reports it. */
  case class RuleResult(code: String, what: String, ok: Boolean, detail: String)

  /**
   * A generation run, in whatever state it is in.
   *
   * One shape for all of them rather than a union, because the screen asks
   * the same question repeatedly and wants the same answer back each time
   * with more of it filled in. `status` is "running", "saved", "rejected",
   * "stopped", "cancelled" or "failed" — FET answering is not the same as FET
   * answering well, and a week that breaks a rule is shown rather than kept.
   */
  case class Generation(
    status: String,
    startedAt: String,
    finishedAt: Option[String],
    tookMillis: Option[Long],
    planId: Option[UUID],
    placed: Option[Int],
    unplaced: Option[Int],
    rulesKept: Option[Int],
    rulesTotal: Option[Int],
    broken: List[RuleResult],
    /** Rules this check cannot speak to, so "15 of 15" is not read as "all". */
    notChecked: List[String],
    /** Why it failed, when it did. */
    message: Option[String],
    /**
     * How far the search has got, while it is still going.
     *
     * A high-water mark rather than a position — FET backtracks constantly —
     * so it climbs and then sits still, which is itself the useful signal: a
     * run stuck on the same number for an hour is not slow, it is wedged.
     */
    placedSoFar: Option[Int],
    /** What that is out of. */
    activities: Option[Int],
    /**
     * Who is searching, while it runs: this server, and any remote worker
     * that has joined (ADR 0007). Empty once it is over.
     */
    searchers: List[Searcher] = Nil,
    /** Where the saved week was found: "serwer" or a worker's name. */
    foundOn: Option[String] = None,
    /** For a re-plan: the version it starts from. */
    basedOn: Option[UUID] = None
  )

  /** One machine taking part in a run, and how many searches it is running. */
  case class Searcher(where: String, searches: Int, placed: Option[Int])

  case class Summary(
    id: UUID,
    name: String,
    madeBy: String,
    createdAt: String,
    tookMillis: Option[Int],
    rulesKept: Option[Int],
    rulesTotal: Option[Int],
    randomSeed: Option[String],
    current: Boolean,
    madeOn: Option[String],
    /** The version it was re-planned from, if it was (REPLAN.md). */
    basedOn: Option[UUID] = None
  )

  /** What a planner may change about a saved plan: only what it is called. */
  case class Rename(name: String)
  given Decoder[Rename] = deriveDecoder

  /** One lesson that is not where it was, or was not there, or is no longer. */
  case class Change(
    /** "moved", "added" or "removed". */
    change: String,
    classes: List[String],
    subject: String,
    teacher: Option[String],
    from: Option[Slot],
    to: Option[Slot]
  )
  case class Slot(day: String, position: Int)

  /** What changed from one version to another (REPLAN.md §2). */
  case class Changes(
    againstId: UUID,
    againstName: String,
    total: Int,
    stayed: Int,
    moved: Int,
    roomOnly: Int,
    added: Int,
    removed: Int,
    lessons: List[Change]
  )


  given Encoder[Entry]     = deriveEncoder
  given Encoder[Timetable] = deriveEncoder
  given Encoder[Summary]     = deriveEncoder
  given Encoder[RuleResult]  = deriveEncoder
  given Encoder[Searcher]    = deriveEncoder
  given Encoder[Slot]        = deriveEncoder
  given Encoder[Change]      = deriveEncoder
  given Encoder[Changes]     = deriveEncoder
  given Encoder[Generation]  = deriveEncoder
  given Encoder[TeacherGaps] = deriveEncoder

/** `?against=` — the version to compare with, when not the one a plan was re-planned from. */
private given QueryParamDecoder[UUID] =
  QueryParamDecoder[String].emap(s =>
    scala.util.Try(UUID.fromString(s)).toEither.left.map(e => ParseFailure("against", e.getMessage)))

private object Against extends OptionalQueryParamDecoderMatcher[UUID]("against")

class PlanRoutes(plans: PlanRepository, loader: SnapshotLoader,
                 generation: PlanGenerationRuns,
                 remote: Option[RemoteWork] = None, localSearches: Int = 1):

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {

    case GET -> Root / "schools" / UUIDVar(schoolId) / "plans" =>
      for
        all <- plans.list(schoolId)
        current <- plans.current(schoolId)
        body = all.map(p => PlanView.Summary(
          p.id, p.name, p.madeBy, p.createdAt.toString, p.tookMillis,
          p.rulesKept, p.rulesTotal, p.randomSeed, current.exists(_.id == p.id), p.madeOn,
          p.basedOn))
        response <- Ok(body.asJson)
      yield response

    // The plan the school is actually running. Everything else is history, so
    // this is the one a screen wants without being told which.
    case GET -> Root / "schools" / UUIDVar(schoolId) / "plans" / "current" =>
      plans.current(schoolId).flatMap {
        case None       => NotFound(ApiError.body("Nie ma jeszcze żadnego planu"))
        case Some(plan) => timetable(schoolId, plan)
      }

    // Only the teachers who have any: a list of sixty names, fifty of them
    // zero, hides the three that are worth looking at.
    case GET -> Root / "schools" / UUIDVar(schoolId) / "plans" / "current" / "gaps" =>
      plans.current(schoolId).flatMap {
        case None => NotFound(ApiError.body("Nie ma jeszcze żadnego planu"))
        case Some(plan) =>
          loader.loadWithRooms(schoolId).flatMap {
            case None => NotFound(ApiError.body("Nie ma takiej szkoły"))
            case Some((s, allRooms)) =>
              for
                placements <- plans.placements(plan.id)
                body = gapsOf(PlanLayout.of(s, placements, allRooms).lessons)
                response <- Ok(body.asJson)
              yield response
          }
      }

    case GET -> Root / "schools" / UUIDVar(schoolId) / "plans" / UUIDVar(planId) =>
      plans.find(planId).flatMap {
        case Some(plan) if plan.schoolId == schoolId => timetable(schoolId, plan)
        case _ => NotFound(ApiError.body("Nie ma takiego planu"))
      }

    // Started, not waited on: laying out a week takes a minute or two and
    // every hop in between has an opinion about how long a reply may take.
    // Answers with the run so that pressing twice joins the one already
    // going rather than starting a second search.
    //
    // Refused up front when Kontrola already says no week exists: a search
    // cannot find what counting has ruled out, and before this it would spend
    // an hour trying.
    case POST -> Root / "schools" / UUIDVar(schoolId) / "plans" / "generate" =>
      startUnlessRuledOut(schoolId, PlanGenerator.Request.Fresh)

    // A week from an earlier version, fitted to today's school and moved as
    // little as it can be (REPLAN.md). Refused on the same grounds as a fresh
    // one, and answered the same way: the run, which the generation status
    // then follows.
    case POST -> Root / "schools" / UUIDVar(schoolId) / "plans" / UUIDVar(planId) / "replan" =>
      plans.find(planId).flatMap {
        case Some(base) if base.schoolId == schoolId =>
          startUnlessRuledOut(schoolId, PlanGenerator.Request.Replan(planId))
        case _ => NotFound(ApiError.body("Nie ma takiej wersji planu"))
      }

    // What moved between a version and the one it was re-planned from — or
    // any other version, given as `against`.
    case GET -> Root / "schools" / UUIDVar(schoolId) / "plans" / UUIDVar(planId) / "changes" :? Against(against) =>
      plans.find(planId).flatMap {
        case Some(plan) if plan.schoolId == schoolId =>
          against.orElse(plan.basedOn) match
            case None => NotFound(ApiError.body("Ta wersja nie powstała z innej — nie ma z czym porównać"))
            case Some(otherId) =>
              plans.find(otherId).flatMap {
                case Some(other) if other.schoolId == schoolId =>
                  for
                    now      <- plans.placements(planId)
                    was      <- plans.placements(otherId)
                    snapshot <- loader.load(schoolId)
                    response <- Ok(changesView(other, Replan.changes(now, was), snapshot).asJson)
                  yield response
                case _ => NotFound(ApiError.body("Nie ma takiej wersji planu"))
              }
        case _ => NotFound(ApiError.body("Nie ma takiej wersji planu"))
      }

    // Stopping one somebody no longer wants. Asked for rather than imposed:
    // FET answers SIGTERM by writing down how far it got and which lesson it
    // could not get past, so the run settles carrying that rather than
    // vanishing. No plan comes of it — a week missing half its lessons is not
    // a worse week, it is not one — and the school's own plan is untouched.
    case DELETE -> Root / "schools" / UUIDVar(schoolId) / "plans" / "generation" =>
      generation.cancel(schoolId).flatMap {
        case None      => NotFound(ApiError.body("Nie uruchamiano jeszcze układania"))
        case Some(run) => viewOf(schoolId, run).flatMap(v => Ok(v.asJson))
      }

    // What became of it. Also how a reloaded page finds a run still going.
    case GET -> Root / "schools" / UUIDVar(schoolId) / "plans" / "generation" =>
      generation.status(schoolId).flatMap {
        case None      => NotFound(ApiError.body("Nie uruchamiano jeszcze układania"))
        case Some(run) => viewOf(schoolId, run).flatMap(v => Ok(v.asJson))
      }

    case POST -> Root / "schools" / UUIDVar(schoolId) / "plans" / UUIDVar(planId) / "current" =>
      plans.find(planId).flatMap {
        case Some(plan) if plan.schoolId == schoolId =>
          plans.makeCurrent(schoolId, planId) *> NoContent()
        case _ => NotFound(ApiError.body("Nie ma takiego planu"))
      }

    // A name is how a planner tells "wariant z późniejszymi startami" from
    // the run before it; the lessons themselves are never edited here.
    case req @ PUT -> Root / "schools" / UUIDVar(schoolId) / "plans" / UUIDVar(planId) =>
      req.as[PlanView.Rename].flatMap { body =>
        val name = body.name.trim
        if name.isEmpty then UnprocessableContent(ApiError.body("Podaj nazwę planu"))
        else if name.length > 120 then UnprocessableContent(ApiError.body("Nazwa może mieć najwyżej 120 znaków"))
        else plans.find(planId).flatMap {
          case Some(plan) if plan.schoolId == schoolId => plans.rename(planId, name) *> NoContent()
          case _ => NotFound(ApiError.body("Nie ma takiego planu"))
        }
      }

    // History may be pruned, but never the plan the school is running: that
    // would leave it with none, and the timetable page blank.
    case DELETE -> Root / "schools" / UUIDVar(schoolId) / "plans" / UUIDVar(planId) =>
      plans.find(planId).flatMap {
        case Some(plan) if plan.schoolId == schoolId =>
          plans.deleteUnlessCurrent(schoolId, planId).flatMap {
            case true  => NoContent()
            case false => Conflict(ApiError.body(
              "To obecny plan szkoły — najpierw ustaw jako obecny inny plan"))
          }
        case _ => NotFound(ApiError.body("Nie ma takiego planu"))
      }
  }

  /**
   * What moved, for people: subjects by name where the school still has
   * them, days by name, classes in order.
   */
  private def changesView(against: Plan, c: Replan.Changes,
                          snapshot: Option[SchoolSnapshot]): PlanView.Changes =
    val subjectName = snapshot.fold(Map.empty[String, String])(_.subjects.map(s => s.code -> s.name).toMap)
    def slot(p: Placement) = PlanView.Slot(SchoolWeek.DayNames(p.dayOfWeek - 1), p.position)
    def change(kind: String, lesson: Option[LessonDescription], from: Option[Placement], to: Option[Placement]) =
      lesson.map(d => PlanView.Change(kind, d.classes, subjectName.getOrElse(d.subject, d.subject),
        d.teacher, from.map(slot), to.map(slot)))
    val lessons =
      c.moved.flatMap((n, w) => change("moved", n.lesson.orElse(w.lesson), Some(w), Some(n))) ++
        c.added.flatMap(n => change("added", n.lesson, None, Some(n))) ++
        c.removed.flatMap(w => change("removed", w.lesson, Some(w), None))
    PlanView.Changes(against.id, against.name, c.total, c.stayed, c.moved.size, c.roomOnly,
      c.added.size, c.removed.size,
      lessons.sortBy(l => (l.classes.headOption.getOrElse(""), l.subject, l.from.map(_.position), l.to.map(_.position))))

  /**
   * Starts a run unless Kontrola already says no week exists: a search
   * cannot find what counting has ruled out, and before this it would spend
   * an hour trying. Answers with the run, so pressing twice joins it.
   */
  private def startUnlessRuledOut(schoolId: UUID, request: PlanGenerator.Request): IO[Response[IO]] =
    loader.load(schoolId).flatMap {
      case None => NotFound(ApiError.body("Nie ma takiej szkoły"))
      case Some(s) =>
        Validation.ruleOutAnyWeek(s) match
          case Nil =>
            generation.start(schoolId, request).flatMap(run => viewOf(schoolId, run).flatMap(v => Accepted(v.asJson)))
          case blocking =>
            UnprocessableContent(ApiError.body(
              "Tego planu nie da się ułożyć — popraw najpierw na stronie Kontrola: " +
                blocking.map(f => s"${f.subject}: ${f.message}").mkString("; ")))
    }

  /**
   * The run, and while it is going, who is searching: this server's own
   * searches, and any remote worker heard from lately (ADR 0007).
   */
  private def viewOf(schoolId: UUID, run: PlanGenerationRuns.Run): IO[PlanView.Generation] =
    val seen = view(run)
    if !run.running then IO.pure(seen)
    else remote.fold(IO.pure(Nil))(_.helpers(schoolId)).map { helpers =>
      seen.copy(searchers =
        PlanView.Searcher(PlanGenerator.ThisServer, localSearches, run.ownPlaced) ::
          helpers.map(h => PlanView.Searcher(h.worker, h.searches, h.placed)))
    }

  private def view(run: PlanGenerationRuns.Run): PlanView.Generation =
    val base = PlanView.Generation(
      status = "running",
      startedAt = run.startedAt.toString,
      finishedAt = run.finishedAt.map(_.toString),
      tookMillis = None, planId = None, placed = None, unplaced = None,
      rulesKept = None, rulesTotal = None,
      broken = Nil, notChecked = Nil, message = None,
      placedSoFar = run.progress.map(_.placed),
      activities = run.progress.map(_.total),
      basedOn = run.request match
        case PlanGenerator.Request.Replan(base) => Some(base)
        case PlanGenerator.Request.Fresh           => None)

    def withReport(status: String, report: PlanCheck.Report, placed: Int,
                   unplaced: Int, millis: Long, planId: Option[UUID]) =
      base.copy(
        status = status, planId = planId,
        tookMillis = Some(millis), placed = Some(placed), unplaced = Some(unplaced),
        rulesKept = Some(report.kept), rulesTotal = Some(report.rules.size),
        broken = report.broken.map(r => PlanView.RuleResult(r.code, r.what, r.ok, r.detail)),
        notChecked = PlanCheck.notChecked.map((code, why) => s"$code — $why"))

    run.state match
      case PlanGenerationRuns.State.Running =>
        base

      case PlanGenerationRuns.State.Failed(message) =>
        base.copy(status = "failed", message = Some(message))

      case PlanGenerationRuns.State.Cancelled =>
        base.copy(status = "cancelled",
          message = Some("Układanie przerwane — plan pozostał bez zmian"))

      case PlanGenerationRuns.State.Finished(PlanGenerator.Result.NoSchool) =>
        base.copy(status = "failed", message = Some("Nie ma takiej szkoły"))

      // Stopped on purpose, which is not a failure and is not nothing either:
      // FET says how far it got and which lesson it could not get past, and
      // that is the answer somebody stopping a stuck run came for.
      case PlanGenerationRuns.State.Finished(
             PlanGenerator.Result.Stopped(diagnosis, millis)) =>
        val where = diagnosis.map { d =>
          val got = s"Przerwano po umieszczeniu ${d.placed} z ${d.total} zajęć."
          d.blocking.fold(got)(what => s"$got Dalej nie przeszło: $what.")
        }
        base.copy(
          status = "stopped",
          tookMillis = Some(millis),
          message = Some(where.getOrElse("Układanie przerwane — plan pozostał bez zmian.")),
          placedSoFar = diagnosis.map(_.placed).orElse(base.placedSoFar),
          activities = diagnosis.map(_.total).orElse(base.activities))

      case PlanGenerationRuns.State.Finished(
             PlanGenerator.Result.Rejected(report, placed, unplaced, millis)) =>
        withReport("rejected", report, placed, unplaced, millis, None)

      case PlanGenerationRuns.State.Finished(
             PlanGenerator.Result.Saved(plan, report, placed, millis)) =>
        withReport("saved", report, placed, 0, millis, Some(plan.id)).copy(foundOn = plan.madeOn)

  private def timetable(schoolId: UUID, plan: Plan): IO[Response[IO]] =
    loader.loadWithRooms(schoolId).flatMap {
      case None => NotFound(ApiError.body("Nie ma takiej szkoły"))
      case Some((s, allRooms)) =>
        for
          placements <- plans.placements(plan.id)
          read = PlanLayout.of(s, placements, allRooms)
          entries = read.lessons
          response <- Ok(PlanView.Timetable(
            planId = plan.id,
            name = plan.name,
            madeBy = plan.madeBy,
            createdAt = plan.createdAt.toString,
            rulesKept = plan.rulesKept,
            rulesTotal = plan.rulesTotal,
            randomSeed = plan.randomSeed,
            days = SchoolWeek.names(s.teachingDays),
            slotsPerDay = s.slotsPerDay,
            classes = s.classes.map(_.name).sorted,
            teachers = entries.flatMap(_.teachers).distinct.sorted,
            rooms = entries.flatMap(_.room).distinct.sorted,
            entries = entries,
            unresolved = read.unresolved
          ).asJson)
        yield response
    }

  /** Idle hours per teacher, counted a day at a time, zeroes dropped. */
  private def gapsOf(entries: List[PlanLayout.Lesson]): List[PlanView.TeacherGaps] =
    val busy = entries
      .flatMap(e => e.teachers.map(t => (t, e.day) -> (e.position until e.position + e.length)))
      .groupBy(_._1).view.mapValues(_.flatMap(_._2).toSet).toMap

    busy.toList
      .groupBy((key, _) => key._1)
      .toList
      .map { (teacher, days) =>
        val perDay = days.map((_, hours) => holes(hours))
        PlanView.TeacherGaps(
          teacher = teacher,
          gaps = perDay.map(_._1).sum,
          longestRun = perDay.map(_._2).maxOption.getOrElse(0),
          days = perDay.count(_._1 > 0))
      }
      .filter(_.gaps > 0)
      // Worst first: the point of the list is to be read from the top.
      .sortBy(x => (-x.longestRun, -x.gaps, x.teacher))

  /** Idle hours between the first and last lesson of a day, and the longest run. */
  private def holes(hours: Set[Int]): (Int, Int) =
    if hours.isEmpty then (0, 0)
    else
      val (lo, hi) = (hours.min, hours.max)
      (lo to hi).foldLeft((0, 0, 0)) { case ((total, run, worst), p) =>
        if hours.contains(p) then (total, 0, worst)
        else (total + 1, run + 1, math.max(worst, run + 1))
      } match
        case (total, _, worst) => (total, worst)
