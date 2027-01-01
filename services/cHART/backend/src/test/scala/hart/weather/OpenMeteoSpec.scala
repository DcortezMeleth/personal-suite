package hart.weather

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.circe.Json
import io.circe.syntax.*
import java.time.{Instant, ZoneId}
import org.http4s.{Response, Status}
import org.http4s.client.Client
import org.scalatest.funsuite.AnyFunSuite

/** Places are invented. */
class OpenMeteoSpec extends AnyFunSuite:

  private val place = Coordinates.rounded(BigDecimal("12.3456"), BigDecimal("-7.0499")).get
  private val start = Instant.parse("2026-01-02T00:00:00Z")

  test("the forecast is asked for with rounded coordinates and nothing else about the place") {
    val fake = FakeOpenMeteo.json(FakeOpenMeteo.forecast(start, 72, "Europe/Lisbon"))
    fake.client.forecast(place).unsafeRunSync()

    val params = fake.requests.map(_.uri.query.params)
    assert(params == List(Map(
      "latitude"        -> "12.3",
      "longitude"       -> "-7.0",
      "hourly"          -> "temperature_2m,apparent_temperature,wind_speed_10m,precipitation",
      "wind_speed_unit" -> "kmh",
      "timeformat"      -> "unixtime",
      "timezone"        -> "auto",
      "forecast_days"   -> "4")))
  }

  test("an hour holds its own values, and the precipitation that falls during it") {
    val fake = FakeOpenMeteo.json(FakeOpenMeteo.forecast(start, 3, "Europe/Lisbon"))
    val forecast = fake.client.forecast(place).unsafeRunSync()

    assert(forecast.zone == ZoneId.of("Europe/Lisbon"))
    assert(forecast.hours.head == ForecastHour(start, Some(0.0), Some(-3.0), Some(12.5), Some(1.0)))
    assert(forecast.hours.map(_.precipitation) == List(Some(1.0), Some(2.0), None))
  }

  test("a value left out is unknown, not a failure") {
    val body = FakeOpenMeteo.forecast(start, 2, "Europe/Lisbon").deepMerge(
      Json.obj("hourly" -> Json.obj("temperature_2m" -> List(None, Some(4.0)).asJson)))
    val forecast = FakeOpenMeteo.json(body).client.forecast(place).unsafeRunSync()
    assert(forecast.hours.map(_.temperature) == List(None, Some(4.0)))
  }

  test("towns found by name come back rounded") {
    val fake = FakeOpenMeteo.json(Json.obj("results" -> List(
      Json.obj("name" -> "Wymyślin".asJson, "admin1" -> "Pierwsze".asJson, "country" -> "Nibylandia".asJson,
        "latitude" -> 10.06.asJson, "longitude" -> 20.04.asJson),
      Json.obj("name" -> "Wymyślin".asJson, "latitude" -> 1.asJson, "longitude" -> 2.asJson)).asJson))
    val towns = fake.client.search("Wymyślin").unsafeRunSync()

    assert(fake.requests.map(_.uri.query.params("name")) == List("Wymyślin"))
    assert(towns == List(
      Town("Wymyślin", Some("Pierwsze"), Some("Nibylandia"), Coordinates.rounded(10.1, 20.0).get),
      Town("Wymyślin", None, None, Coordinates.rounded(1, 2).get)))
  }

  test("no town of that name is an empty list") {
    val fake = FakeOpenMeteo.json(Json.obj("generationtime_ms" -> 0.1.asJson))
    assert(fake.client.search("Nigdzie").unsafeRunSync() == Nil)
  }

  test("an error, an unexpected answer and silence are all the same: unavailable") {
    val failing = List(
      FakeOpenMeteo.status(Status.ServiceUnavailable).client,
      FakeOpenMeteo.status(Status.TooManyRequests).client,
      FakeOpenMeteo(_ => IO.pure(Response[IO]().withEntity("<html>"))).client,
      FakeOpenMeteo.json(Json.obj("error" -> true.asJson)).client,
      FakeOpenMeteo.json(FakeOpenMeteo.forecast(start, 2, "Nowhere/At_All")).client,
      FakeOpenMeteo(_ => IO.never).client,
      FakeOpenMeteo.over(Client(_ => IO.raiseError(java.net.ConnectException("refused")).toResource)))

    failing.foreach { openMeteo =>
      assert(openMeteo.forecast(place).attempt.unsafeRunSync() == Left(OpenMeteoUnavailable))
    }
  }

  test("coordinates outside the Earth are refused") {
    assert(Coordinates.rounded(90.01, 0).isEmpty)
    assert(Coordinates.rounded(0, -180.01).isEmpty)
    assert(Coordinates.rounded(-90, 180).isDefined)
  }
