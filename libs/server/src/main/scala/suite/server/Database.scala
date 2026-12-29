package suite.server

import cats.effect.{IO, Resource}
import com.typesafe.config.Config
import doobie.hikari.HikariTransactor
import doobie.util.ExecutionContexts
import org.flywaydb.core.Flyway

/**
 * An app's connection pool and migrations, read from `<key>.database`.
 *
 * Every app owns a schema inside the one shared Postgres, and its own
 * migration location, so that two apps can never apply each other's
 * migrations or share a version counter: each gets its own
 * flyway_schema_history inside its own schema. Flyway creates the schema if it
 * is missing, so there is no manual setup step.
 */
object Database:

  final case class Settings(url: String, user: String, password: String, schema: String, poolSize: Int)

  object Settings:
    def from(app: AppName, config: Config): Settings =
      val db = config.getConfig(s"${app.key}.database")
      Settings(
        url      = db.getString("url"),
        user     = db.getString("user"),
        password = db.getString("password"),
        schema   = db.getString("schema"),
        poolSize = db.getInt("pool-size"))

  def transactor(app: AppName, config: Config): Resource[IO, HikariTransactor[IO]] =
    val s = Settings.from(app, config)
    for
      ec <- ExecutionContexts.fixedThreadPool[IO](s.poolSize)
      xa <- HikariTransactor.newHikariTransactor[IO](
              "org.postgresql.Driver",
              // The schema is applied to the connection rather than baked into
              // the configured URL, so that moving an app to a database of its
              // own is a one-setting change.
              withSchema(s.url, s.schema),
              s.user,
              s.password,
              ec
            )
    yield xa

  def withSchema(url: String, schema: String): String =
    val separator = if url.contains("?") then "&" else "?"
    s"$url${separator}currentSchema=$schema"

  /**
   * Applies the app's migrations. The location resolves because the app lists
   * //db/<name>:migrations among its library's resources, which puts the files
   * on the classpath under their repo-relative path. A location that does not
   * resolve is not an error to Flyway: it finds no migrations and leaves the
   * schema empty, so each app keeps a test that the first one is there.
   */
  def migrate(app: AppName, config: Config): IO[Unit] =
    val s = Settings.from(app, config)
    IO {
      Flyway
        .configure()
        .dataSource(s.url, s.user, s.password)
        .schemas(s.schema)
        .defaultSchema(s.schema)
        .locations(s"classpath:${app.migrations}")
        .load()
        .migrate()
    }.void
