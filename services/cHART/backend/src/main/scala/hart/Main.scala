package hart

import cats.effect.{IO, IOApp}
import cats.syntax.semigroupk.*
import com.typesafe.config.ConfigFactory
import hart.api.{StatusRoutes, TownRoutes, WeatherRoutes}
import hart.repository.{AppStateRepository, TownRepository}
import hart.weather.{OpenMeteo, WeatherService}
import org.http4s.ember.client.EmberClientBuilder
import org.typelevel.log4cats.slf4j.Slf4jLogger
import suite.server.{Database, ErrorMessages, Server}

object Main extends IOApp.Simple:

  override def run: IO[Unit] =
    val config = ConfigFactory.load()

    Database.migrate(CHART, config) >>
      (for
        xa         <- Database.transactor(CHART, config)
        httpClient <- EmberClientBuilder.default[IO].build
        towns       = TownRepository(xa)
        openMeteo   = OpenMeteo(httpClient, OpenMeteo.Urls.from(config), Slf4jLogger.getLoggerFromName[IO]("chart.weather"))
        weather    <- WeatherService.create(towns.find, openMeteo.forecast).toResource
      yield (xa, towns, openMeteo, weather)).use { case (xa, towns, openMeteo, weather) =>
        val appState = AppStateRepository(xa)

        val apiRoutes =
          StatusRoutes(appState.createdAt).routes <+>
          TownRoutes(towns, openMeteo.search).routes <+>
          WeatherRoutes(weather.current).routes

        Server.serve(CHART, config, apiRoutes, ErrorMessages.Polish)
      }
