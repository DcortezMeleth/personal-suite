package hart.weather

import java.time.{Instant, ZoneId}

/**
 * One hour. A value Open-Meteo left out is None.
 *
 * @param temperature   °C at the start of the hour
 * @param feelsLike     °C at the start of the hour
 * @param wind          km/h at the start of the hour
 * @param precipitation mm of rain or melted snow during the hour
 */
final case class ForecastHour(
  time: Instant,
  temperature: Option[Double],
  feelsLike: Option[Double],
  wind: Option[Double],
  precipitation: Option[Double],
)

/** Hours in order, and the zone in which the town counts its days. */
final case class Forecast(zone: ZoneId, hours: List[ForecastHour]):

  /** The hours of the town's today and tomorrow, as they are at `now`. */
  def todayAndTomorrow(now: Instant): List[ForecastHour] =
    val today = now.atZone(zone).toLocalDate
    hours.filter { hour =>
      val day = hour.time.atZone(zone).toLocalDate
      day == today || day == today.plusDays(1)
    }
