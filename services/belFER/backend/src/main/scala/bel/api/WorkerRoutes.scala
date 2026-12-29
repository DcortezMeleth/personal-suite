package bel.api

import bel.solver.RemoteWork
import cats.effect.IO
import io.circe.{Decoder, Encoder}
import io.circe.generic.semiauto.*
import io.circe.syntax.*
import org.http4s.*
import org.http4s.circe.CirceEntityCodec.*
import org.http4s.dsl.io.*
import org.http4s.headers.Authorization
import java.util.UUID
import suite.server.ApiError

/**
 * What a remote worker talks to (ADR 0007). Every call is the worker's; the
 * server never reaches out. All of it answers 404 unless a token is set, so a
 * server nobody helps exposes nothing, and 401 to anything without it.
 */
object WorkerRoutes:
  case class Progress(placed: Option[Int])
  case class Stop(stop: Boolean)
  case class Result(seed: String, millis: Long, timetable: String)

  given Decoder[Progress] = deriveDecoder
  given Encoder[Stop] = deriveEncoder
  given Decoder[Result] = deriveDecoder
  given Encoder[RemoteWork.Work] = deriveEncoder
  given Encoder[RemoteWork.Verdict] = deriveEncoder

  private object Worker extends QueryParamDecoderMatcher[String]("worker")
  private object Searches extends QueryParamDecoderMatcher[Int]("searches")
  private object Fet extends QueryParamDecoderMatcher[String]("fet")

class WorkerRoutes(remote: RemoteWork):
  import WorkerRoutes.*
  import WorkerRoutes.given

  private def admitted(req: Request[IO])(go: => IO[Response[IO]]): IO[Response[IO]] =
    if !remote.enabled then NotFound(ApiError.body("Pomocnicy są wyłączeni na tym serwerze"))
    else req.headers.get[Authorization] match
      case Some(Authorization(Credentials.Token(AuthScheme.Bearer, token))) if remote.admits(token) => go
      case _ => IO.pure(Response[IO](Status.Unauthorized).withEntity(ApiError.body("Zły albo brakujący token pomocnika")))

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {

    // Long-polled: waits up to RemoteWork.LongPoll for a run to open, so an
    // idle worker costs a request every half a minute.
    case req @ GET -> Root / "workers" / "work" :? Worker(worker) +& Searches(searches) +& Fet(fet) =>
      admitted(req) {
        remote.claim(worker.trim.take(40), searches, fet).flatMap {
          case Left(why)        => Conflict(ApiError.body(why))
          case Right(None)      => NoContent()
          case Right(Some(job)) => Ok(job.asJson)
        }
      }

    case req @ POST -> Root / "workers" / "claims" / UUIDVar(claimId) / "progress" =>
      admitted(req) {
        req.as[Progress].flatMap(p => remote.progress(claimId, p.placed)).flatMap(stop => Ok(Stop(stop).asJson))
      }

    case req @ POST -> Root / "workers" / "claims" / UUIDVar(claimId) / "result" =>
      admitted(req) {
        req.as[Result].flatMap(r => remote.result(claimId, r.seed, r.millis, r.timetable))
          .flatMap(verdict => Ok(verdict.asJson))
          .recoverWith { case refused: IllegalArgumentException =>
            UnprocessableContent(ApiError.body(refused.getMessage)) }
      }
  }
