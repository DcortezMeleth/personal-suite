package hart.api

import cats.effect.IO
import hart.weather.Weather
import io.circe.syntax.*
import org.http4s.HttpRoutes
import org.http4s.circe.CirceEntityEncoder.*
import org.http4s.dsl.io.*

/**
 * `GET /api/weather`: today's and tomorrow's hours for the town in Settings.
 * No town, or no forecast, is an answer like any other, so a 200 too.
 */
class WeatherRoutes(weather: IO[Weather]):

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {
    case GET -> Root / "weather" =>
      weather.flatMap(w => Ok(w.asJson))
  }
