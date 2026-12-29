package bel.api

import bel.domain.*
import bel.repository.{IndividualPlanRepository, SnapshotLoader}
import cats.effect.IO
import io.circe.{Encoder, Json}
import io.circe.generic.semiauto.*
import io.circe.syntax.*
import org.http4s.*
import org.http4s.circe.CirceEntityCodec.*
import org.http4s.dsl.io.*
import java.util.UUID
import suite.server.ApiError

/**
 * Nauczanie indywidualne, in the shape a screen needs it.
 *
 * These hours have been imported, planned around and checked since the
 * beginning, and until now there was nowhere to look at them: they reached a
 * screen only as italic entries on a teacher's week, and only once a plan had
 * been generated. A school importing a hundred and twenty-one of them has no
 * way to hold that against the arkusz, which is the one thing it needs to do
 * with them.
 *
 * A plan is identified by its class and an ordinal within that class, never
 * by a name, because `IndividualTuition` keeps a named minor and their health
 * provision out of this database on purpose. The hours are the school's
 * business and the student is not.
 *
 * Until 2026-12-16 the lessons were read-only here, on the view that the
 * arkusz was the place to correct them. In practice the arkusz is sometimes
 * wrong and re-importing it replaces everything else as well, so pupils and
 * their lessons are now added, changed and removed here too
 * (INDIVIDUAL_TUITION.md §6.5). Adding a pupil records no more than an import
 * does: a class and the next number in it. A re-import still replaces all of
 * it, as it replaces a class's allocation.
 *
 * Two more things are set here because the arkusz does not carry them and the
 * week cannot be laid out without them (RULES S9): what kind of individual
 * pupil this is, and for a mixed one, which half of the class they are in.
 * They describe the provision, not the pupil.
 */
object TuitionView:

  case class Lesson(
    id: UUID,
    subjectId: UUID,
    teacherId: Option[UUID],
    subject: String,
    /** Absent when the arkusz named no one, which is worth seeing. */
    teacher: Option[String],
    blocks: List[Int],
    hours: Int
  )

  case class Plan(
    id: UUID,
    classId: UUID,
    className: String,
    /** First, second, third such plan in that class — the student is not named. */
    ordinal: Int,
    hours: Int,
    lessons: List[Lesson],
    /** REMOTE, ON_SITE or MIXED; absent until the planner sets it. */
    kind: Option[TuitionKind],
    /** A mixed pupil's half of the class. */
    half: Option[Int],
    /** Whether the class has lessons in halves at all, so a half matters. */
    classSplit: Boolean
  )

  case class Summary(plans: Int, hours: Int, teachers: Int, byClass: List[Plan])

  /** Everything the school's tuition amounts to, named and ordered. */
  def of(s: SchoolSnapshot): Summary =
    val subjects = s.subjects.map(x => x.id -> x.name).toMap
    val classes = s.classes.map(c => c.id -> c.name).toMap
    val teachers = s.teachers.map(t => t.id -> s"${t.lastName} ${t.firstName} (${t.code})").toMap
    val split = s.lessonLines.filter(_.audience != LessonAudience.WHOLE_CLASS).map(_.classId).toSet

    val plans = s.individualPlans
      .map { plan =>
        Plan(
          id = plan.id,
          classId = plan.classId,
          className = classes.getOrElse(plan.classId, "?"),
          ordinal = plan.ordinal,
          hours = plan.hours,
          lessons = plan.lessons
            .map(l => Lesson(
              id = l.id,
              subjectId = l.subjectId,
              teacherId = l.teacherId,
              subject = subjects.getOrElse(l.subjectId, "?"),
              teacher = l.teacherId.flatMap(teachers.get),
              blocks = l.blocks,
              hours = l.hours))
            // By subject, then teacher, so a row does not jump about when its
            // hours are edited.
            .sortBy(l => (l.subject, l.teacher.getOrElse(""))),
          kind = plan.kind,
          half = plan.half,
          classSplit = split.contains(plan.classId))
      }
      // By class as the arkusz lists them, so the two can be read side by side.
      .sortBy(p => (p.className, p.ordinal))

    Summary(
      plans = plans.size,
      hours = plans.map(_.hours).sum,
      // How many people this falls to, which is the part that competes with
      // everything else they teach.
      teachers = s.individualPlans.flatMap(_.lessons).flatMap(_.teacherId).distinct.size,
      byClass = plans)

  given Encoder[Lesson]  = deriveEncoder
  given Encoder[Plan]    = deriveEncoder
  given Encoder[Summary] = deriveEncoder

