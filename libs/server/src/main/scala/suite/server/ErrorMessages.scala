package suite.server

/**
 * What a person reads when a request fails outside any route. The app chooses
 * the language: belFER answers in Polish, delFIN in English.
 */
final case class ErrorMessages(
  tooLarge: Option[Long] => String,
  unreadable: String,
  duplicate: String,
  missingReference: String,
  valueRefused: String,
  databaseError: String,
  serverError: String,
)

object ErrorMessages:

  val Polish: ErrorMessages = ErrorMessages(
    tooLarge         = _.fold("Plik jest za duży")(limit => s"Plik jest za duży (najwyżej ${limit / 1024 / 1024} MB)"),
    unreadable       = "Nie udało się odczytać żądania",
    duplicate        = "Taki wpis już istnieje",
    missingReference = "Odwołanie do czegoś, czego nie ma albo co jest wciąż w użyciu",
    valueRefused     = "Wartość spoza dozwolonego zakresu",
    databaseError    = "Błąd bazy danych — szczegóły są w logu serwera",
    serverError      = "Błąd serwera — szczegóły są w logu serwera",
  )

  val English: ErrorMessages = ErrorMessages(
    tooLarge         = _.fold("The file is too large")(limit => s"The file is too large (at most ${limit / 1024 / 1024} MB)"),
    unreadable       = "The request could not be read",
    duplicate        = "That entry already exists",
    missingReference = "Refers to something that does not exist or is still in use",
    valueRefused     = "A value is outside the allowed range",
    databaseError    = "Database error — details are in the server log",
    serverError      = "Server error — details are in the server log",
  )
