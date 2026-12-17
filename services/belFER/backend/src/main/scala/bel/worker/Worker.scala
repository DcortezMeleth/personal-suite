package bel.worker

import bel.solver.{FetRunner, FetSeed}
import cats.effect.*
import cats.syntax.all.*
import io.circe.{Decoder, Json}
import io.circe.generic.semiauto.*
import io.circe.syntax.*
import java.nio.file.{Files, Path}
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import org.http4s.*
import org.http4s.circe.CirceEntityCodec.*
import org.http4s.client.Client
import org.http4s.ember.client.EmberClientBuilder
import org.http4s.headers.Authorization
import scala.concurrent.duration.*

/**
 * A remote FET worker: the laptop helping the home lab (ADR 0007).
 *
 * Asks the server for work, runs FET on the seeds it is handed — several at
 * once, each in its own container — reports how far it has got every few
 * seconds, and posts whatever FET finishes with. The server checks every week
 * it is sent exactly as it checks its own, so nothing here has to be trusted;
 * a worker can only add entrants to a race the server is already running.
 *
 * All connections are the worker's own. Started by hand, it runs until Ctrl-C.
 */
object Worker extends IOApp:

  private val usage =
    """usage: worker [options]
      |
      |  --server=URL    belFER as the browser reaches it (default https://plan.lab.piernik.dev)
      |  --name=NAME     how the server shows this machine (default laptop)
      |  --searches=N    FET searches to run at once (default 6)
      |
      |The token is read from BELFER_WORKER_TOKEN or ~/.belfer/worker-token.
      |FET runs in the belfer-fet:local image, so docker (colima) must be up.""".stripMargin

  case class Options(server: Uri, name: String, searches: Int, token: String)

  case class Work(claimId: UUID, activities: Int, seeds: List[String], fet: String)
  case class Stop(stop: Boolean)
  case class Verdict(accepted: Boolean, stop: Boolean)
  given Decoder[Work] = deriveDecoder
  given Decoder[Stop] = deriveDecoder
  given Decoder[Verdict] = deriveDecoder

  /** "1 wyszukiwanie", "3 wyszukiwania", "6 wyszukiwań". */
  private def searches(n: Int): String =
    if n == 1 then "1 wyszukiwanie"
    else if Set(2, 3, 4)(n % 10) && !Set(12, 13, 14)(n % 100) then s"$n wyszukiwania"
    else s"$n wyszukiwań"

  private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")
  private def say(what: String): IO[Unit] = IO(LocalTime.now.format(clock)).flatMap(t => IO.println(s"$t  $what"))

  override def run(args: List[String]): IO[ExitCode] =
    options(args) match
      case Left(why) => IO.println(s"$why\n\n$usage").as(ExitCode(2))
      case Right(opts) =>
        val fet = FetRunner.Config.container
        FetRunner.version(fet).attempt.flatMap {
          case Left(error) =>
            IO.println(s"FET nie odpowiada: ${error.getMessage}\nCzy colima działa i jest obraz belfer-fet:local?")
              .as(ExitCode(1))
          case Right(version) =>
            EmberClientBuilder.default[IO]
              // The long poll is held for 25 s on the server's side.
              .withTimeout(60.seconds).withIdleConnectionTime(90.seconds)
              .build.use { http =>
                say(s"Pomocnik „${opts.name}” — FET $version, ${searches(opts.searches)} naraz, serwer ${opts.server}") *>
                  loop(Api(http, opts, version), fet)
              }
        }

  private def options(args: List[String]): Either[String, Options] =
    def value(flag: String) = args.collectFirst { case s if s.startsWith(s"--$flag=") => s.drop(flag.length + 3) }
    val unknown = args.filterNot(a => List("server", "name", "searches").exists(f => a.startsWith(s"--$f=")))
    val tokenFile = Path.of(System.getProperty("user.home"), ".belfer", "worker-token")
    val token = sys.env.get("BELFER_WORKER_TOKEN").filter(_.trim.nonEmpty)
      .orElse(Option.when(Files.isReadable(tokenFile))(Files.readString(tokenFile)))
      .map(_.trim).filter(_.nonEmpty)
    for
      _        <- Either.cond(unknown.isEmpty, (), s"Nieznane: ${unknown.mkString(" ")}")
      server   <- Uri.fromString(value("server").getOrElse("https://plan.lab.piernik.dev")).left.map(_.message)
      searches <- value("searches").getOrElse("6").toIntOption.filter(n => n >= 1 && n <= 16)
                    .toRight("--searches musi być liczbą od 1 do 16")
      token    <- token.toRight(s"Brak tokenu: ustaw BELFER_WORKER_TOKEN albo zapisz go w $tokenFile")
    yield Options(server, value("name").getOrElse("laptop").trim.take(40), searches, token)

  /** The four calls of ADR 0007, and nothing else. */
  private case class Api(http: Client[IO], opts: Options, version: String):
    private val base = opts.server / "api" / "workers"
    private val auth = Authorization(Credentials.Token(AuthScheme.Bearer, opts.token))

    /** Right(None) when nothing came up; Left when the server refuses us outright. */
    def work: IO[Either[String, Option[Work]]] =
      val uri = (base / "work").withQueryParam("worker", opts.name)
        .withQueryParam("searches", opts.searches).withQueryParam("fet", version)
      http.run(Request[IO](Method.GET, uri).putHeaders(auth)).use { r =>
        r.status match
          case Status.Ok        => r.as[Work].map(w => Right(Some(w)))
          case Status.NoContent => IO.pure(Right(None))
          case Status.Conflict | Status.Unauthorized | Status.NotFound =>
            r.as[Json].map(j => Left(j.hcursor.get[String]("error").getOrElse(r.status.toString)))
          case other => IO.raiseError(RuntimeException(s"serwer odpowiedział $other"))
      }

    def progress(claim: UUID, placed: Option[Int]): IO[Boolean] =
      http.expect[Stop](Request[IO](Method.POST, base / "claims" / claim.toString / "progress")
        .putHeaders(auth).withEntity(Json.obj("placed" -> placed.asJson))).map(_.stop)

    def result(claim: UUID, seed: FetSeed, millis: Long, timetable: String): IO[Verdict] =
      http.expect[Verdict](Request[IO](Method.POST, base / "claims" / claim.toString / "result")
        .putHeaders(auth).withEntity(Json.obj(
          "seed" -> seed.text.asJson, "millis" -> millis.asJson, "timetable" -> timetable.asJson)))

  /**
   * Ask, work, ask again. A server that cannot be reached is waited out
   * rather than given up on — the laptop moves between networks — but one
   * that refuses us (wrong token, another FET) ends the worker: asking again
   * would only be refused again.
   */
  private def loop(api: Api, fet: FetRunner.Config): IO[ExitCode] =
    def next(unreachable: Boolean): IO[ExitCode] =
      api.work.attempt.flatMap {
        case Left(error) =>
          IO.whenA(!unreachable)(say(s"Serwer nie odpowiada (${error.getMessage}) — próbuję co 15 s")) *>
            IO.sleep(15.seconds) *> next(unreachable = true)
        case Right(Left(refused)) =>
          say(s"Serwer odmówił: $refused").as(ExitCode(1))
        case Right(Right(None)) =>
          IO.whenA(unreachable)(say("Serwer znów odpowiada; czekam na układanie")) *> next(unreachable = false)
        case Right(Right(Some(job))) =>
          help(api, fet, job).handleErrorWith(e => say(s"Przerwane: ${e.getMessage}")) *> next(unreachable = false)
      }
    say("Czekam, aż ktoś zacznie układać plan…") *> next(unreachable = false)

  /**
   * One claim: race its seeds here, keep the server told, stop when it says so.
   *
   * The laptop is kept awake for exactly as long as this lasts — a sleeping
   * laptop is the failure that cost R13 seventy minutes — and the workspaces,
   * which carry staff names, are deleted by FetRunner as each search ends.
   */
  private def help(api: Api, fet: FetRunner.Config, job: Work): IO[Unit] =
    val seeds = job.seeds.flatMap(FetSeed.parse)
    for
      stop    <- Ref[IO].of(false)
      best    <- Ref[IO].of(Option.empty[Int])
      _       <- say(s"Dołączam do układania: ${searches(seeds.size)}, ${job.activities} zajęć")
      started <- IO.monotonic
      control  = FetRunner.Control(
                   onProgress = p => best.update(b => Some(b.fold(p.placed)(_.max(p.placed)))),
                   stopAsked = stop.get)
      heartbeat = (IO.sleep(5.seconds) *> best.get.flatMap(b => api.progress(job.claimId, b)).attempt.flatMap {
                    case Right(true) => stop.set(true)
                    case _           => IO.unit
                  }).foreverM
      one = (seed: FetSeed) =>
              FetRunner.search(job.fet, job.activities, fet, seed, control).attempt.flatMap {
                case Right(s) if !s.stopped && s.timetable.isDefined =>
                  say(s"Wyszukiwanie skończyło się po ${s.millis / 1000} s — wysyłam") *>
                    api.result(job.claimId, seed, s.millis, s.timetable.get).flatMap { v =>
                      say(if v.accepted then "Serwer przyjął ten plan — wygrał laptop"
                          else "Serwer nie przyjął tego planu (łamie reguły albo był już inny)") *>
                        IO.whenA(v.stop)(stop.set(true))
                    }
                case Right(_)    => IO.unit
                case Left(error) => say(s"Wyszukiwanie padło: ${error.getMessage.linesIterator.nextOption().getOrElse("")}")
              }
      _ <- awake.use(_ => seeds.parTraverse_(one).race(heartbeat))
      ended <- IO.monotonic
      _ <- best.get.flatMap(b => say(s"Koniec po ${(ended - started).toSeconds} s" +
             b.fold("")(n => s", najdalej $n z ${job.activities} zajęć")))
    yield ()

  /** `caffeinate -i`: no idle sleep while held. Absent off macOS, and then simply not held. */
  private val awake: Resource[IO, Unit] =
    Resource.make(IO.blocking(ProcessBuilder("caffeinate", "-i").start()).attempt)(p =>
      IO.blocking(p.foreach(_.destroy()))).map(_ => ())
