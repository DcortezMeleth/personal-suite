package hart.weather

import cats.effect.IO
import com.typesafe.config.Config
import io.circe.{Decoder, DecodingFailure}
import java.time.{Instant, ZoneId}
import org.http4s.Uri
import org.http4s.circe.CirceEntityDecoder.*
import org.http4s.client.{Client, UnexpectedStatus}
import org.typelevel.log4cats.Logger
import scala.concurrent.duration.*
import scala.util.Try

/** Open-Meteo did not answer, or not with what was asked for. */
object OpenMeteoUnavailable extends RuntimeException("Open-Meteo is unavailable")

/**
 * Open-Meteo's forecast and its search for places (https://open-meteo.com).
 *
 * It is told a town's name when the owner looks one up, and after that only
 * rounded coordinates. Every failure becomes [[OpenMeteoUnavailable]]: the
 * original may quote the address asked, so the log gets only its kind.
 */
class OpenMeteo(client: Client[IO], urls: OpenMeteo.Urls, log: Logger[IO], timeout: FiniteDuration = 5.seconds):

  import OpenMeteo.given
  import OpenMeteo.*

  /** Towns of that name, the likeliest first. */
  def search(name: String): IO[List[Town]] =
    ask[Places]("geocoding", urls.geocoding
      .withQueryParam("name", name)
      .withQueryParam("count", 10)
      .withQueryParam("language", "pl")
      .withQueryParam("format", "json")).map(_.towns)

  /**
   * Four days from the town's midnight. An answer kept past midnight still has
   * a tomorrow on the third, whose last hour finds its precipitation on the
   * fourth.
   */
  def forecast(place: Coordinates): IO[Forecast] =
    ask[Forecast]("forecast", urls.forecast
      .withQueryParam("latitude", place.latitude.bigDecimal.toPlainString)
      .withQueryParam("longitude", place.longitude.bigDecimal.toPlainString)
      .withQueryParam("hourly", Variables)
      .withQueryParam("wind_speed_unit", "kmh")
      // Instants rather than local times, which Open-Meteo writes with one
      // offset for all days, also across a change of clocks.
      .withQueryParam("timeformat", "unixtime")
      .withQueryParam("timezone", "auto")
      .withQueryParam("forecast_days", 4))

  private def ask[A: Decoder](what: String, uri: Uri): IO[A] =
    client.expect[A](uri).timeout(timeout).handleErrorWith { error =>
      val kind = error match
        case UnexpectedStatus(status, _, _) => s"status ${status.code}"
        case other                          => other.getClass.getSimpleName
      log.warn(s"Open-Meteo $what failed: $kind") *> IO.raiseError(OpenMeteoUnavailable)
    }

object OpenMeteo:

  final case class Urls(forecast: Uri, geocoding: Uri)

  object Urls:
    def from(config: Config): Urls =
      val settings = config.getConfig("chart.open-meteo")
      Urls(
        forecast  = Uri.unsafeFromString(settings.getString("forecast-url")),
        geocoding = Uri.unsafeFromString(settings.getString("geocoding-url")))

  private val Variables = "temperature_2m,apparent_temperature,wind_speed_10m,precipitation"

  private final case class Places(towns: List[Town])

  // `results` is missing altogether when nothing was found.
  private given Decoder[Places] =
    given Decoder[Town] = Decoder.instance { c =>
      for
        name    <- c.get[String]("name")
        region  <- c.get[Option[String]]("admin1")
        country <- c.get[Option[String]]("country")
        place   <- c.as[Coordinates]
      yield Town(name, region, country, place)
    }
    Decoder.instance(_.get[Option[List[Town]]]("results").map(towns => Places(towns.getOrElse(Nil))))

  private given Decoder[Forecast] = Decoder.instance { c =>
    val hourly = c.downField("hourly")
    for
      zoneName      <- c.get[String]("timezone")
      zone          <- Try(ZoneId.of(zoneName)).toEither.left.map(_ => DecodingFailure("unknown time zone", c.history))
      times         <- hourly.get[Vector[Long]]("time")
      temperature   <- hourly.get[Vector[Option[Double]]]("temperature_2m")
      feelsLike     <- hourly.get[Vector[Option[Double]]]("apparent_temperature")
      wind          <- hourly.get[Vector[Option[Double]]]("wind_speed_10m")
      precipitation <- hourly.get[Vector[Option[Double]]]("precipitation")
    yield Forecast(zone, times.toList.zipWithIndex.map { (time, i) =>
      ForecastHour(
        time          = Instant.ofEpochSecond(time),
        temperature   = temperature.lift(i).flatten,
        feelsLike     = feelsLike.lift(i).flatten,
        wind          = wind.lift(i).flatten,
        // Open-Meteo gives the sum of the hour before, so this hour's is in
        // the next one.
        precipitation = precipitation.lift(i + 1).flatten)
    })
  }
