package hart.garmin

import cats.effect.{IO, Ref}
import cats.effect.std.AtomicCell
import cats.syntax.apply.*
import io.circe.Json
import io.circe.parser.parse
import java.nio.charset.StandardCharsets.UTF_8
import java.time.{Duration, Instant}
import java.util.Base64
import org.http4s.{Header, Headers, Method, Request, Response, Status, Uri}
import org.http4s.client.Client
import org.http4s.headers.`Retry-After`
import org.typelevel.ci.*
import org.typelevel.log4cats.Logger
import org.typelevel.log4cats.slf4j.Slf4jLogger
import scala.concurrent.duration.*
import scala.util.Try

/**
 * Garmin's Personal API (ARCHITECTURE §2.2): exchanges the owner's key for a
 * token that lasts a day, and reads with the token. There is no refresh token;
 * renewing means exchanging the key again.
 *
 * Every failure is a [[GarminError]]. The key and the token are in none of
 * them and in no log line, which is why nothing of a library's exception is
 * kept but its class.
 */
class GarminClient private (
  config: GarminConfig,
  http: Client[IO],
  now: IO[Instant],
  cell: AtomicCell[IO, Option[GarminClient.Token]],
  pause: Ref[IO, Option[GarminClient.Pause]],
  log: Logger[IO],
):
  import GarminClient.*

  /**
   * Whether Garmin lets us in. Asks for the list of activity types, which goes
   * the same way as the data but says nothing about the owner. An answer that
   * is not such a list does not count: it proves nothing about the data.
   */
  def check: IO[Unit] =
    get("activity-service/activity/activityTypes/simple")(json =>
      Either.cond(isActivityTypes(json), (), "not a list of activity types"))

  /** What is at `path`; `null` when Garmin answers with nothing. */
  def getJson(path: String): IO[Json] = get(path)(Right(_))

  /** What `decode` makes of the answer; its Left says what is wrong with it. */
  private def get[A](path: String)(decode: Json => Either[String, A]): IO[A] =
    token(rejected = None).flatMap(first =>
      read(path, first)(decode).recoverWith {
        // Good for a day, but Garmin may withdraw it earlier. One new token
        // tells a stale token from a bad key.
        case GarminError.Refused(401, _) => token(rejected = Some(first)).flatMap(read(path, _)(decode))
      }) <* throttlingOver

  private def read[A](path: String, token: Token)(decode: Json => Either[String, A]): IO[A] =
    val request = Request[IO](
      Method.GET,
      config.baseUrl.addPath(path),
      headers = Headers(authorization("Bearer", token.value), Header.Raw(ci"Accept", "application/json")))
    send(request, Seq(token.value), refusals = Set(Status.Unauthorized, Status.Forbidden)) { response =>
      response.bodyText.compile.string.flatMap { text =>
        val json = if text.isBlank then Right(Json.Null) else parse(text).left.map(_ => "not JSON")
        IO.fromEither(json.flatMap(decode).left.map(GarminError.Unexpected(response.status.code, _)))
      }
    }

  /**
   * The token in hand, or a new one when there is none, it is about to lapse,
   * or it is the one Garmin just `rejected`. The cell lets one caller at a time
   * through, so callers arriving together share one exchange.
   */
  private def token(rejected: Option[Token]): IO[Token] =
    cell.evalModify { held =>
      now.flatMap { time =>
        held.filter(t => time.isBefore(t.renewAt) && !rejected.contains(t)) match
          case Some(good) => IO.pure((held, good))
          case None       => exchange(time).map(fresh => (Some(fresh), fresh))
      }
    }

  private def exchange(time: Instant): IO[Token] =
    IO.fromOption(config.apiKey)(GarminError.NotConfigured).flatMap { key =>
      // The answer is the bare token. Asking for JSON gets a 406, so there is
      // no Accept header.
      val request = Request[IO](
        Method.POST,
        config.baseUrl.addPath("personalapitoken-service/personal-api/personal-api-key/token"),
        headers = Headers(authorization("ApiKey", key)))
      // Only the key differs from one exchange to the next, so a bad request
      // means a bad key here. On a read it means a bad request.
      val refusals = Set(Status.BadRequest, Status.Unauthorized, Status.Forbidden)
      send(request, Seq(key), refusals) { response =>
        // One byte over the limit tells a longer answer from one that fits. A
        // token cut short could still show its expiry time, and Garmin would
        // then refuse it as if the key were bad.
        response.body.take(MaxTokenBytes + 1).compile.to(Array).flatMap { bytes =>
          if bytes.length > MaxTokenBytes then
            IO.raiseError(GarminError.Unexpected(response.status.code, "too long for a token"))
          else
            IO.fromOption(Token.read(String(bytes, UTF_8).trim, time))(
              GarminError.Unexpected(response.status.code, "not a token with an expiry time"))
        }
      }
    }

  /** Every request goes through here, and none is sent during a pause Garmin asked for. */
  private def send[A](request: Request[IO], secrets: Seq[Secret], refusals: Set[Status])(
    read: Response[IO] => IO[A]
  ): IO[A] =
    (pause.get, now).flatMapN {
      case (Some(held), time) if time.isBefore(held.until) => IO.raiseError(GarminError.RateLimited(held.until))
      case _                                               => sendNow(request, secrets, refusals)(read)
    }

  private def sendNow[A](request: Request[IO], secrets: Seq[Secret], refusals: Set[Status])(
    read: Response[IO] => IO[A]
  ): IO[A] =
    val what = s"${request.method} ${request.uri.path}"
    http
      .run(request)
      .use(response => if response.status.isSuccess then read(response) else failure(response, secrets, refusals))
      .timeout(Patience)
      .handleErrorWith {
        case known: GarminError => IO.raiseError(known)
        case other              => IO.raiseError(GarminError.Unavailable(None, other.getClass.getSimpleName))
      }
      .attempt
      .timed
      .flatMap { case (took, result) =>
        val outcome = result.fold(_.getMessage, _ => "ok")
        log.info(s"$what: $outcome, ${took.toMillis} ms") *> IO.fromEither(result)
      }

  private def failure(response: Response[IO], secrets: Seq[Secret], refusals: Set[Status]): IO[Nothing] =
    response.status match
      case status if refusals(status) =>
        reason(response, secrets).flatMap(why => IO.raiseError(GarminError.Refused(response.status.code, why)))
      case Status.TooManyRequests =>
        startPause(response).flatMap(until => IO.raiseError(GarminError.RateLimited(until)))
      case status if status.responseClass == Status.ServerError || status == Status.RequestTimeout =>
        IO.raiseError(GarminError.Unavailable(Some(status.code), s"status ${status.code}"))
      case status =>
        IO.raiseError(GarminError.Unexpected(status.code, "no data"))

  /** Until when to leave Garmin alone (ARCHITECTURE §6.3). */
  private def startPause(response: Response[IO]): IO[Instant] =
    now.flatMap { time =>
      val asked = response.headers.get[`Retry-After`].map(_.retry.fold(
        date => Duration.between(time, date.toInstant),
        seconds => Duration.ofSeconds(seconds.min(MaxAsked.toSeconds))))
      pause.modify { held =>
        val next = held match
          // Sent before the pause began, so not a sign that it was too short.
          case Some(p) if time.isBefore(p.until) =>
            asked.map(time.plus(_)).filter(_.isAfter(p.until)).fold(p)(later => p.copy(until = later))
          case _ =>
            val doubled = held.fold(FirstWait)(_.length.multipliedBy(2))
            val wait = asked.getOrElse(Seq(Seq(doubled, FirstWait).max, LongestWait).min)
            Pause(time.plus(wait), wait)
        (Some(next), next.until)
      }
    }

  /** Data came through, so the next pause starts short again. One still running stays. */
  private def throttlingOver: IO[Unit] =
    now.flatMap(time => pause.update(_.filter(p => time.isBefore(p.until))))

  /** Garmin's own words, when its answer has the usual form. */
  private def reason(response: Response[IO], secrets: Seq[Secret]): IO[Option[String]] =
    response.bodyText.compile.string.attempt.map { body =>
      for
        json <- body.toOption.flatMap(parse(_).toOption)
        said <- List("clientMessage", "message", "error")
                  .flatMap(json.hcursor.get[String](_).toOption)
                  .find(!_.isBlank)
        // Scrubbed before it is cut: half a key would not be recognised.
      yield Secret.scrub(said, secrets).replaceAll("\\s+", " ").trim.take(MaxReason)
    }

