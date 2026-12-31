package hart.repository

import cats.effect.IO
import doobie.*
import doobie.implicits.*
import doobie.postgres.implicits.*
import java.time.Instant

/** The one row of `app_state`, which the first migration puts there. */
class AppStateRepository(xa: Transactor[IO]):

  def createdAt: IO[Instant] =
    sql"SELECT created_at FROM app_state".query[Instant].unique.transact(xa)
