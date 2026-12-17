package bel.solver

import cats.effect.{IO, Ref}
import cats.effect.unsafe.implicits.global
import org.scalatest.funsuite.AnyFunSuite
import java.util.UUID
import scala.concurrent.duration.*

/**
 * The bookkeeping between a run offered for help and the workers that claim
 * it (ADR 0007). FET is not involved: what has to hold is who is let in, what
 * they are handed, and that a run's end reaches every worker on it.
 */
class RemoteWorkSpec extends AnyFunSuite:

  private val school = UUID.randomUUID

  private def work(token: Option[String] = Some("sekret")) =
    RemoteWork(token, IO.pure("7.12.1"), longPoll = 200.millis)

  private case class Offered(open: cats.effect.Resource[IO, Unit],
                             results: Ref[IO, List[(String, FetSeed, String)]],
                             progress: Ref[IO, List[Int]])

  /** An offer that records what reaches it, and wins with whatever it is sent. */
  private def offered(remote: RemoteWork): IO[Offered] =
    for
      results  <- Ref[IO].of(List.empty[(String, FetSeed, String)])
      progress <- Ref[IO].of(List.empty[Int])
      open = remote.offer(school, "<fet/>", 1331,
               onResult = (who, seed, _, xml) => results.update((who, seed, xml) :: _).as(true),
               onProgress = n => progress.update(n :: _))
    yield Offered(open, results, progress)

  test("only the configured token is let in, and with none set nobody is"):
    val on = work().unsafeRunSync()
    assert(on.enabled && on.admits("sekret") && !on.admits("sekret2") && !on.admits(""))
    val off = work(None).unsafeRunSync()
    assert(!off.enabled && !off.admits(""))

  test("a worker with another FET is refused"):
    val answer = work().flatMap(_.claim("laptop", 6, "7.11.0")).unsafeRunSync()
    assert(answer.left.exists(_.contains("7.11.0")))

  test("with no run open, asking for work comes back empty after the long poll"):
    assert(work().flatMap(_.claim("laptop", 6, "7.12.1")).unsafeRunSync() == Right(None))

  test("a claim hands out the file and as many distinct seeds as were asked for"):
    val job = (for
      remote <- work()
      o   <- offered(remote)
      got <- o.open.use(_ => remote.claim("laptop", 6, "7.12.1"))
    yield got).unsafeRunSync()
    val w = job.toOption.flatten.get
    assert(w.fet == "<fet/>" && w.activities == 1331)
    assert(w.seeds.size == 6 && w.seeds.distinct.size == 6 && w.seeds.forall(FetSeed.parse(_).isDefined))

  test("progress reaches the run and the worker is listed as helping, until the run ends"):
    val (stopWhileOpen, helping, stopAfter, seen) = (for
      remote <- work()
      o <- offered(remote)
      during <- o.open.use { _ =>
                  for
                    w    <- remote.claim("laptop", 6, "7.12.1").map(_.toOption.flatten.get)
                    stop <- remote.progress(w.claimId, Some(432))
                    who  <- remote.helpers(school)
                  yield (w, stop, who)
                }
      after <- remote.progress(during._1.claimId, Some(500))
      seen  <- o.progress.get
    yield (during._2, during._3, after, seen)).unsafeRunSync()
    assert(!stopWhileOpen)
    assert(helping == List(RemoteWork.Helper("laptop", 6, Some(432))))
    assert(stopAfter, "a claim on a run that has ended is told to stop")
    assert(seen == List(432), "progress after the end goes nowhere")

  test("a finished week is entered under the worker's name; a seed it was not given is refused"):
    val (verdict, entered, refused) = (for
      remote <- work()
      o <- offered(remote)
      out <- o.open.use { _ =>
               for
                 w <- remote.claim("laptop", 2, "7.12.1").map(_.toOption.flatten.get)
                 v <- remote.result(w.claimId, w.seeds.head, 1000, "<activities/>")
                 r <- remote.result(w.claimId, "1,2,3,4,5,6", 1000, "<activities/>").attempt
               yield (v, r)
             }
      entered <- o.results.get
    yield (out._1, entered, out._2)).unsafeRunSync()
    assert(verdict == RemoteWork.Verdict(accepted = true, stop = true))
    assert(entered.map(e => (e._1, e._3)) == List(("laptop", "<activities/>")))
    assert(refused.isLeft)

  test("an unknown claim is told to stop rather than refused"):
    val remote = work().unsafeRunSync()
    assert(remote.progress(UUID.randomUUID, None).unsafeRunSync())
    assert(remote.result(UUID.randomUUID, "1,2,3,4,5,6", 1, "").unsafeRunSync() ==
      RemoteWork.Verdict(accepted = false, stop = true))
