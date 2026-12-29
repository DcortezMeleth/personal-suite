package fin.db

import org.scalatest.funsuite.AnyFunSuite

// Checks Bazel wiring rather than logic. It exists because the failure it
// catches is silent: Flyway treats a missing location as "no migrations" and
// starts the server against an empty schema.
class ClasspathWiringSpec extends AnyFunSuite:

  test("migrations are on the classpath at the location Flyway is configured to read") {
    assert(
      Option(getClass.getResourceAsStream(s"/${fin.DelFIN.migrations}/V1__initial_schema.sql"))
        .map(_.close()).isDefined,
      "//db/delFIN:migrations is not reaching the classpath — Flyway would " +
        "silently find no migrations and leave the database empty"
    )
  }
