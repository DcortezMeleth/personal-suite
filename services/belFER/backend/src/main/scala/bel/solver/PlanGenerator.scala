package bel.solver

import bel.domain.*
import bel.repository.{PlanRepository, SnapshotLoader}
import cats.effect.{Deferred, IO, Ref, Resource}
import cats.syntax.foldable.*
import cats.syntax.parallel.*
import java.util.UUID

/**
 * Laying out a week, from the school's data to a saved plan.
 *
 * This was only ever reachable from the command line, which made generation
 * something the planner needed a terminal for — the gap between a program that
 * works and one somebody can use. It is the same sequence either way: write
 * the school out, let FET search, read the answer back, hold it against our
 * own rules, and keep it only if it passes.
 *
 * Synchronous for now, which is a decision with a shelf life. ADR 0004 put
 * FET at two seconds for a school this size; measured on the real twenty-five
 * classes it was thirty-five seconds once and a hundred and fifteen the next
 * time, same input, same fifteen rules satisfied. That is still a request a
 * person can wait out, and the progress reporting and early stop REQUIREMENTS
 * §2.11 designed around a budget of hours would have little to report — but
 * it is not two seconds, and the spread says the number is not stable.
 *
 * Asking FET to *optimise* rather than merely satisfy is what will end this:
 * fewer teacher windows, evener days, all paid for in search time. Everything
 * here returns a value rather than printing one and the timeout is already
 * configuration, so when that day comes what changes is the caller, not this.
 */
