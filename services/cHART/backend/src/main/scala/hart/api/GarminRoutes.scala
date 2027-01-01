package hart.api

import cats.effect.IO
import hart.garmin.GarminStatus
import io.circe.syntax.*
import org.http4s.HttpRoutes
import org.http4s.circe.CirceEntityEncoder.*
import org.http4s.dsl.io.*

/**
 * `GET /api/garmin/status`: whether the connection to Garmin works. A broken
 * one is an answer like any other, so it is a 200 too.
 */
class GarminRoutes(status: IO[GarminStatus]):

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root / "garmin" / "status" =>
      status.flatMap(s => Ok(s.asJson))
  }
