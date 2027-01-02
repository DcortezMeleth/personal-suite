package hart.api

import cats.effect.{IO, Ref}
import cats.effect.unsafe.implicits.global
import cats.syntax.semigroupk.*
import hart.repository.TownRepository
import hart.weather.{FakeOpenMeteo, Town, WeatherService}
import io.circe.Json
import io.circe.parser.parse
import java.time.Instant
import org.http4s.{HttpApp, Method, Request, Response, Status, Uri}
import org.http4s.circe.CirceEntityCodec.*
import org.http4s.implicits.*
import org.scalatest.funsuite.AnyFunSuite
import org.typelevel.log4cats.slf4j.Slf4jLogger
import suite.server.{ApiError, ErrorMessages}

/** Settings and the weather together, as Main wires them, over a fake Open-Meteo. */
class WeatherRoutesSpec extends AnyFunSuite:

  private val now = Instant.parse("2026-01-02T12:00:00Z")

  private val forecast =
    FakeOpenMeteo.json(FakeOpenMeteo.forecast(Instant.parse("2026-01-02T00:00:00Z"), 72, "UTC"))

  private val towns = FakeOpenMeteo.json(json(
    """{"results": [{"name": "Wymyślin", "country": "Nibylandia", "latitude": 10.06, "longitude": 20.04}]}"""))

  private def json(text: String): Json = parse(text).fold(throw _, identity)

  private class InMemory extends TownRepository:
    private val stored = Ref.unsafe[IO, Option[Town]](None)
    def find: IO[Option[Town]]     = stored.get
    def save(town: Town): IO[Unit] = stored.set(Some(town))
    def clear: IO[Unit]            = stored.set(None)

  private def app(openMeteo: FakeOpenMeteo): HttpApp[IO] =
    val repository = InMemory()
    val weather = WeatherService.create(repository.find, openMeteo.client.forecast, IO.pure(now)).unsafeRunSync()
    val routes = TownRoutes(repository, openMeteo.client.search).routes <+> WeatherRoutes(weather.current).routes
    val onError = ApiError.handler(Slf4jLogger.getLoggerFromName[IO]("test.api"), ErrorMessages.Polish)
    HttpApp[IO](request => routes.orNotFound.run(request).recoverWith(onError))

  private def send(app: HttpApp[IO], method: Method, uri: Uri, body: Option[Json] = None): (Status, Json) =
    val request = Request[IO](method, uri)
    val response: Response[IO] = app.run(body.fold(request)(request.withEntity(_))).unsafeRunSync()
    val text = response.bodyText.compile.string.unsafeRunSync()
    (response.status, if text.isEmpty then Json.Null else json(text))

  private val exact = json(
    """{"name": "Wymyślin", "region": null, "country": "Nibylandia",
        "coordinates": {"latitude": 10.0612, "longitude": 20.0387}}""")

  private val rounded = json(
    """{"name": "Wymyślin", "region": null, "country": "Nibylandia",
        "coordinates": {"latitude": 10.1, "longitude": 20.0}}""")

  test("without a town the weather says so") {
    assert(send(app(forecast), Method.GET, uri"/weather") == (Status.Ok, json("""{"state": "no_town"}""")))
  }

  test("a town is found by name, stored rounded, and can be removed") {
    val server = app(towns)
    assert(send(server, Method.GET, uri"/settings/town") == (Status.Ok, Json.Null))
    assert(send(server, Method.GET, uri"/settings/town/search?name=Wymy%C5%9Blin") == (Status.Ok, Json.arr(rounded)))
    assert(send(server, Method.PUT, uri"/settings/town", Some(exact)) == (Status.Ok, rounded))
    assert(send(server, Method.GET, uri"/settings/town") == (Status.Ok, rounded))
    assert(send(server, Method.DELETE, uri"/settings/town")._1 == Status.NoContent)
    assert(send(server, Method.GET, uri"/settings/town") == (Status.Ok, Json.Null))
  }

  test("with a town the weather has today's and tomorrow's hours") {
    val server = app(forecast)
    send(server, Method.PUT, uri"/settings/town", Some(exact))
    val (status, body) = send(server, Method.GET, uri"/weather")
    val hours = body.hcursor.downField("hours").values.get.toList

    assert(status == Status.Ok)
    assert(body.hcursor.get[String]("state") == Right("known"))
    assert(body.hcursor.get[String]("fetchedAt") == Right("2026-01-02T12:00:00Z"))
    assert(hours.size == 48)
    assert(hours.head == json(
      """{"time": "2026-01-02T00:00:00Z", "temperature": 0.0, "feelsLike": -3.0, "wind": 12.5, "precipitation": 1.0}"""))
    assert(forecast.requests.last.uri.query.params("latitude") == "10.1")
  }

  test("when Open-Meteo is down the weather says so, and a search fails with a message") {
    val server = app(FakeOpenMeteo.status(Status.InternalServerError))
    send(server, Method.PUT, uri"/settings/town", Some(exact))
    assert(send(server, Method.GET, uri"/weather") ==
      (Status.Ok, json("""{"state": "unavailable", "town": "Wymyślin"}""")))
    assert(send(server, Method.GET, uri"/settings/town/search?name=Wymy%C5%9Blin") ==
      (Status.BadGateway, json("""{"error": "Open-Meteo nie odpowiada. Spróbuj ponownie za chwilę."}""")))
  }

  test("a name too short, a town without one and a place off the Earth are refused") {
    val server = app(towns)
    assert(send(server, Method.GET, uri"/settings/town/search?name=%20W%20")._1 == Status.UnprocessableContent)
    val nameless = json("""{"name": " ", "coordinates": {"latitude": 1, "longitude": 2}}""")
    val nowhere  = json("""{"name": "Wymyślin", "coordinates": {"latitude": 91, "longitude": 2}}""")
    assert(send(server, Method.PUT, uri"/settings/town", Some(nameless))._1 == Status.UnprocessableContent)
    assert(send(server, Method.PUT, uri"/settings/town", Some(nowhere)) ==
      (Status.UnprocessableContent, json("""{"error": "Nie ma takiego miejsca na Ziemi"}""")))
    assert(send(server, Method.GET, uri"/settings/town") == (Status.Ok, Json.Null))
  }
