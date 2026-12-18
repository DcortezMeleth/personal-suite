package bel

import bel.api.*
import bel.db.Database
import bel.solver.{FetRunner, PlanGenerationRuns, PlanGenerator, RemoteWork}
import bel.repository.{SnapshotLoader, OptionalAttendanceRepository, CrossClassUnitRepository, ImportRepository, IndividualPlanRepository, PlanRepository, LessonLineRepository, RoomRepository, SchoolClassRepository, SchoolRepository, SubjectRepository, TeacherRepository}
import cats.effect.*
import cats.effect.std.Supervisor
import cats.syntax.semigroupk.*
import com.comcast.ip4s.Host
import com.comcast.ip4s.Port
import com.typesafe.config.ConfigFactory
import org.http4s.ember.server.EmberServerBuilder
import org.http4s.server.Router
import org.typelevel.log4cats.slf4j.Slf4jLogger

object Main extends IOApp.Simple:

  override def run: IO[Unit] =
    val config     = ConfigFactory.load()
    val hostStr    = config.getString("belfer.server.host")
    val portInt    = config.getInt("belfer.server.port")
    val serverHost = Host.fromString(hostStr).getOrElse(Host.fromString("0.0.0.0").get)
    val serverPort = Port.fromInt(portInt).getOrElse(Port.fromInt(8081).get)

    // The supervisor owns generation runs: they outlive the request that
    // started them and must not outlive the server.
    Database.migrate(config) >>
      Database.transactor(config).use { xa =>
        val schoolRepo  = SchoolRepository(xa)
        val roomRepo    = RoomRepository(xa)
        val subjectRepo = SubjectRepository(xa)
        val teacherRepo = TeacherRepository(xa)
        val classRepo   = SchoolClassRepository(xa)
        val lineRepo    = LessonLineRepository(xa)
        val peRepo      = CrossClassUnitRepository(xa)
        val individualRepo = IndividualPlanRepository(xa)
        val attendanceRepo = OptionalAttendanceRepository(xa)
        val planRepo    = PlanRepository(xa)
        val importRepo  = ImportRepository(xa)

        // One picture of a school, assembled the same way for whoever asks:
        // the checks that run before anyone presses generate, and the plan
        // the screens read afterwards.
        val loader = SnapshotLoader(
          schoolRepo, classRepo, teacherRepo, subjectRepo, lineRepo, peRepo,
          roomRepo, individualRepo, attendanceRepo)

        // FET is a separate program, reached however this machine reaches it.
        val fet = FetRunner.Config.from(config)

        // Remote workers (ADR 0007), let in only when a token is configured.
        val workerToken =
          if config.hasPath("belfer.workers.token") then Some(config.getString("belfer.workers.token"))
          else None

        // A generation run outlives the request that started it, and must not
        // outlive the server: the supervisor owns it on both counts.
        // Plans saved before placements described their lessons (REPLAN.md
        // §3) are described now, while their ids still find something.
        val describeOlder =
          schoolRepo.findAll.flatMap(schools =>
            PlanGenerator.describeOlderPlans(schools.map(_.id), loader, planRepo))
            .flatMap(n => IO.whenA(n > 0)(Slf4jLogger.getLoggerFromName[IO]("bel.plans").info(s"described $n placements of older plans")))

        describeOlder *> Supervisor[IO].use { supervisor =>
          RemoteWork(workerToken, FetRunner.version(fet)).flatMap { remote =>
          val generator = PlanGenerator(loader, planRepo, fet, Some(remote))
          PlanGenerationRuns(generator, supervisor).flatMap { generation =>
            val apiRoutes =
              SchoolRoutes(schoolRepo).routes <+>
              RoomRoutes(roomRepo).routes     <+>
              SubjectRoutes(subjectRepo).routes <+>
              TeacherRoutes(teacherRepo, schoolRepo).routes <+>
              SchoolClassRoutes(classRepo, schoolRepo).routes <+>
              LessonLineRoutes(lineRepo, schoolRepo, subjectRepo, peRepo).routes <+>
              CrossClassUnitRoutes(peRepo, schoolRepo, roomRepo).routes <+>
              ImportRoutes(importRepo, schoolRepo).routes <+>
              ValidationRoutes(loader).routes <+>
              IndividualPlanRoutes(loader, individualRepo).routes <+>
              AttendanceRoutes(attendanceRepo).routes <+>
              PlanEditRoutes(planRepo, loader).routes <+>
              PlanRoutes(planRepo, loader, generation, Some(remote), fet.workers).routes <+>
              WorkerRoutes(remote).routes

            EmberServerBuilder
              .default[IO]
              .withHost(serverHost)
              .withPort(serverPort)
              .withErrorHandler(ApiError.handler(Slf4jLogger.getLoggerFromName[IO]("bel.api")))
              .withHttpApp(
                Router(
                  "/"    -> HealthRoutes.routes,
                  "/api" -> apiRoutes
                ).orNotFound
              )
              .build
              .useForever
          }
          }
        }
      }
