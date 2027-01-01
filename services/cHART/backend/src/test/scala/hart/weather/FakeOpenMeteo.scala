package hart.weather

import cats.effect.{IO, Ref}
import cats.effect.unsafe.implicits.global
import io.circe.Json
import io.circe.syntax.*
import java.time.Instant
import org.http4s.{HttpApp, Request, Response, Status}
import org.http4s.circe.CirceEntityEncoder.*
import org.http4s.client.Client
import org.http4s.implicits.*
import org.typelevel.log4cats.Logger
import org.typelevel.log4cats.slf4j.Slf4jLogger
import scala.concurrent.duration.*

/** An Open-Meteo that answers as told and remembers what it was asked. */
class FakeOpenMeteo(answer: Request[IO] => IO[Response[IO]]):

  private val asked = Ref.unsafe[IO, List[Request[IO]]](Nil)

  def requests: List[Request[IO]] = asked.get.unsafeRunSync().reverse

  val client: OpenMeteo = FakeOpenMeteo.over(Client.fromHttpApp(
    HttpApp[IO](request => asked.update(request :: _) *> answer(request))))

object FakeOpenMeteo:

  private val log: Logger[IO] = Slf4jLogger.getLoggerFromName[IO]("test.weather")

  private val urls = OpenMeteo.Urls(
    forecast  = uri"http://forecast.test/v1/forecast",
    geocoding = uri"http://geocoding.test/v1/search")

  def over(client: Client[IO]): OpenMeteo = OpenMeteo(client, urls, log, timeout = 200.millis)

  def json(body: Json): FakeOpenMeteo = FakeOpenMeteo(_ => IO.pure(Response[IO]().withEntity(body)))

  def status(status: Status): FakeOpenMeteo = FakeOpenMeteo(_ => IO.pure(Response[IO](status)))

  /** A forecast in Open-Meteo's own shape. The n-th hour has n as its precipitation. */
  def forecast(start: Instant, hours: Int, zone: String): Json =
    def series(value: Int => Double) = (0 until hours).map(value).asJson
    Json.obj(
      "timezone" -> zone.asJson,
      "hourly"   -> Json.obj(
        "time"                 -> (0 until hours).map(start.getEpochSecond + _ * 3600L).asJson,
        "temperature_2m"       -> series(_ / 10.0),
        "apparent_temperature" -> series(_ / 10.0 - 3),
        "wind_speed_10m"       -> series(_ => 12.5),
        "precipitation"        -> series(_.toDouble)))
