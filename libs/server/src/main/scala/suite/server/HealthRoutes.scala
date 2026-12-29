package suite.server

import cats.effect.IO
import io.circe.Json
import org.http4s.HttpRoutes
import org.http4s.circe.CirceEntityEncoder.*
import org.http4s.dsl.io.*

/** `GET /health`, outside `/api`, for compose's and the deploy's checks. */
object HealthRoutes:
  def apply(app: AppName): HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root / "health" =>
      Ok(Json.obj("status" -> Json.fromString("ok"), "service" -> Json.fromString(app.name)))
  }