class IndividualPlanRoutes(loader: SnapshotLoader, plans: IndividualPlanRepository):

  private val noSchool = NotFound(ApiError.body("Nie ma takiej szkoły"))
  private val noPlan   = NotFound(ApiError.body("Nie ma takiego ucznia z nauczaniem indywidualnym"))
  private val noLesson = NotFound(ApiError.body("Nie ma takich zajęć"))

  /** The school, and the plan within it that holds `find`; `missing` when there is none. */
  private def withPlan(schoolId: UUID, missing: IO[Response[IO]])(find: IndividualPlan => Boolean)(
    use: (SchoolSnapshot, IndividualPlan) => IO[Response[IO]]
  ): IO[Response[IO]] =
    loader.load(schoolId).flatMap {
      case None    => noSchool
      case Some(s) => s.individualPlans.find(find).fold(missing)(use(s, _))
    }

  private def checked(input: IndividualLessonInput, s: SchoolSnapshot, plan: IndividualPlan,
                      editing: Option[IndividualLesson])(save: => IO[Response[IO]]): IO[Response[IO]] =
    IndividualLessonInput.validate(input, s, plan, editing) match
      case Left(message) => UnprocessableContent(ApiError.body(message))
      case Right(_)      => save

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root / "schools" / UUIDVar(schoolId) / "individual-plans" =>
      loader.load(schoolId).flatMap {
        case None    => NotFound(ApiError.body("Nie ma takiej szkoły"))
        case Some(s) => Ok(TuitionView.of(s).asJson)
      }

    // The kind of pupil and, for a mixed one, their half: what the arkusz
    // does not say (RULES S9).
    case req @ PUT -> Root / "schools" / UUIDVar(schoolId) / "individual-plans" / UUIDVar(id) =>
      req.as[TuitionSettings].flatMap { settings =>
        TuitionSettings.validate(settings) match
          case Left(message) => UnprocessableContent(ApiError.body(message))
          case Right(_) =>
            plans.setKind(schoolId, id, settings).flatMap {
              case true  => NoContent()
              case false => noPlan
            }
      }

    // A pupil of a class, numbered after its last one, with no lessons yet.
    case req @ POST -> Root / "schools" / UUIDVar(schoolId) / "individual-plans" =>
      req.as[NewIndividualPlan].flatMap { input =>
        // Two adds to one class at once would both pick the same number; the
        // unique (class, ordinal) refuses the second rather than merging them.
        ApiError.onDuplicate("Ktoś właśnie dodał ucznia w tym oddziale — spróbuj jeszcze raz")(
          plans.createPlan(schoolId, input.classId)) {
          case Some(id) => Created(Json.obj("id" -> id.asJson))
          case None     => UnprocessableContent(ApiError.body("Nie ma takiego oddziału w tej szkole"))
        }
      }

    case DELETE -> Root / "schools" / UUIDVar(schoolId) / "individual-plans" / UUIDVar(id) =>
      plans.deletePlan(schoolId, id).flatMap(ok => if ok then NoContent() else noPlan)

    case req @ POST -> Root / "schools" / UUIDVar(schoolId) / "individual-plans" / UUIDVar(planId) / "lessons" =>
      req.as[IndividualLessonInput].flatMap { input =>
        withPlan(schoolId, noPlan)(_.id == planId) { (s, plan) =>
          checked(input, s, plan, None) {
            plans.addLesson(plan.id, input).flatMap(id => Created(Json.obj("id" -> id.asJson)))
          }
        }
      }

    case req @ PUT -> Root / "schools" / UUIDVar(schoolId) / "individual-lessons" / UUIDVar(id) =>
      req.as[IndividualLessonInput].flatMap { input =>
        withPlan(schoolId, noLesson)(_.lessons.exists(_.id == id)) { (s, plan) =>
          checked(input, s, plan, plan.lessons.find(_.id == id)) {
            plans.updateLesson(schoolId, id, input).flatMap(ok => if ok then NoContent() else noLesson)
          }
        }
      }

    case DELETE -> Root / "schools" / UUIDVar(schoolId) / "individual-lessons" / UUIDVar(id) =>
      plans.deleteLesson(schoolId, id).flatMap(ok => if ok then NoContent() else noLesson)
  }
