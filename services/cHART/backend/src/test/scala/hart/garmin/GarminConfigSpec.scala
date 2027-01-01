package hart.garmin

import com.typesafe.config.ConfigFactory
import java.time.LocalDate
import org.scalatest.funsuite.AnyFunSuite

class GarminConfigSpec extends AnyFunSuite:

  private def read(key: String, expires: String): GarminConfig =
    GarminConfig.from(ConfigFactory.parseString(
      s"""chart.garmin { api-key = "$key", api-key-expires = "$expires", base-url = "https://garmin.example" }"""))

  test("an empty or blank key is no key") {
    assert(read("", "").apiKey.isEmpty)
    assert(read("  ", "").apiKey.isEmpty)
  }

  test("the key is taken without the spaces around it") {
    assert(read(" abc ", "").apiKey.map(_.reveal).contains("abc"))
  }

  test("the expiry date is read, missing, or unreadable, and never stops the app") {
    assert(read("abc", "2027-12-30").expiry == KeyExpiry.On(LocalDate.of(2027, 12, 30)))
    assert(read("abc", "").expiry == KeyExpiry.Missing)
    assert(read("abc", "30.12.2027").expiry == KeyExpiry.Unreadable)
  }

  test("a configuration prints without the key") {
    assert(!read("abcdef", "").toString.contains("abcdef"))
  }
