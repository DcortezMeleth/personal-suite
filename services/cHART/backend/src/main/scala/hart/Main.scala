package hart

import cats.effect.{IO, IOApp}
import cats.syntax.semigroupk.*
import com.typesafe.config.ConfigFactory
import hart.api.{GarminRoutes, StatusRoutes}
import hart.garmin.{GarminClient, GarminConfig, GarminStatus}
import hart.repository.AppStateRepository
import org.http4s.ember.client.EmberClientBuilder
import suite.server.{Database, ErrorMessages, Server}

object Main extends IOApp.Simple:

  override def run: IO[Unit] =
    val config = ConfigFactory.load()
    val garminConfig = GarminConfig.from(config)

    Database.migrate(CHART, config) >>
      (for
        xa         <- Database.transactor(CHART, config)
        httpClient <- EmberClientBuilder.default[IO].build
        garmin     <- GarminClient.create(garminConfig, httpClient).toResource
      yield (xa, garmin)).use { case (xa, garmin) =>
        val appState = AppStateRepository(xa)

        val apiRoutes =
          StatusRoutes(appState.createdAt).routes <+>
          GarminRoutes(GarminStatus.of(garminConfig, garmin)).routes

        Server.serve(CHART, config, apiRoutes, ErrorMessages.Polish)
      }
