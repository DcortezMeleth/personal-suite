package suite.server

import com.typesafe.config.ConfigFactory
import org.scalatest.funsuite.AnyFunSuite

class DatabaseSpec extends AnyFunSuite:

  test("adds the schema to a url that has no query string") {
    assert(
      Database.withSchema("jdbc:postgresql://localhost:5432/delfin", "belfer") ==
        "jdbc:postgresql://localhost:5432/delfin?currentSchema=belfer"
    )
  }

  test("appends to a url that already carries parameters, rather than replacing them") {
    assert(
      Database.withSchema("jdbc:postgresql://db:5432/belfer?ssl=true", "public") ==
        "jdbc:postgresql://db:5432/belfer?ssl=true&currentSchema=public"
    )
  }

  test("an app's settings are read from under its own key, and nobody else's") {
    val config = ConfigFactory.parseString(
      """belfer.database { url = "jdbc:postgresql://a/x", user = u, password = p, schema = belfer, pool-size = 3 }
        |delfin.database { url = "jdbc:postgresql://b/y", user = v, password = q, schema = delfin, pool-size = 9 }
        |""".stripMargin)
    assert(Database.Settings.from(AppName("belFER"), config) ==
      Database.Settings("jdbc:postgresql://a/x", "u", "p", "belfer", 3))
  }

  test("names derive the way CONVENTIONS.md says") {
    val app = AppName("belFER")
    assert(app.key == "belfer")
    assert(app.migrations == "db/belFER/migrations")
  }
