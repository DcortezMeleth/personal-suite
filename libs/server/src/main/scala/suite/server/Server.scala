package suite.server

import cats.effect.IO
import com.comcast.ip4s.{Host, Port}
import com.typesafe.config.Config
import org.http4s.HttpRoutes
import org.http4s.ember.server.EmberServerBuilder
import org.http4s.server.Router
import org.typelevel.log4cats.slf4j.Slf4jLogger

/**
 * The HTTP server every app runs: `/health` at the root, the app's routes
 * under `/api`, the JSON error handler, host and port from `<key>.server`.
 */
object Server:

  def serve(app: AppName, config: Config, api: HttpRoutes[IO], messages: ErrorMessages): IO[Nothing] =
    val settings = config.getConfig(s"${app.key}.server")
    val host = settings.getString("host")
    val port = settings.getInt("port")
    for
      h <- IO.fromOption(Host.fromString(host))(IllegalArgumentException(s"${app.key}.server.host is not a host: $host"))
      p <- IO.fromOption(Port.fromInt(port))(IllegalArgumentException(s"${app.key}.server.port is not a port: $port"))
      never <- EmberServerBuilder
        .default[IO]
        .withHost(h)
        .withPort(p)
        .withErrorHandler(ApiError.handler(Slf4jLogger.getLoggerFromName[IO](s"${app.key}.api"), messages))
        .withHttpApp(Router("/" -> HealthRoutes(app), "/api" -> api).orNotFound)
        .build
        .useForever
    yield never
