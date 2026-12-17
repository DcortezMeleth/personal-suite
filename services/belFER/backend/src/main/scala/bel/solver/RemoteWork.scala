package bel.solver

import cats.effect.{IO, Ref, Resource}
import cats.syntax.traverse.*
import java.time.Instant
import java.util.UUID
import scala.concurrent.duration.*

/**
 * Searches run elsewhere, joining a race this server is running (ADR 0007).
 *
 * While a run is going it is *offered*: the `.fet` file, and a way to hand in
 * a finished week. A worker — the laptop, when it is around — asks for work,
 * *claims* the offer with some fresh seeds, runs FET on them itself, reports
 * how far it has got every few seconds, and posts whatever FET finishes with.
 * The server never calls a worker; every connection is the worker's.
 *
 * Kept in memory, like the runs themselves: a claim means nothing once the run
 * it belongs to is over, and a server restart ends both.
 */
object RemoteWork:

  /** A worker's view of a claim: everything it needs to search. */
  case class Work(claimId: UUID, activities: Int, seeds: List[String], fet: String)

  /** Who is helping with a run, for the generation screen. */
  case class Helper(worker: String, searches: Int, placed: Option[Int])

  /** What became of a week a worker handed in. */
  case class Verdict(accepted: Boolean, stop: Boolean)

  /**
   * A run open to help. `onResult` reads a week back and enters it in the race,
   * answering whether it won; `onProgress` feeds the run's progress number.
   */
  case class Offer(id: UUID, schoolId: UUID, fet: String, activities: Int,
                   onResult: (String, FetSeed, Long, String) => IO[Boolean],
                   onProgress: Int => IO[Unit])

  private case class Claim(id: UUID, offerId: UUID, worker: String, seeds: List[FetSeed],
                           lastSeen: Instant, placed: Option[Int])

  private case class State(offers: Map[UUID, Offer], claims: Map[UUID, Claim])

  /** A worker silent this long is no longer counted as helping. */
  val SilentAfter: FiniteDuration = 2.minutes

  /** How long a request for work waits for something to come up. */
  val LongPoll: FiniteDuration = 25.seconds

  /**
   * @param token what a worker must present; None switches helping off.
   * @param fetVersion this server's FET, which a worker must match.
   */
  def apply(token: Option[String], fetVersion: IO[String],
            longPoll: FiniteDuration = LongPoll): IO[RemoteWork] =
    for
      state   <- Ref[IO].of(State(Map.empty, Map.empty))
      // Asked once, on first use: FET may be slow to answer (a container
      // starting) and a server that never sees a worker should not pay for it.
      version <- fetVersion.attempt.memoize
    yield new RemoteWork(token.map(_.trim).filter(_.nonEmpty), version.rethrow, state, longPoll)

  /** Nobody can help: no token, so no worker can be let in. */
  val disabled: IO[RemoteWork] = apply(None, IO.pure(""))