object PlanGenerator:

  /**
   * Each placement with what its lesson is (REPLAN.md §3), so the plan can
   * still be read after the ids it names are gone.
   */
  def described(snapshot: SchoolSnapshot, placements: List[Placement]): List[Placement] =
    val describe = LessonDescription.describer(snapshot)
    placements.map(p => p.copy(lesson = describe(p)))

  /**
   * Describes what older plans left undescribed, wherever their ids still
   * find a lesson. Run at start-up, so a plan saved before descriptions
   * existed gets one before the next arkusz import erases what it pointed at.
   */
  def describeOlderPlans(schoolIds: List[UUID], loader: SnapshotLoader,
                         plans: PlanRepository): IO[Int] =
    schoolIds.foldLeftM(0) { (done, schoolId) =>
      plans.undescribed(schoolId).flatMap {
        case Nil  => IO.pure(done)
        case rows =>
          loader.loadWithRooms(schoolId).flatMap {
            case None                => IO.pure(done)
            case Some((snapshot, _)) =>
              val describe = LessonDescription.describer(snapshot)
              plans.describe(rows.flatMap((id, p) => describe(p).map(id -> _))).map(done + _)
          }
      }
    }

  /**
   * How strongly a re-plan asks each lesson to stay where it was (REPLAN.md
   * §4, RUNLOG R14). 95–97 finished in under 40 s moving only what had to
   * move and a few more; 98 and above wedged, and so did 80 and below — a
   * weak hint is worse than none. 95 for the margin from the cliff.
   */
  val KeepWeight: Double = 95

  /** What was asked for: a fresh week, or the week from a version, changed as little as it can be. */
  enum Request:
    case Fresh
    case Replan(basePlanId: UUID)

  /** What came of asking. */
  enum Result:
    case NoSchool
    /**
     * FET answered, and the answer breaks a rule or leaves lessons unplaced.
     * Reported, never saved: a week nobody has held against the rules is not
     * a timetable, and one that fails them is not the school's.
     */
    case Rejected(report: PlanCheck.Report, placed: Int, unplaced: Int, millis: Long)
    case Saved(plan: Plan, report: PlanCheck.Report, placed: Int, millis: Long)
    /**
     * Called off by the person who started it.
     *
     * No plan comes of this, and that is not a shortcoming being worked
     * around. FET builds a week by placing activities one at a time, so what
     * it has when interrupted is a partial assignment — a few hundred of a
     * thousand lessons — and a timetable missing half its lessons is not a
     * worse timetable, it is not one. What is worth keeping is its account of
     * where it got stuck, which is the thing a person stopping a run actually
     * wants to know.
     */
    case Stopped(diagnosis: Option[FetRunner.Diagnosis], millis: Long)

  /**
   * Run several searches at once and keep whichever gets there first.
   *
   * Over any search at all rather than over FET specifically, because what is
   * worth pinning down here is the race — that the first good week wins, that
   * the losers are cancelled, that one broken search does not sink the rest,
   * that a hopeless school still reports the attempt which got furthest — and
   * none of that should need FET installed to check.
   *
   * The first sound and complete week completes the deferred, which wins the
   * race and cancels everything still going; cancelling a search unwinds its
   * hold on its process, which kills it.
   */
  /**
   * Entrants from elsewhere (ADR 0007), joined for as long as the race lasts.
   * Given how to enter a finished week — answering whether it won — and how
   * to report progress.
   */
  type Joiner = (FetRunner.Outcome => IO[Boolean], FetRunner.Progress => IO[Unit]) => Resource[IO, Unit]

  val nobodyJoins: Joiner = (_, _) => Resource.unit

  /** What a plan found by this server's own searches records as where. */
  val ThisServer = "serwer"

  def race(workers: Int, control: FetRunner.Control,
           search: FetRunner.Control => IO[FetRunner.Outcome],
           join: Joiner = nobodyJoins): IO[FetRunner.Outcome] =
    val many = workers.max(1)
    for
      // Each search keeps its own high-water mark; the screen wants the best
      // of them, and it must not go backwards because one worker happened to
      // report after another that was further along.
      best  <- Ref[IO].of(0)
      own   <- Ref[IO].of(0)
      also  <- Ref[IO].of(List.empty[FetRunner.Outcome])
      broke <- Ref[IO].of(List.empty[Throwable])
      won   <- Deferred[IO, FetRunner.Outcome]
      watch  = (p: FetRunner.Progress) =>
                 best.modify(was => if p.placed > was then (p.placed, true) else (was, false))
                   .flatMap(IO.whenA(_)(control.onProgress(p)))
      // Every entrant, local or remote, ends the same way: a sound,
      // complete week wins if nothing has won yet; anything else is kept
      // as a candidate for the report.
      enter  = (o: FetRunner.Outcome) =>
                 if o.report.sound && o.result.complete then won.complete(o)
                 else also.update(o :: _).as(false)
      // One search failing is not the generation failing: others are still
      // going, and what broke is usually local to the process — a container
      // that would not start, a workspace that could not be written. The
      // failure is kept for the one case where it is the answer, which is
      // every search failing.
      // The local searches also keep a mark of their own, so the server's
      // part can be told apart from a helper's that is further along.
      mine   = (p: FetRunner.Progress) =>
                 own.modify(was => if p.placed > was then (p.placed, true) else (was, false))
                   .flatMap(IO.whenA(_)(control.onOwnProgress(p.placed))) *> watch(p)
      one    = search(control.copy(onProgress = mine)).attempt.flatMap {
                 case Right(o)    => enter(o).void
                 case Left(error) => broke.update(error :: _)
               }
      // Whichever happens first: somebody wins, or the local searches all
      // give up. Remote entrants are help, never the run itself: when the
      // server's own searches are over, so is the race.
      ended <- join(enter, watch).use(_ =>
                 List.fill(many)(one).parSequence_.race(won.get))
      // The last search to finish can be the winner, and then both sides of
      // the race are done at once and either may be reported first — so a
      // finished field still asks whether somebody won before falling back.
      out   <- ended match
                 case Right(winner) => IO.pure(winner)
                 case Left(_)       => won.tryGet.flatMap(_.fold(bestOfTheRest(also, broke))(IO.pure))
    yield out

  /**
   * What to report when no search produced a usable week.
   *
   * The one that placed the most got furthest before sticking, so its account
   * of what defeated it is the least speculative. A stopped search outranks
   * the rest regardless: somebody asked for that and is waiting to be told
   * about it, not about a sibling that happened to fail differently.
   */
  private def bestOfTheRest(also: Ref[IO, List[FetRunner.Outcome]],
                            broke: Ref[IO, List[Throwable]]): IO[FetRunner.Outcome] =
    for
      all     <- also.get
      errors  <- broke.get
      stopped  = all.filter(_.stopped)
      pick     = (if stopped.nonEmpty then stopped else all)
                   .maxByOption(o => o.diagnosis.map(_.placed).getOrElse(o.result.placed.size))
      // Every search failed, so the failure is the answer after all.
      outcome <- IO.fromOption(pick)(errors.headOption.getOrElse(
                   RuntimeException("Żadne z układań nie zwróciło wyniku")))
    yield outcome

/** A re-plan's base version, and how FET is asked to keep it. */
case class Replanning(base: Plan, keep: FetExport.Keep)