object GarminClient:

  def create(config: GarminConfig, http: Client[IO], now: IO[Instant] = IO.realTimeInstant): IO[GarminClient] =
    (AtomicCell[IO].of(Option.empty[Token]), Ref[IO].of(Option.empty[Pause]))
      .mapN(GarminClient(config, http, now, _, _, Slf4jLogger.getLoggerFromName[IO]("chart.garmin")))

  /** Nothing is sent before `until`. `length` is how long that was, for doubling it. */
  private final case class Pause(until: Instant, length: Duration)

  /** As in Garmin's own client: `[{"key": "running"}, {"key": "trail_running", "parent": "running"}]`. */
  private def isActivityTypes(json: Json): Boolean =
    json.asArray.exists(types => types.nonEmpty && types.forall(_.hcursor.get[String]("key").isRight))

  /** A token, and from when it should be replaced. */
  private final case class Token(value: Secret, renewAt: Instant)

  private object Token:
    /**
     * Reads the expiry time out of the token (a JWT). Garmin is asked for a new
     * one an hour ahead, as its own client does, or halfway when less than two
     * hours are left: near the key's own end tokens are short.
     */
    def read(text: String, now: Instant): Option[Token] =
      for
        payload <- text.split('.').lift(1)
        decoded <- Try(String(Base64.getUrlDecoder.decode(payload), UTF_8)).toOption
        seconds <- parse(decoded).toOption.flatMap(_.hcursor.get[Long]("exp").toOption)
        expires <- Try(Instant.ofEpochSecond(seconds)).toOption
      yield
        val half = Duration.between(now, expires).dividedBy(2)
        Token(Secret(text), expires.minus(if half.compareTo(RenewAhead) < 0 then half else RenewAhead))

  private val RenewAhead = Duration.ofHours(1)
  private val Patience = 20.seconds
  private val MaxReason = 200
  private val FirstWait = Duration.ofMinutes(15)
  private val LongestWait = Duration.ofHours(6)
  /** Garmin's own wish is obeyed however long; this only keeps the sum a date. */
  private val MaxAsked = Duration.ofDays(365)
  private val MaxTokenBytes = 64L * 1024

  private def authorization(scheme: String, secret: Secret): Header.Raw =
    Header.Raw(ci"Authorization", s"$scheme ${secret.reveal}")
