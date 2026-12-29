package suite.server

/**
 * Which app of the suite this is, and everything derived from its name.
 *
 * docs/CONVENTIONS.md derives an app's config root, database schema and
 * migration directory from its name, so the app states only the name and the
 * rest follows the same way every time. `belFER` reads its settings under
 * `belfer { … }`, keeps its tables in schema `belfer` and its migrations in
 * `db/belFER/migrations`.
 */
final case class AppName(name: String):

  /** Lower case: the config root, the default schema, the env prefix's stem. */
  val key: String = name.toLowerCase

  /** Where //db/<name>:migrations puts the app's migrations on the classpath. */
  val migrations: String = s"db/$name/migrations"
