package hart.garmin

import java.time.Instant
import scala.util.control.NoStackTrace

/**
 * Why Garmin gave no data. The messages are for the log, so they hold no word
 * of Garmin's answer; `Refused.reason` is for the owner, and already scrubbed
 * of secrets. None has a cause: a library's exception may quote the request.
 */
sealed abstract class GarminError(message: String) extends RuntimeException(message) with NoStackTrace

object GarminError:

  /** There is no key. */
  case object NotConfigured extends GarminError("no Garmin key is configured")

  /** Garmin does not accept the key, or does not let it read this. A new key is needed. */
  final case class Refused(status: Int, reason: Option[String])
    extends GarminError(s"Garmin refused the key ($status)")

  /** Too many requests. Nothing more is sent before `until`. */
  final case class RateLimited(until: Instant) extends GarminError(s"Garmin asks to slow down (429), until $until")

  /** Garmin could not be reached, or failed itself. Waiting helps. */
  final case class Unavailable(status: Option[Int], what: String)
    extends GarminError(s"Garmin is unavailable: $what")

  /** An answer this client does not know; Garmin may have changed its API. */
  final case class Unexpected(status: Int, what: String)
    extends GarminError(s"unexpected answer from Garmin ($status): $what")
