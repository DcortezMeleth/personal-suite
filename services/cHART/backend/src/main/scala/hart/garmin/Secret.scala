package hart.garmin

/**
 * A key or a token. It prints as dots, so that one caught up in a log line, an
 * exception or a case class's `toString` gives nothing away; `reveal` is the
 * only way to the value.
 */
final class Secret(value: String):
  def reveal: String = value
  override def toString: String = "•••"

object Secret:

  // What Garmin's keys and tokens look like, for one we do not hold ourselves:
  // an older token, or a part of the key.
  private val lookalikes = "GCDC_\\S*|eyJ[\\w.=-]*".r

  /** `text` without any of `secrets`, nor anything that looks like one. */
  def scrub(text: String, secrets: Seq[Secret]): String =
    val known = secrets.map(_.reveal).filter(_.nonEmpty).foldLeft(text)(_.replace(_, "•••"))
    lookalikes.replaceAllIn(known, "•••")
