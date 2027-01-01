package hart.garmin

import com.typesafe.config.Config
import java.time.LocalDate
import org.http4s.Uri
import scala.util.Try

/** When the key expires, as the owner wrote it down. */
enum KeyExpiry:
  case On(date: LocalDate)
  case Missing
  /** Not a date. What was written is not kept: it might be the key itself. */
  case Unreadable

/** @param apiKey none when cHART is not connected to Garmin */
final case class GarminConfig(apiKey: Option[Secret], expiry: KeyExpiry, baseUrl: Uri)

object GarminConfig:

  def from(config: Config): GarminConfig =
    val garmin = config.getConfig(s"${hart.CHART.key}.garmin")
    def setting(name: String): Option[String] = Option(garmin.getString(name).trim).filter(_.nonEmpty)
    GarminConfig(
      apiKey  = setting("api-key").map(Secret(_)),
      // A typo here must not keep the whole app from starting.
      expiry  = setting("api-key-expires").fold(KeyExpiry.Missing)(text =>
        Try(LocalDate.parse(text)).fold(_ => KeyExpiry.Unreadable, KeyExpiry.On(_))),
      baseUrl = Uri.unsafeFromString(garmin.getString("base-url")))
