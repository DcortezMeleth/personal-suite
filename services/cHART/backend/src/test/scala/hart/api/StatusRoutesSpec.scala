package hart.api

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.circe.Json
import java.time.Instant
import org.http4s.{Method, Request, Status}
import org.http4s.circe.CirceEntityDecoder.*
import org.http4s.implicits.*
import org.scalatest.funsuite.AnyFunSuite

class StatusRoutesSpec extends AnyFunSuite:

  private val app =
    StatusRoutes(IO.pure(Instant.parse("2026-01-02T03:04:05Z"))).routes.orNotFound

  test("status names the app and says since when its database exists") {
    val response = app.run(Request[IO](Method.GET, uri"/status")).unsafeRunSync()
    assert(response.status == Status.Ok)
    assert(response.as[Json].unsafeRunSync() == Json.obj(
      "app"           -> Json.fromString("cHART"),
      "databaseSince" -> Json.fromString("2026-01-02T03:04:05Z")))
  }
