package hart.db

import org.scalatest.funsuite.AnyFunSuite

// Checks Bazel wiring rather than logic, because the failure is silent: Flyway
// treats a missing location as "no migrations" and the server starts against
// an empty schema.
class ClasspathWiringSpec extends AnyFunSuite:

  test("migrations are on the classpath at the location Flyway is configured to read") {
    val first = s"/${hart.CHART.migrations}/V1__initial_schema.sql"
    assert(
      Option(getClass.getResourceAsStream(first)).map(_.close()).isDefined,
      "//db/cHART:migrations is not reaching the classpath"
    )
  }
