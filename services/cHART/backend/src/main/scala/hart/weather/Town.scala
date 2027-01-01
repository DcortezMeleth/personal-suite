package hart.weather

import io.circe.{Decoder, DecodingFailure, Encoder}
import io.circe.generic.semiauto.{deriveDecoder, deriveEncoder}
import scala.math.BigDecimal.RoundingMode

/**
 * A place rounded to one decimal, about 11 km north to south. There is no way
 * to make an exact one, so none can be stored or sent (REQUIREMENTS §5.3).
 */
final class Coordinates private (val latitude: BigDecimal, val longitude: BigDecimal):

  override def equals(other: Any): Boolean = other match
    case that: Coordinates => latitude == that.latitude && longitude == that.longitude
    case _                 => false

  override def hashCode: Int = (latitude, longitude).hashCode

  /** Without the numbers, so that they cannot end up in a log. */
  override def toString: String = "Coordinates(…)"

object Coordinates:

  /** None when there is no such place on Earth. */
  def rounded(latitude: BigDecimal, longitude: BigDecimal): Option[Coordinates] =
    Option.when(latitude.abs <= 90 && longitude.abs <= 180)(
      Coordinates(oneDecimal(latitude), oneDecimal(longitude)))

  private def oneDecimal(degrees: BigDecimal): BigDecimal =
    degrees.setScale(1, RoundingMode.HALF_UP)

  given Encoder[Coordinates] =
    Encoder.forProduct2("latitude", "longitude")(c => (c.latitude, c.longitude))

  given Decoder[Coordinates] = Decoder.instance { c =>
    for
      latitude  <- c.get[BigDecimal]("latitude")
      longitude <- c.get[BigDecimal]("longitude")
      place     <- rounded(latitude, longitude).toRight(DecodingFailure("Nie ma takiego miejsca na Ziemi", c.history))
    yield place
  }

/** A town as the owner picks it; region and country tell namesakes apart. */
final case class Town(name: String, region: Option[String], country: Option[String], coordinates: Coordinates)

object Town:
  given Encoder[Town] = deriveEncoder
  given Decoder[Town] = deriveDecoder[Town].ensure(_.name.trim.nonEmpty, "Miejscowość musi mieć nazwę")
