package bel.domain

/** The bits of Polish grammar the app's messages need. */
object Polish:

  /**
   * Polish counts three ways: "1 lekcja", "2–4 lekcje" (and 22–24, 32–34 …),
   * "5 lekcji" (and 12–14, which look like the second case and are not).
   * Gives the word only; the caller puts the number where the sentence wants it.
   */
  def plural(n: Int, one: String, few: String, many: String): String =
    if n == 1 then one
    else if Set(2, 3, 4)(n % 10) && !Set(12, 13, 14)(n % 100) then few
    else many
