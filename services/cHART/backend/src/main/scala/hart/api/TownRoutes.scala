package hart.api

import cats.effect.IO
import hart.repository.TownRepository
import hart.weather.{OpenMeteoUnavailable, Town}
import io.circe.syntax.*
import org.http4s.HttpRoutes
import org.http4s.circe.CirceEntityCodec.*
import org.http4s.dsl.io.*
import suite.server.ApiError

/**
 * The town for the weather, under `/api/settings/town`. It is looked up by
 * name first (`/search?name=…`), and one of the answers is then stored.
 */
class TownRoutes(towns: TownRepository, search: String => IO[List[Town]]):

  import TownRoutes.*

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root / "settings" / "town" =>
      towns.find.flatMap(town => Ok(town.asJson))

    case GET -> Root / "settings" / "town" / "search" :? Name(name) =>
      val wanted = name.trim
      // Open-Meteo finds nothing for a single letter.
      if wanted.length < 2 || wanted.length > 100 then
        UnprocessableContent(ApiError.body("Podaj nazwę miejscowości, co najmniej dwie litery"))
      else
        search(wanted).attempt.flatMap {
          case Right(found)               => Ok(found.asJson)
          case Left(OpenMeteoUnavailable) => BadGateway(ApiError.body("Open-Meteo nie odpowiada. Spróbuj ponownie za chwilę."))
          case Left(error)                => IO.raiseError(error)
        }

    case request @ PUT -> Root / "settings" / "town" =>
      request.as[Town].flatMap(town => towns.save(town) *> Ok(town.asJson))

    case DELETE -> Root / "settings" / "town" =>
      towns.clear *> NoContent()
  }

object TownRoutes:
  private object Name extends QueryParamDecoderMatcher[String]("name")