class RemoteWork private (token: Option[String], fetVersion: IO[String],
                          state: Ref[IO, RemoteWork.State], longPoll: FiniteDuration):
  import RemoteWork.*

  def enabled: Boolean = token.isDefined

  /** Whether `presented` is the token, compared in constant time. */
  def admits(presented: String): Boolean =
    token.exists(t => java.security.MessageDigest.isEqual(t.getBytes("UTF-8"), presented.getBytes("UTF-8")))

  /**
   * Offer a run for as long as the resource is held. Releasing it withdraws
   * the offer and forgets its claims, so every worker on it is told to stop.
   */
  def offer(schoolId: UUID, fet: String, activities: Int,
            onResult: (String, FetSeed, Long, String) => IO[Boolean],
            onProgress: Int => IO[Unit]): Resource[IO, Unit] =
    if !enabled then Resource.unit
    else
      Resource.make(IO(UUID.randomUUID).flatMap { id =>
        state.update(s => s.copy(offers = s.offers + (id -> Offer(id, schoolId, fet, activities, onResult, onProgress))))
          .as(id)
      })(id => state.update(s => State(s.offers - id, s.claims.filterNot(_._2.offerId == id))))
        .map(_ => ())

  /**
   * Hand a worker something to do, waiting up to `LongPoll` for it.
   *
   * Left when the worker's FET is not the server's: two engines in one race
   * would make the result irreproducible, and RUNLOG treats the engine as part
   * of every result. Right(None) when nothing came up in time.
   */
  def claim(worker: String, searches: Int, version: String): IO[Either[String, Option[Work]]] =
    fetVersion.attempt.flatMap {
      case Left(error) => IO.pure(Left(s"Serwer nie zna swojej wersji FET: ${error.getMessage}"))
      case Right(ours) if ours != version.trim =>
        IO.pure(Left(s"Pomocnik ma FET $version, a serwer $ours — wersje muszą być te same"))
      case Right(_) =>
        def attempt(left: FiniteDuration): IO[Option[Work]] =
          state.get.map(_.offers.values.toList.sortBy(_.id.toString).headOption).flatMap {
            case Some(open) => take(open, worker, searches.max(1).min(16)).map(Some(_))
            case None if left <= Duration.Zero => IO.pure(None)
            case None => IO.sleep(500.millis) *> attempt(left - 500.millis)
          }
        attempt(longPoll).map(Right(_))
    }

  private def take(open: Offer, worker: String, searches: Int): IO[Work] =
    for
      seeds <- List.fill(searches)(FetSeed.random).sequence
      id    <- IO(UUID.randomUUID)
      now   <- IO(Instant.now)
      _     <- state.update(s => s.copy(claims = s.claims + (id -> Claim(id, open.id, worker, seeds, now, None))))
    yield Work(id, open.activities, seeds.map(_.text), open.fet)

  /**
   * A heartbeat with the worker's furthest point. Answers whether to stop,
   * which is also the answer for a claim the server no longer knows.
   */
  def progress(claimId: UUID, placed: Option[Int]): IO[Boolean] =
    IO(Instant.now).flatMap { now =>
      state.modify { s =>
        s.claims.get(claimId).flatMap(c => s.offers.get(c.offerId).map(c -> _)) match
          case None => (s, None)
          case Some((c, open)) =>
            val seen = c.copy(lastSeen = now, placed = placed.orElse(c.placed))
            (s.copy(claims = s.claims + (claimId -> seen)), Some(open))
      }
    }.flatMap {
      case None       => IO.pure(true)
      case Some(open) => placed.fold(IO.unit)(open.onProgress).as(false)
    }

  /**
   * A week a worker's FET finished with. Read back and checked like any local
   * one; only a seed the claim was handed is accepted, so nothing can be
   * entered that the server did not send out.
   */
  def result(claimId: UUID, seed: String, millis: Long, timetable: String): IO[Verdict] =
    state.get.map(s => s.claims.get(claimId).flatMap(c => s.offers.get(c.offerId).map(c -> _))).flatMap {
      case None => IO.pure(Verdict(accepted = false, stop = true))
      case Some((c, open)) =>
        FetSeed.parse(seed).filter(c.seeds.contains) match
          case None => IO.raiseError(IllegalArgumentException("To ziarno nie zostało wydane temu pomocnikowi"))
          case Some(dice) =>
            open.onResult(c.worker, dice, millis, timetable).flatMap { won =>
              state.get.map(s => Verdict(won, stop = won || !s.offers.contains(open.id)))
            }
    }

  /** Workers on a school's open run that have been heard from lately. */
  def helpers(schoolId: UUID): IO[List[Helper]] =
    IO(Instant.now).flatMap { now =>
      state.get.map { s =>
        val open = s.offers.values.filter(_.schoolId == schoolId).map(_.id).toSet
        s.claims.values.toList
          .filter(c => open(c.offerId) &&
            c.lastSeen.isAfter(now.minusMillis(SilentAfter.toMillis)))
          .sortBy(_.worker)
          .map(c => Helper(c.worker, c.seeds.size, c.placed))
      }
    }
