package hart.api

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import ch.qos.logback.classic.{Level, Logger}
import ch.qos.logback.classic.spi.{ILoggingEvent, ThrowableProxyUtil}
import ch.qos.logback.core.read.ListAppender
import hart.garmin.{FakeGarmin, GarminStatus, KeyExpiry}
import io.circe.Json
import io.circe.parser.parse
import java.time.{LocalDate, ZoneOffset}
import org.http4s.{Method, Request, Response, Status}
import org.http4s.implicits.*
import org.scalatest.funsuite.AnyFunSuite
import org.slf4j.LoggerFactory
import scala.jdk.CollectionConverters.*

/** `/api/garmin/status` in front of the real client and a fake Garmin. */
class GarminRoutesSpec extends AnyFunSuite:

  private def today = LocalDate.now(ZoneOffset.UTC)

  /** The answer's text, after `prepare` has told Garmin how to behave. */
  private def ask(
    key: Option[String] = Some(FakeGarmin.Key),
    expiry: KeyExpiry = KeyExpiry.Missing,
  )(prepare: FakeGarmin => IO[Unit] = _ => IO.unit): IO[String] =
    FakeGarmin.start.flatMap(g => g.client(key).map((g, _))).use { case (garmin, client) =>
      val app = GarminRoutes(GarminStatus.of(garmin.config(key, expiry), client)).routes.orNotFound
      prepare(garmin) >> app.run(Request[IO](Method.GET, uri"/garmin/status")).flatMap { response =>
        assert(response.status == Status.Ok)
        response.as[String]
      }
    }

  private def status(text: IO[String]): Json = parse(text.unsafeRunSync()).fold(throw _, identity)
  private def field(json: Json, name: String): Json = json.hcursor.downField(name).focus.getOrElse(fail(s"no $name"))
  private def state(json: Json): String = field(json, "state").asString.getOrElse("")

  test("not configured") {
    assert(state(status(ask(key = None)())) == "not_configured")
  }

  test("connected, with the day the key expires") {
    val json = status(ask(expiry = KeyExpiry.On(today.plusDays(200)))())
    assert(state(json) == "connected")
    assert(field(json, "expiresOn") == Json.fromString(today.plusDays(200).toString))
    assert(field(json, "reason").isNull)
  }

  test("connected without a usable expiry date, and says which it is") {
    val missing = status(ask()())
    val unreadable = status(ask(expiry = KeyExpiry.Unreadable)())
    assert(state(missing) == "connected" && field(missing, "expiryUnreadable") == Json.False)
    assert(state(unreadable) == "connected" && field(unreadable, "expiryUnreadable") == Json.True)
  }

  test("expiring soon from 14 days before, and after a date that turned out wrong") {
    assert(state(status(ask(expiry = KeyExpiry.On(today.plusDays(16)))())) == "connected")
    assert(state(status(ask(expiry = KeyExpiry.On(today.plusDays(13)))())) == "expiring_soon")
    assert(state(status(ask(expiry = KeyExpiry.On(today.minusDays(3)))())) == "expiring_soon")
  }

  test("refused, with Garmin's reason, even when the key was about to expire") {
    val json = status(ask(expiry = KeyExpiry.On(today))(
      _.exchange.set(_ => FakeGarmin.refusal(Status.Unauthorized, "API key has expired"))))
    assert(state(json) == "refused")
    assert(field(json, "reason") == Json.fromString("API key has expired"))
  }

  test("a Garmin that fails is unavailable, not a refused key") {
    val json = status(ask()(_.exchange.set(_ => Response[IO](Status.ServiceUnavailable))))
    assert(state(json) == "unavailable")
    assert(field(json, "httpStatus") == Json.fromInt(503))
  }

  test("asked to slow down, it says until when") {
    val before = java.time.Instant.now
    val json = status(ask()(_.data.set(_ => Response[IO](Status.TooManyRequests))))
    assert(state(json) == "unavailable")
    assert(field(json, "httpStatus") == Json.fromInt(429))
    val retryAt = field(json, "retryAt").as[java.time.Instant].fold(throw _, identity)
    assert(!retryAt.isBefore(before.plusSeconds(15 * 60)))
  }

  test("neither the key nor the token is in any log line or answer, even when Garmin repeats them") {
    val root = LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).asInstanceOf[Logger]
    val lines = ListAppender[ILoggingEvent]()
    val level = root.getLevel
    lines.start()
    root.addAppender(lines)
    // Everything any library would say, not only what is usually shown.
    root.setLevel(Level.TRACE)
    val token = FakeGarmin.token(java.time.Instant.now.plusSeconds(86400))
    val answers =
      try
        List(
          // All well.
          ask()(_.exchange.set(_ => Response[IO]().withEntity(token))),
          // The key comes back in the refusal, whole and cut short.
          ask()(_.exchange.set(_ => FakeGarmin.refusal(Status.Unauthorized, s"Bad key ${FakeGarmin.Key}"))),
          ask()(_.exchange.set(_ => FakeGarmin.refusal(Status.Forbidden, s"Bad key ${FakeGarmin.Key.take(15)}"))),
          // So does the token.
          ask()(g =>
            g.exchange.set(_ => Response[IO]().withEntity(token)) >>
              g.data.set(_ => FakeGarmin.refusal(Status.Forbidden, s"Bad token $token"))),
          // And in answers that are not what was asked for.
          ask()(_.exchange.set(_ => Response[IO]().withEntity(s"<html>${FakeGarmin.Key}</html>"))),
          ask()(g =>
            g.exchange.set(_ => Response[IO]().withEntity(token)) >>
              g.data.set(_ => Response[IO]().withEntity(s"not json $token"))),
        ).map(_.unsafeRunSync())
      finally
        root.setLevel(level)
        root.detachAppender(lines)

    val logged = lines.list.asScala.toList.map(e =>
      e.getFormattedMessage + Option(e.getThrowableProxy).fold("")(ThrowableProxyUtil.asString))

    // The test would prove nothing if these had not been caught.
    assert(logged.exists(_.contains("personal-api-key/token: ok")))
    assert(logged.exists(_.contains("Garmin refused the key (401)")))
    assert(answers.exists(_.contains("Bad key •••")) && answers.exists(_.contains("Bad token •••")))

    val secrets = List(FakeGarmin.Key, FakeGarmin.Key.take(15), token) ++ token.split('.')
    for text <- logged ++ answers; secret <- secrets do
      assert(!text.contains(secret), "a secret got out")
  }
