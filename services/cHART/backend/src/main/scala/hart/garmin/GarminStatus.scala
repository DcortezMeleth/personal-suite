package hart.garmin

import cats.effect.IO
import cats.syntax.applicativeError.*
import io.circe.Encoder
import io.circe.generic.semiauto.deriveEncoder
import java.time.{Instant, LocalDate, ZoneOffset}
import java.time.temporal.ChronoUnit.DAYS

enum ConnectionState(val key: String):
  case NotConfigured extends ConnectionState("not_configured")
  case Connected     extends ConnectionState("connected")
  /** Works, but the key expires within [[GarminStatus.WarnDays]] days. */
  case ExpiringSoon  extends ConnectionState("expiring_soon")
  case Refused       extends ConnectionState("refused")
  /** No verdict on the key: Garmin did not answer, or not in a way we know. */
  case Unavailable   extends ConnectionState("unavailable")

object ConnectionState:
  given Encoder[ConnectionState] = Encoder.encodeString.contramap(_.key)

/**
 * @param reason           Garmin's own words, when it refused the key and gave any
 * @param httpStatus       what Garmin answered with, when that was the trouble
 * @param retryAt          when Garmin may be asked again, after it asked for a pause
 * @param expiresOn        from the configuration; Garmin does not tell
 * @param daysLeft         until `expiresOn`; negative when it has passed
 * @param expiryUnreadable a date was given, but not as YYYY-MM-DD
 */
final case class GarminStatus(
  state: ConnectionState,
  reason: Option[String],
  httpStatus: Option[Int],
  retryAt: Option[Instant],
  expiresOn: Option[LocalDate],
  daysLeft: Option[Long],
  expiryUnreadable: Boolean,
)

object GarminStatus:
  given Encoder[GarminStatus] = deriveEncoder

  /** Garmin writes to the owner a week ahead; its shortest key lasts 30 days. */
  val WarnDays = 14L

  /** Asks Garmin, each time: the answer is for somebody looking at Settings. */
  def of(config: GarminConfig, client: GarminClient): IO[GarminStatus] =
    for
      result <- client.check.attemptNarrow[GarminError]
      today  <- IO.realTimeInstant.map(_.atZone(ZoneOffset.UTC).toLocalDate)
    yield from(config.expiry, result, today)

  def from(expiry: KeyExpiry, result: Either[GarminError, Unit], today: LocalDate): GarminStatus =
    val expiresOn = expiry match
      case KeyExpiry.On(date) => Some(date)
      case _                  => None
    val daysLeft = expiresOn.map(DAYS.between(today, _))
    val (state, reason, httpStatus) = result match
      case Right(())                                => (if daysLeft.exists(_ <= WarnDays) then ConnectionState.ExpiringSoon else ConnectionState.Connected, None, None)
      case Left(GarminError.NotConfigured)          => (ConnectionState.NotConfigured, None, None)
      case Left(GarminError.Refused(code, why))     => (ConnectionState.Refused, why, Some(code))
      case Left(GarminError.RateLimited(_))         => (ConnectionState.Unavailable, None, Some(429))
      case Left(GarminError.Unavailable(code, _))   => (ConnectionState.Unavailable, None, code)
      case Left(GarminError.Unexpected(code, _))    => (ConnectionState.Unavailable, None, Some(code))
    val retryAt = result.left.toOption.collect { case GarminError.RateLimited(until) => until }
    GarminStatus(state, reason, httpStatus, retryAt, expiresOn, daysLeft, expiry == KeyExpiry.Unreadable)