class PlanGenerator(loader: SnapshotLoader, plans: PlanRepository, fet: FetRunner.Config,
                    remote: Option[RemoteWork] = None):

  import PlanGenerator.{Request, Result}

  def generate(schoolId: UUID, request: Request = Request.Fresh,
               control: FetRunner.Control = FetRunner.Control()): IO[Result] =
    loader.loadWithRooms(schoolId).flatMap {
      case None                    => IO.pure(Result.NoSchool)
      case Some((snapshot, rooms)) =>
        request match
          case Request.Fresh => generateFrom(schoolId, snapshot, rooms, control)
          case Request.Replan(baseId) =>
            plans.find(baseId).flatMap {
              case Some(base) if base.schoolId == schoolId =>
                plans.placements(baseId).flatMap { placed =>
                  val replan = Replanning(base, FetExport.Keep(placed, PlanGenerator.KeepWeight))
                  generateFrom(schoolId, snapshot, rooms, control, Some(replan))
                }
              case _ => IO.raiseError(IllegalArgumentException("Nie ma takiej wersji planu"))
            }
    }

  /**
   * The same, for a caller that has already shaped the school.
   *
   * The command line can narrow to the first few classes or pair hours up
   * before laying anything out; it hands in what it narrowed rather than
   * having it loaded again underneath, which would silently ignore the flags.
   */
  def generateFrom(schoolId: UUID, snapshot: SchoolSnapshot, rooms: List[Room],
                   control: FetRunner.Control = FetRunner.Control(),
                   replan: Option[Replanning] = None): IO[Result] =
    for
      outcome <- race(schoolId, snapshot, rooms, control, replan.map(_.keep))
      result  <- keepIfSound(schoolId, snapshot, rooms, outcome, replan.map(_.base))
    yield result

  /**
   * Search the same week several times over, on different dice, and keep
   * whichever gets there first.
   *
   * This is the only way to spend more than one core on one timetable: FET's
   * generation is single-threaded and takes no flag for cores or memory. It
   * is also worth far more than the cores it costs, because a randomised
   * backtracking search has a heavy-tailed runtime — the seed decides the
   * order activities are tried in, and so decides whether this particular
   * week is three seconds of work or fifteen hours of thrashing. Racing
   * several cuts the bad tail off instead of dividing the average.
   *
   * The first sound and complete week wins and the rest are cancelled, which
   * unwinds their hold on their processes and kills them. If none wins, the
   * fallback is the one that got furthest, so a school that cannot be laid
   * out at all still reports the best account of why.
   */
  private def race(schoolId: UUID, snapshot: SchoolSnapshot, rooms: List[Room],
                   control: FetRunner.Control,
                   keep: Option[FetExport.Keep]): IO[FetRunner.Outcome] =
    PlanGenerator.race(fet.workers, control, c =>
      FetRunner(snapshot, rooms, fet, control = c, keep = keep), joiner(schoolId, snapshot, rooms, keep))

  /**
   * The run offered to remote workers (ADR 0007), if any are let in. The file
   * they are sent is written once here, and their answers are read back
   * against this same export — FET names activities by number, and only the
   * export that numbered them knows what the numbers mean.
   */
  private def joiner(schoolId: UUID, snapshot: SchoolSnapshot, rooms: List[Room],
                     keep: Option[FetExport.Keep]): PlanGenerator.Joiner =
    remote.filter(_.enabled).fold(PlanGenerator.nobodyJoins) { work => (enter, watch) =>
      val written = FetExport(snapshot, rooms, keep)
      work.offer(schoolId, written.xml, written.activities,
        onResult = (worker, seed, millis, timetable) =>
          IO(FetRunner.judge(snapshot, rooms, written,
              FetRunner.Searched(Some(timetable), millis, seed, stopped = false, diagnosis = None)))
            .flatMap(o => enter(o.copy(by = Some(worker)))),
        onProgress = placed => watch(FetRunner.Progress(placed, written.activities)))
    }

  private def keepIfSound(schoolId: UUID, snapshot: SchoolSnapshot, rooms: List[Room],
                          outcome: FetRunner.Outcome, base: Option[Plan]): IO[Result] =
    val placed = outcome.result.placed.size
    if outcome.stopped then
      IO.pure(Result.Stopped(outcome.diagnosis, outcome.millis))
    else if !outcome.report.sound || !outcome.result.complete then
      IO.pure(Result.Rejected(outcome.report, placed, outcome.result.unplaced, outcome.millis))
    else
      for
        today <- IO(java.time.LocalDate.now)
        saved <- plans.save(schoolId, NewPlan(
                   name = base.fold(s"FET $today")(b => s"Zmiana planu z „${b.name}”"),
                   basedOn = base.map(_.id),
                   madeBy = "fet",
                   madeOn = Some(outcome.by.getOrElse(PlanGenerator.ThisServer)),
                   tookMillis = Some(outcome.millis.toInt),
                   rulesKept = Some(outcome.report.kept),
                   rulesTotal = Some(outcome.report.rules.size),
                   // So this exact week can be had again, and so that two
                   // settings can be compared from the same dice.
                   randomSeed = Some(outcome.seed.text),
                   placements = PlanGenerator.described(snapshot,
                                  FetRunner.placements(outcome.result, rooms))))
        // The planner pressed generate, so the new week is the one they want
        // to look at. The old one stays in the list to go back to.
        _ <- plans.makeCurrent(schoolId, saved.id)
      yield Result.Saved(saved, outcome.report, placed, outcome.millis)
