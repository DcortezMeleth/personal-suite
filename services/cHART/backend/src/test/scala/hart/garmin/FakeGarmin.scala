package hart.garmin

import cats.effect.{IO, Ref, Resource}
import com.comcast.ip4s.{host, port}
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Instant
import java.util.Base64
import org.http4s.{HttpApp, Request, Response, Status, Uri}
import org.http4s.ember.client.EmberClientBuilder
import org.http4s.ember.server.EmberServerBuilder
import org.typelevel.ci.*
import scala.concurrent.duration.*

/**
 * A Garmin of our own on a local port. `exchange` and `data` are what it
 * answers, and can be changed while it runs; `seen` is what it was asked.
 */
final class FakeGarmin(
  val uri: Uri,
  val exchange: Ref[IO, Int => Response[IO]],
  val data: Ref[IO, Request[IO] => Response[IO]],
  val seen: Ref[IO, Vector[FakeGarmin.Asked]],
):
  def exchanges: IO[Int] = seen.get.map(_.count(_.method == "POST"))

  /** A client of this Garmin, holding `key`, whose clock shows `now`. */
  def client(key: Option[String] = Some(FakeGarmin.Key), now: IO[Instant] = IO.realTimeInstant): Resource[IO, GarminClient] =
    EmberClientBuilder.default[IO].build.evalMap(GarminClient.create(config(key), _, now))

  def config(key: Option[String] = Some(FakeGarmin.Key), expiry: KeyExpiry = KeyExpiry.Missing): GarminConfig =
    GarminConfig(key.map(Secret(_)), expiry, uri)

object FakeGarmin:

  final case class Asked(method: String, path: String, authorization: String, accept: Option[String])

  /** Invented, in the shape of a real one. */
  val Key = "GCDC_invented-key-0123456789"

  /** In the shape Garmin's own client expects. */
  val ActivityTypes = """[{"key":"running"},{"key":"trail_running","parent":"running"}]"""

  /** An unsigned JWT. `n` keeps tokens of the same expiry apart. */
  def token(expires: Instant, n: Int = 1): String =
    def part(json: String) = Base64.getUrlEncoder.withoutPadding.encodeToString(json.getBytes(UTF_8))
    s"${part("""{"alg":"none"}""")}.${part(s"""{"n":$n,"exp":${expires.getEpochSecond}}""")}.signature$n"

  def refusal(status: Status, message: String): Response[IO] =
    Response[IO](status).withEntity(s"""{"clientMessage":"$message","errorId":"1","error":"Refused"}""")

  /** Accepts the key, gives a new token valid for a day each time, and has a list of activity types for data. */
  val start: Resource[IO, FakeGarmin] =
    for
      exchange <- Ref[IO].of[Int => Response[IO]](n =>
                    Response[IO]().withEntity(token(Instant.now.plusSeconds(86400), n))).toResource
      data     <- Ref[IO].of[Request[IO] => Response[IO]](_ => Response[IO]().withEntity(ActivityTypes)).toResource
      seen     <- Ref[IO].of(Vector.empty[Asked]).toResource
      app       = HttpApp[IO] { request =>
                    def header(name: CIString) = request.headers.get(name).map(_.head.value)
                    val asked = Asked(request.method.name, request.uri.path.renderString,
                      header(ci"Authorization").getOrElse(""), header(ci"Accept"))
                    seen.updateAndGet(_ :+ asked).map(_.count(_.method == "POST")).flatMap(n =>
                      if asked.method == "POST" then exchange.get.map(_(n)) else data.get.map(_(request)))
                  }
      server   <- EmberServerBuilder.default[IO]
                    .withHost(host"127.0.0.1").withPort(port"0")
                    .withShutdownTimeout(0.seconds)
                    .withHttpApp(app).build
    yield FakeGarmin(Uri.unsafeFromString(s"http://127.0.0.1:${server.address.getPort}"), exchange, data, seen)
