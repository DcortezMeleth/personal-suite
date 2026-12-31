package hart.api

import cats.effect.IO
import io.circe.Encoder
import io.circe.generic.semiauto.deriveEncoder
import io.circe.syntax.*
import java.time.Instant
import org.http4s.HttpRoutes
import org.http4s.circe.CirceEntityEncoder.*
import org.http4s.dsl.io.*

final case class StatusView(app: String, databaseSince: Instant)

object StatusView:
  given Encoder[StatusView] = deriveEncoder

/**
 * `GET /api/status`: a placeholder until the app has data of its own. Unlike
 * `/health` it reads the database, so an answer means the whole path works.
 */
class StatusRoutes(databaseSince: IO[Instant]):

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root / "status" =>
      databaseSince.flatMap(since => Ok(StatusView(hart.CHART.name, since).asJson))
  }
