package hart

import cats.effect.{IO, IOApp}
import com.typesafe.config.ConfigFactory
import hart.api.StatusRoutes
import hart.repository.AppStateRepository
import suite.server.{Database, ErrorMessages, Server}

object Main extends IOApp.Simple:

  override def run: IO[Unit] =
    val config = ConfigFactory.load()

    Database.migrate(CHART, config) >>
      Database.transactor(CHART, config).use { xa =>
        val appState = AppStateRepository(xa)

        val apiRoutes = StatusRoutes(appState.createdAt).routes

        Server.serve(CHART, config, apiRoutes, ErrorMessages.English)
      }
