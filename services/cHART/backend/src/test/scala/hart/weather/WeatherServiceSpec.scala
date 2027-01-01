package hart.weather

import cats.effect.{IO, Ref}
import cats.effect.unsafe.implicits.global
import io.circe.syntax.*
import java.time.{Instant, LocalDate, ZoneId}
import org.http4s.Response
import org.http4s.circe.CirceEntityEncoder.*
import org.scalatest.funsuite.AnyFunSuite

/** Towns are invented. The clock, the town and Open-Meteo's health are set by each test. */
class WeatherServiceSpec extends AnyFunSuite:

  private val zone  = ZoneId.of("Europe/Warsaw")
  private val here  = Town("Wymyślin", None, None, Coordinates.rounded(10, 20).get)
  private val there = Town("Zmyślin", None, None, Coordinates.rounded(30, 40).get)

  private class Setup(start: String):
    val now   = Ref.unsafe[IO, Instant](Instant.parse(start))
    val town  = Ref.unsafe[IO, Option[Town]](Some(here))
    val up    = Ref.unsafe[IO, Boolean](true)
    val asked = Ref.unsafe[IO, List[Coordinates]](Nil)

    /** Four whole days from the town's midnight, as Open-Meteo is asked for. */
    private def fetch(place: Coordinates): IO[Forecast] =
      asked.update(place :: _) *> up.get.flatMap {
        case false => IO.raiseError(OpenMeteoUnavailable)
        case true  => now.get.map { time =>
          val midnight = time.atZone(zone).toLocalDate.atStartOfDay(zone).toInstant
          Forecast(zone, List.tabulate(96)(i =>
            ForecastHour(midnight.plusSeconds(i * 3600L), Some(i.toDouble), None, None, None)))
        }
      }

    val service: WeatherService = WeatherService.create(town.get, fetch, now.get).unsafeRunSync()

    def at(time: String): Weather = (now.set(Instant.parse(time)) *> service.current).unsafeRunSync()
    def calls: Int = asked.get.unsafeRunSync().size

  private def days(weather: Weather): List[LocalDate] = weather match
    case Weather.Known(_, _, _, forecast) => forecast.hours.map(_.time.atZone(zone).toLocalDate).distinct
    case other                            => fail(s"no forecast: $other")

  private def isStale(weather: Weather): Boolean = weather match
    case Weather.Known(_, _, stale, _) => stale
    case other                         => fail(s"no forecast: $other")

  test("without a town nobody is asked") {
    val s = Setup("2026-01-02T12:00:00Z")
    s.town.set(None).unsafeRunSync()
    assert(s.service.current.unsafeRunSync() == Weather.NoTown)
    assert(s.calls == 0)
  }

  test("a forecast is kept for an hour") {
    val s = Setup("2026-01-02T12:00:00Z")
    s.at("2026-01-02T12:00:00Z")
    s.at("2026-01-02T12:59:59Z")
    assert(s.calls == 1)
    assert(!isStale(s.at("2026-01-02T13:00:00Z")))
    assert(s.calls == 2)
  }

  test("another town is asked about at once") {
    val s = Setup("2026-01-02T12:00:00Z")
    s.at("2026-01-02T12:00:00Z")
    s.town.set(Some(there)).unsafeRunSync()
    s.at("2026-01-02T12:01:00Z") match
      case Weather.Known(town, _, _, _) => assert(town == there.name)
      case other                        => fail(s"no forecast: $other")
    assert(s.asked.get.unsafeRunSync() == List(there.coordinates, here.coordinates))
  }

  test("when Open-Meteo is silent, the last forecast stands in for six hours and says so") {
    val s = Setup("2026-01-02T12:00:00Z")
    s.at("2026-01-02T12:00:00Z")
    s.up.set(false).unsafeRunSync()
    s.at("2026-01-02T17:59:00Z") match
      case Weather.Known(_, fetchedAt, stale, _) =>
        assert(stale && fetchedAt == Instant.parse("2026-01-02T12:00:00Z"))
      case other => fail(s"no forecast: $other")
    assert(s.at("2026-01-02T18:00:00Z") == Weather.Unavailable(here.name))

    s.up.set(true).unsafeRunSync()
    assert(!isStale(s.at("2026-01-02T18:01:00Z")))
  }

  test("another town's forecast never stands in") {
    val s = Setup("2026-01-02T12:00:00Z")
    s.at("2026-01-02T12:00:00Z")
    (s.up.set(false) *> s.town.set(Some(there))).unsafeRunSync()
    assert(s.at("2026-01-02T12:01:00Z") == Weather.Unavailable(there.name))
  }

  test("a forecast kept past the town's midnight has the new today and tomorrow") {
    val s = Setup("2026-01-02T22:30:00Z")
    assert(days(s.at("2026-01-02T22:30:00Z")) == List("2026-01-02", "2026-01-03").map(LocalDate.parse))
    assert(days(s.at("2026-01-02T23:15:00Z")) == List("2026-01-03", "2026-01-04").map(LocalDate.parse))
    assert(s.calls == 1)
  }

  test("a forecast kept past midnight knows the precipitation of every hour, tomorrow's last one too") {
    val midnight = Instant.parse("2026-01-01T23:00:00Z")
    val openMeteo = FakeOpenMeteo(request => IO.pure(Response[IO]().withEntity(
      FakeOpenMeteo.forecast(midnight, request.uri.query.params("forecast_days").toInt * 24, zone.getId))))
    val now = Ref.unsafe[IO, Instant](Instant.parse("2026-01-02T22:30:00Z"))
    val service = WeatherService.create(IO.pure(Some(here)), openMeteo.client.forecast, now.get).unsafeRunSync()

    service.current.unsafeRunSync()
    (now.set(Instant.parse("2026-01-02T23:15:00Z")) *> service.current).unsafeRunSync() match
      case Weather.Known(_, _, _, forecast) =>
        assert(forecast.hours.map(_.precipitation) == List.tabulate(48)(i => Some(25.0 + i)))
      case other => fail(s"no forecast: $other")
    assert(openMeteo.requests.size == 1)
  }

  test("times go out as the town's clocks show them, also on the day they change") {
    val s = Setup("2026-03-29T10:00:00Z")
    val times = s.at("2026-03-29T10:00:00Z").asJson.hcursor
      .downField("hours").values.get.map(_.hcursor.get[String]("time").toOption.get).toList
    assert(times.slice(1, 3) == List("2026-03-29T01:00:00+01:00", "2026-03-29T03:00:00+02:00"))
    assert(times.size == 47)
  }
