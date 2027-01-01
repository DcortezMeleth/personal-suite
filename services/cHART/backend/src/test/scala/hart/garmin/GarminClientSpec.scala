package hart.garmin

import cats.effect.{IO, Ref}
import cats.effect.unsafe.implicits.global
import cats.syntax.parallel.*
import fs2.Stream
import io.circe.Json
import io.circe.parser.parse
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Instant
import org.http4s.{Header, Response, Status}
import org.scalatest.funsuite.AnyFunSuite
import org.typelevel.ci.*

class GarminClientSpec extends AnyFunSuite:

  private def failure(io: IO[?]): IO[Throwable] =
    io.attempt.map(_.swap.getOrElse(fail("expected a failure")))

  test("the key is exchanged once, and the token used from then on") {
    FakeGarmin.start.flatMap(g => g.client().map((g, _))).use { case (garmin, client) =>
      for
        body <- client.getJson("some-service/thing")
        _    <- client.check
        seen <- garmin.seen.get
      yield
        assert(parse(FakeGarmin.ActivityTypes).contains(body))
        assert(seen.map(_.method) == Vector("POST", "GET", "GET"))
        assert(seen(0).path == "/personalapitoken-service/personal-api/personal-api-key/token")
        assert(seen(0).authorization == s"ApiKey ${FakeGarmin.Key}")
        // Garmin answers 406 to a request for a JSON token.
        assert(!seen(0).accept.exists(_.contains("json")))
        assert(seen(1).path == "/some-service/thing")
        assert(seen(1).authorization.startsWith("Bearer eyJ"))
        assert(seen(1).authorization == seen(2).authorization)
    }.unsafeRunSync()
  }

  test("callers arriving together share one exchange") {
    FakeGarmin.start.flatMap(g => g.client().map((g, _))).use { case (garmin, client) =>
      List.fill(8)(client.check).parSequence_ >> garmin.exchanges.map(n => assert(n == 1))
    }.unsafeRunSync()
  }

  test("a token is replaced an hour before it lapses, not earlier") {
    val start = Instant.parse("2026-03-01T08:00:00Z")
    val use = for
      garmin <- FakeGarmin.start
      clock  <- Ref[IO].of(start).toResource
      client <- garmin.client(now = clock.get)
    yield (garmin, clock, client)
    use.use { case (garmin, clock, client) =>
      for
        _      <- garmin.exchange.set(n => Response[IO]().withEntity(FakeGarmin.token(start.plusSeconds(86400), n)))
        _      <- client.check
        _      <- clock.set(start.plusSeconds(23 * 3600 - 1)) >> client.check
        before <- garmin.exchanges
        _      <- clock.set(start.plusSeconds(23 * 3600)) >> client.check
        after  <- garmin.exchanges
      yield assert((before, after) == (1, 2))
    }.unsafeRunSync()
  }

  test("a token with little time left is still used for half of it") {
    val start = Instant.parse("2026-03-01T08:00:00Z")
    FakeGarmin.start.flatMap(g => g.client(now = IO.pure(start)).map((g, _))).use { case (garmin, client) =>
      garmin.exchange.set(n => Response[IO]().withEntity(FakeGarmin.token(start.plusSeconds(600), n))) >>
        client.check >> client.check >> garmin.exchanges.map(n => assert(n == 1))
    }.unsafeRunSync()
  }

  test("a token withdrawn early is replaced once, and the request repeated") {
    FakeGarmin.start.flatMap(g => g.client().map((g, _))).use { case (garmin, client) =>
      for
        _     <- client.check
        stale <- garmin.seen.get.map(_.last.authorization)
        _     <- garmin.data.set { request =>
                   val sent = request.headers.headers.find(_.name.toString.equalsIgnoreCase("Authorization")).map(_.value)
                   if sent.contains(stale) then FakeGarmin.refusal(Status.Unauthorized, "expired")
                   else Response[IO]().withEntity("[1]")
                 }
        body  <- client.getJson("x")
        n     <- garmin.exchanges
      yield
        assert(body == Json.arr(Json.fromInt(1)))
        assert(n == 2)
    }.unsafeRunSync()
  }

  test("a key that gets tokens but no data is refused after one more try") {
    FakeGarmin.start.flatMap(g => g.client().map((g, _))).use { case (garmin, client) =>
      for
        _     <- garmin.data.set(_ => FakeGarmin.refusal(Status.Unauthorized, "No access"))
        error <- failure(client.check)
        seen  <- garmin.seen.get
      yield
        assert(error == GarminError.Refused(401, Some("No access")))
        assert(seen.map(_.method) == Vector("POST", "GET", "POST", "GET"))
    }.unsafeRunSync()
  }

  test("Garmin's answers to the exchange become clear errors") {
    val cases = List[(Response[IO], GarminError => Boolean)](
      FakeGarmin.refusal(Status.Unauthorized, "Key expired") -> (_ == GarminError.Refused(401, Some("Key expired"))),
      FakeGarmin.refusal(Status.Forbidden, "Revoked")        -> (_ == GarminError.Refused(403, Some("Revoked"))),
      Response[IO](Status.Unauthorized).withEntity("<html>")  -> (_ == GarminError.Refused(401, None)),
      FakeGarmin.refusal(Status.BadRequest, "Malformed key")  -> (_ == GarminError.Refused(400, Some("Malformed key"))),
      Response[IO](Status.BadGateway)                         -> { case GarminError.Unavailable(Some(502), _) => true; case _ => false },
      Response[IO](Status.NotFound)                           -> { case GarminError.Unexpected(404, _) => true; case _ => false },
      Response[IO]().withEntity("<html>Welcome</html>")       -> { case GarminError.Unexpected(200, _) => true; case _ => false },
    )
    FakeGarmin.start.flatMap(g => g.client().map((g, _))).use { case (garmin, client) =>
      cases.foldLeft(IO.unit) { case (before, (answer, expected)) =>
        before >> garmin.exchange.set(_ => answer) >> failure(client.check).map {
          case error: GarminError => assert(expected(error), error)
          case other              => fail(s"not a GarminError: $other")
        }.void
      }
    }.unsafeRunSync()
  }

  test("a bad request for data says nothing about the key") {
    FakeGarmin.start.flatMap(g => g.client().map((g, _))).use { case (garmin, client) =>
      garmin.data.set(_ => FakeGarmin.refusal(Status.BadRequest, "Bad parameter")) >>
        failure(client.check).map(error => assert(error == GarminError.Unexpected(400, "no data")))
    }.unsafeRunSync()
  }

  test("only a list of activity types counts as connected") {
    val answers = List(
      Response[IO](Status.NoContent)                       -> 204,
      Response[IO]()                                       -> 200,
      Response[IO]().withEntity("null")                    -> 200,
      Response[IO]().withEntity("""{"error":"failed"}""")  -> 200,
      Response[IO]().withEntity("[]")                      -> 200,
      Response[IO]().withEntity("""[{"error":"failed"}]""") -> 200,
    )
    FakeGarmin.start.flatMap(g => g.client().map((g, _))).use { case (garmin, client) =>
      answers.foldLeft(IO.unit) { case (before, (answer, code)) =>
        before >> garmin.data.set(_ => answer) >> failure(client.check).map(error =>
          assert(error == GarminError.Unexpected(code, "not a list of activity types"))).void
      }
    }.unsafeRunSync()
  }

  /** A 429, asking for a wait of `retryAfter` if given. */
  private def slowDown(retryAfter: Option[String]): Response[IO] =
    Response[IO](Status.TooManyRequests).putHeaders(retryAfter.toList.map(Header.Raw(ci"Retry-After", _)))

  private val noon = Instant.parse("2026-03-01T12:00:00Z")

  /** A fake Garmin with tokens good for the test's own day, and a client whose clock the test sets. */
  private def atNoon(test: (FakeGarmin, Ref[IO, Instant], GarminClient) => IO[Any]): Unit =
    (for
      garmin <- FakeGarmin.start
      _      <- garmin.exchange.set(n => Response[IO]().withEntity(FakeGarmin.token(noon.plusSeconds(86400 * 3), n))).toResource
      clock  <- Ref[IO].of(noon).toResource
      client <- garmin.client(now = clock.get)
    yield (garmin, clock, client)).use(test.tupled(_).void).unsafeRunSync()

  test("after a 429 nothing is sent until the time Garmin named, then it is asked again") {
    for (retryAfter, seconds) <- List("120" -> 120L, "Sun, 01 Mar 2026 13:00:00 GMT" -> 3600L) do
      atNoon { (garmin, clock, client) =>
        val until = noon.plusSeconds(seconds)
        for
          _      <- garmin.data.set(_ => slowDown(Some(retryAfter)))
          first  <- failure(client.check)
          asked  <- garmin.seen.get.map(_.size)
          _      <- garmin.data.set(_ => Response[IO]().withEntity(FakeGarmin.ActivityTypes))
          again  <- failure(client.check)
          _      <- clock.set(until.minusSeconds(1))
          last   <- failure(client.check)
          during <- garmin.seen.get.map(_.size)
          _      <- clock.set(until) >> client.check
          after  <- garmin.seen.get.map(_.size)
        yield
          assert(List(first, again, last).forall(_ == GarminError.RateLimited(until)))
          assert((asked, during, after) == (2, 2, 3))
      }
  }

  test("a 429 on the exchange holds back the next exchange too") {
    atNoon { (garmin, _, client) =>
      for
        _ <- garmin.exchange.set(_ => slowDown(Some("60")))
        _ <- List.fill(4)(failure(client.check)).parSequence
        n <- garmin.exchanges
      yield assert(n == 1)
    }
  }

  test("when Garmin names no time, the wait is 15 minutes, doubled up to 6 hours, and short again after data") {
    atNoon { (garmin, clock, client) =>
      /** Minutes until the next try, having waited out the one before. */
      val refused = failure(client.check).flatMap {
        case GarminError.RateLimited(until) =>
          clock.getAndSet(until).map(java.time.Duration.between(_, until).toMinutes)
        case other => IO(fail(s"unexpected: $other"))
      }
      for
        _     <- garmin.data.set(_ => slowDown(None))
        waits <- List.fill(7)(refused).foldLeft(IO.pure(List.empty[Long]))((done, next) => done.flatMap(d => next.map(d :+ _)))
        _     <- garmin.data.set(_ => Response[IO]().withEntity(FakeGarmin.ActivityTypes)) >> client.check
        _     <- garmin.data.set(_ => slowDown(None))
        fresh <- refused
      yield
        assert(waits == List(15, 30, 60, 120, 240, 360, 360))
        assert(fresh == 15)
    }
  }

  test("a token that arrives in many small pieces is used whole") {
    FakeGarmin.start.flatMap(g => g.client().map((g, _))).use { case (garmin, client) =>
      val token = FakeGarmin.token(Instant.now.plusSeconds(86400)) + "x" * 200
      for
        // A chunk, and so a write to the socket, for every byte.
        _    <- garmin.exchange.set(_ => Response[IO](body = Stream.emits(token.getBytes(UTF_8)).chunkLimit(1).unchunks))
        _    <- client.check
        seen <- garmin.seen.get
      yield assert(seen.last.authorization == s"Bearer $token")
    }.unsafeRunSync()
  }

  test("an answer too long for a token is turned down, not cut") {
    FakeGarmin.start.flatMap(g => g.client().map((g, _))).use { case (garmin, client) =>
      val endless = FakeGarmin.token(Instant.now.plusSeconds(86400)) + "x" * (64 * 1024)
      for
        _     <- garmin.exchange.set(_ => Response[IO]().withEntity(endless))
        error <- failure(client.check)
        seen  <- garmin.seen.get
      yield
        assert(error == GarminError.Unexpected(200, "too long for a token"))
        assert(seen.map(_.method) == Vector("POST"))
    }.unsafeRunSync()
  }

  test("a Garmin nobody answers for is unavailable") {
    val gone = FakeGarmin.start.use(IO.pure).unsafeRunSync()
    gone.client().use(client => failure(client.check)).unsafeRunSync() match
      case GarminError.Unavailable(None, _) => succeed
      case other                            => fail(s"unexpected: $other")
  }

  test("without a key nothing is sent") {
    FakeGarmin.start.flatMap(g => g.client(key = None).map((g, _))).use { case (garmin, client) =>
      for
        error <- failure(client.check)
        seen  <- garmin.seen.get
      yield
        assert(error == GarminError.NotConfigured)
        assert(seen.isEmpty)
    }.unsafeRunSync()
  }
