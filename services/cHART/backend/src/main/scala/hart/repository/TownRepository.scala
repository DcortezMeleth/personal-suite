package hart.repository

import cats.effect.IO
import doobie.*
import doobie.implicits.*
import hart.weather.{Coordinates, Town}

/** The town chosen for the weather: one or none. */
trait TownRepository:
  def find: IO[Option[Town]]
  def save(town: Town): IO[Unit]
  def clear: IO[Unit]

object TownRepository:

  def apply(xa: Transactor[IO]): TownRepository = new TownRepository:

    def find: IO[Option[Town]] =
      sql"SELECT name, region, country, latitude, longitude FROM weather_town"
        .query[(String, Option[String], Option[String], BigDecimal, BigDecimal)]
        .option
        .transact(xa)
        .map(_.flatMap { (name, region, country, latitude, longitude) =>
          Coordinates.rounded(latitude, longitude).map(Town(name, region, country, _))
        })

    def save(town: Town): IO[Unit] =
      sql"""INSERT INTO weather_town (name, region, country, latitude, longitude)
            VALUES (${town.name}, ${town.region}, ${town.country},
                    ${town.coordinates.latitude}, ${town.coordinates.longitude})
            ON CONFLICT (only_row) DO UPDATE SET
              name = EXCLUDED.name, region = EXCLUDED.region, country = EXCLUDED.country,
              latitude = EXCLUDED.latitude, longitude = EXCLUDED.longitude"""
        .update.run.transact(xa).void

    def clear: IO[Unit] =
      sql"DELETE FROM weather_town".update.run.transact(xa).void
