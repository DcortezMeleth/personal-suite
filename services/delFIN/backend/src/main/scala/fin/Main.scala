package fin

import cats.effect.*
import cats.syntax.semigroupk.*
import com.typesafe.config.ConfigFactory
import fin.api.*
import fin.repository.*
import fin.service.*
import org.http4s.ember.client.EmberClientBuilder
import suite.server.{Database, ErrorMessages, Server}

object Main extends IOApp.Simple:

  override def run: IO[Unit] =
    val config = ConfigFactory.load()

    Database.migrate(DelFIN, config) >>
      (for
        xa         <- Database.transactor(DelFIN, config)
        httpClient <- EmberClientBuilder.default[IO].build
      yield (xa, httpClient)).use { case (xa, httpClient) =>
        val accountRepo  = AccountRepository(xa)
        val categoryRepo = CategoryRepository(xa)
        val txRepo       = TransactionRepository(xa)
        val budgetRepo   = BudgetRepository(xa)
        val spendingRepo = SpendingRepository(xa)
        val investRepo   = InvestmentRepository(xa)
        val tagRepo      = TagRepository(xa)

        val txService       = TransactionService(txRepo, categoryRepo)
        val spendingService = SpendingService(spendingRepo)
        val investService   = InvestmentService(investRepo)
        val inflationSvc    = InflationService(httpClient, investRepo)

        val apiRoutes =
          AccountRoutes(accountRepo).routes                              <+>
          ImportRoutes(accountRepo, txService, investService).routes     <+>
          TransactionRoutes(txRepo, categoryRepo, tagRepo).routes        <+>
          CategoryRoutes(categoryRepo).routes                            <+>
          BudgetRoutes(budgetRepo).routes                                <+>
          SpendingRoutes(spendingService).routes                         <+>
          InvestmentRoutes(investRepo, investService, inflationSvc).routes <+>
          TagRoutes(tagRepo).routes                                       <+>
          AdminRoutes(txRepo).routes

        Server.serve(DelFIN, config, apiRoutes, ErrorMessages.English)
      }
