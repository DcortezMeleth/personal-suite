package hart.weather

import cats.effect.{IO, Ref}
import io.circe.{Encoder, Json}
import io.circe.syntax.*
import java.time.{Duration, Instant}
import java.time.format.DateTimeFormatter

/** What is known about the weather. Not knowing is an answer too. */
enum Weather:
  case NoTown
  case Unavailable(town: String)

  /** `stale`: Open-Meteo does not answer now, and this is its last forecast. */
  case Known(town: String, fetchedAt: Instant, stale: Boolean, forecast: Forecast)

object Weather:

  // Times go out in the town's own, with its offset, so the browser can show
  // them as they stand.
  given Encoder[Weather] = Encoder.instance {
    case NoTown            => Json.obj("state" -> "no_town".asJson)
    case Unavailable(town) => Json.obj("state" -> "unavailable".asJson, "town" -> town.asJson)
    case Known(town, fetchedAt, stale, forecast) =>
      def local(time: Instant): Json =
        DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(time.atZone(forecast.zone)).asJson
      Json.obj(
        "state"     -> "known".asJson,
        "town"      -> town.asJson,
        "fetchedAt" -> local(fetchedAt),
        "stale"     -> stale.asJson,
        "hours"     -> forecast.hours.map { hour =>
          Json.obj(
            "time"          -> local(hour.time),
            "temperature"   -> hour.temperature.asJson,
            "feelsLike"     -> hour.feelsLike.asJson,
            "wind"          -> hour.wind.asJson,
            "precipitation" -> hour.precipitation.asJson)
        }.asJson)
  }

/**
 * The weather in the town from Settings, for today and tomorrow.
 *
 * A forecast is kept for an hour. An older one, up to six hours, stands in
 * when Open-Meteo does not answer (ASSISTANT.md §2.2).
 */
class WeatherService private (
  town: IO[Option[Town]],
  fetch: Coordinates => IO[Forecast],
  now: IO[Instant],
  last: Ref[IO, Option[WeatherService.Fetched]],
):

  import WeatherService.*

  def current: IO[Weather] =
    town.flatMap {
      case None       => IO.pure(Weather.NoTown)
      case Some(town) => forTown(town)
    }

  private def forTown(town: Town): IO[Weather] =
    for
      time <- now
      kept <- last.get.map(_.filter(_.place == town.coordinates))
      weather <- kept match
        case Some(fetched) if fetched.within(FreshFor, time) => IO.pure(known(town, fetched, stale = false, time))
        case older =>
          fetch(town.coordinates)
            .map(Fetched(town.coordinates, time, _))
            .flatTap(fetched => last.set(Some(fetched)))
            .map(known(town, _, stale = false, time))
            .recover { case OpenMeteoUnavailable =>
              older.filter(_.within(UsableFor, time))
                .fold(Weather.Unavailable(town.name))(known(town, _, stale = true, time))
            }
    yield weather

  private def known(town: Town, fetched: Fetched, stale: Boolean, time: Instant): Weather =
    val forecast = fetched.forecast
    Weather.Known(town.name, fetched.at, stale, forecast.copy(hours = forecast.todayAndTomorrow(time)))

object WeatherService:

  private val FreshFor  = Duration.ofHours(1)
  private val UsableFor = Duration.ofHours(6)

  private final case class Fetched(place: Coordinates, at: Instant, forecast: Forecast):
    def within(age: Duration, now: Instant): Boolean = now.isBefore(at.plus(age))

  def create(
    town: IO[Option[Town]],
    fetch: Coordinates => IO[Forecast],
    now: IO[Instant] = IO.realTimeInstant,
  ): IO[WeatherService] =
    Ref.of[IO, Option[Fetched]](None).map(WeatherService(town, fetch, now, _))
