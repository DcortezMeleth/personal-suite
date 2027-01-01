package bel.solver

import bel.domain.*
import bel.importer.*
import cats.effect.*
import cats.syntax.foldable.*
import java.nio.file.{Files, Path}
import java.util.concurrent.TimeUnit
import scala.concurrent.duration.Duration
import scala.jdk.CollectionConverters.*
import scala.util.Using

/**
 * The anonymised sample sheet, through the real FET engine.
 *
 * No test runs FET (FetRunnerSpec has a shell stand-in), so an export FET
 * cannot load, or calls impossible, would otherwise be found by the planner.
 * This writes the file the app would export for the sample, gives it to FET
 * for a minute and says how far it got. It judges nothing about the week.
 *
 * Started by services/belFER/fet/check-sample.sh, which makes sure docker and
 * the FET image are there.
 */
object SampleCheck extends IOApp:

  /** Nothing here is served while the export is computed, so no warning about it. */
  override protected def runtimeConfig =
    super.runtimeConfig.copy(cpuStarvationCheckInitialDelay = Duration.Inf)

  private val usage =
    """usage: check-sample.sh [--limit=SECONDS] [--seed=a,b,c,d,e,f] [--keep]
      |
      |  --limit   how long FET may search, 60 by default
      |  --seed    FET's six random seeds, 1,2,3,4,5,6 by default
      |  --keep    keep the FET file and FET's output; kept anyway on failure""".stripMargin

  private case class Options(limit: Int = 60, seed: FetSeed = FetSeed(1, 2, 3, 4, 5, 6),
                             keep: Boolean = false)

  private def parse(args: List[String]): Option[Options] =
    args.foldLeft(Option(Options())) { (options, arg) =>
      options.flatMap(o => arg match
        case s"--limit=$n"   => n.toIntOption.filter(_ > 0).map(l => o.copy(limit = l))
        case s"--seed=$text" => FetSeed.parse(text).map(s => o.copy(seed = s))
        case "--keep"        => Some(o.copy(keep = true))
        case _               => None)
    }

  override def run(args: List[String]): IO[ExitCode] =
    parse(args).fold(IO.println(usage).as(ExitCode(2)))(check)

  // ── The school ────────────────────────────────────────────────────────────

  private val Sheet = "/services/belFER/testdata/arkusz/full-semester.xml"

  /**
   * What the sheet leaves out, as the school has it: its rooms as counted in
   * REQUIREMENTS §2, its limits as of RUNLOG R11. Without rooms the file
   * would hold no room rules, and the limits are the rules FET finds hardest.
   */
  val setup: ImportedSchool.Setup =
    val pe = RoomKind(ImportedSchool.id("kind", "pe"), "Sala gimnastyczna")
    val tuition = RoomKind(ImportedSchool.id("kind", "tuition"), IndividualTuition.RoomKindName)
    def rooms(prefix: String, count: Int, wholeClass: Boolean, kinds: RoomKind*) =
      (1 to count).toList.map(i =>
        Room(ImportedSchool.id("room", prefix, i), s"$prefix$i", None, wholeClass, kinds.toList))
    ImportedSchool.Setup(
      settings = SchedulingSettings(
        maxConsecutiveTeacherGaps = 1, defaultTeacherMaxWorkingDays = 5, defaultTeacherMaxLessonsPerDay = 8,
        Optimisation(maxTeacherGapsPerDay = Some(1), maxTeacherGapsPerWeek = Some(2), maxClassDaySpread = Some(3))),
      slotsPerDay = 8,
      rooms = rooms("S", 25, wholeClass = true) ++ rooms("M", 3, wholeClass = false) ++
        rooms("WF", 6, wholeClass = true, pe) ++ rooms("NI", 6, wholeClass = false, tuition),
      kindOfRoom = name => Option.when(name.trim.equalsIgnoreCase("wychowanie fizyczne"))(pe))

  /** The sample's first semester, the stretch the importer's tests read. */
  def school(sheet: Array[Byte]): Either[String, SchoolSnapshot] =
    ArkuszParser.parse(sheet).map(doc =>
      ImportedSchool(ArkuszMapper.map(doc, ArkuszMapper.WeekRange(1, 19)), setup))

  // ── The run ───────────────────────────────────────────────────────────────

  private def check(options: Options): IO[ExitCode] =
    for
      bytes    <- IO.blocking(Using.resource(getClass.getResourceAsStream(Sheet))(_.readAllBytes()))
      snapshot <- IO.fromEither(school(bytes).left.map(RuntimeException(_)))
      written  =  FetExport(snapshot, setup.rooms)
      dir      <- workspace
      _        <- IO.blocking(Files.writeString(dir.resolve("school.fet"), written.xml))
      _        <- IO.println(s"Sample sheet: ${snapshot.classes.size} classes, ${written.activities} " +
                    s"activities. FET searches for at most ${options.limit} s.")
      finish   <- search(dir, options)
      logs     <- readLogs(dir.resolve("out").resolve("logs"))
      verdict  =  FetVerdict(logs, written.activities, finish.exitCode)
      _        <- report(verdict, finish.output, options.limit).traverse_(IO.println)
      _        <- if verdict.ok && !options.keep then delete(dir)
                  else IO.println(s"Files:      $dir")
    yield if verdict.ok then ExitCode.Success else ExitCode.Error

  /** Under the home directory, which docker on a laptop shares (FetRunner.Config). */
  private def workspace: IO[Path] = IO.blocking {
    val root = Path.of(System.getProperty("user.home"), ".belfer", "fet")
    Files.createDirectories(root)
    Files.createTempDirectory(root, "check-")
  }

  private def delete(dir: Path): IO[Unit] = IO.blocking(
    Using.resource(Files.walk(dir))(
      _.sorted(java.util.Comparator.reverseOrder()).forEach(Files.delete(_))))

  /**
   * @param exitCode none when FET had to be killed
   * @param output what was printed, which is docker's complaint if FET never started
   */
  private case class Finish(exitCode: Option[Int], output: String)

  /**
   * FET keeps the time itself, and says "Time exceeded" when it is up. The
   * clock here is for a FET that stopped answering, which its own limit does
   * not end.
   */
  private def search(dir: Path, options: Options): IO[Finish] = IO.blocking {
    val name = s"belfer-fet-${dir.getFileName}"
    // As whoever owns the directory: on Linux the output would otherwise be root's.
    val user = s"${Files.getAttribute(dir, "unix:uid")}:${Files.getAttribute(dir, "unix:gid")}"
    val log = dir.resolve("fet-cl.log")
    val command = List("docker", "run", "--rm", "--name", name, "--user", user, "-v", s"$dir:/data",
      "belfer-fet:local", "--inputfile=/data/school.fet", "--outputdir=/data/out",
      s"--timelimitseconds=${options.limit}") ++ options.seed.args
    val process = ProcessBuilder(command.asJava).redirectErrorStream(true).redirectOutput(log.toFile).start()
    val ended = process.waitFor(options.limit + 60L, TimeUnit.SECONDS)
    if !ended then
      ProcessBuilder("docker", "kill", name).start().waitFor(30, TimeUnit.SECONDS)
      process.destroyForcibly()
    Finish(Option.when(ended)(process.exitValue()), Files.readString(log))
  }

  private def readLogs(dir: Path): IO[FetVerdict.Logs] = IO.blocking {
    def read(name: String) =
      val file = dir.resolve(name)
      if Files.exists(file) then Files.readString(file) else ""
    FetVerdict.Logs(read("result.txt"), read("file_open.log"), read("errors.txt"),
      read("max_placed_activities.txt"), read("difficult_activities.txt"))
  }

  /** More than this of FET's complaint repeats itself; the rest is in the files. */
  private val MostSaid = 2000

  private[solver] def report(v: FetVerdict, output: String, limit: Int): List[String] =
    import FetVerdict.Ending.*
    val loaded = v.ending match
      case NotLoaded                => "no"
      case _ if v.leftOut.isDefined => "only in part"
      case _ if v.loaded            => "yes"
      case _                        => "not known"
    val result = v.failures match
      case Nil if v.ending == Complete => "OK: FET placed every activity"
      case Nil      => s"OK: still placing when the $limit s ran out"
      case failures => failures.mkString("FAILED: ", "; ", "")
    def block(title: String, text: String) =
      Option.when(text.trim.nonEmpty)(s"$title:\n${text.trim.take(MostSaid).indent(2).stripTrailing}")
    // What was printed matters only when the logs do not explain the failure.
    val unexplained = v.ending == Unknown || (v.exitCode != Some(0) && (v.ending == Complete || v.ending == OutOfTime))
    List(
      s"Loaded:     $loaded",
      s"Placed:     ${v.placed} of ${v.total}" +
        v.afterSeconds.fold("")(s => s" (reached after $s s)")) ++
      v.leftOut.flatMap(block("Left out", _)) ++
      v.said.flatMap(s =>
        if v.ending == OutOfTime then Some(s"Stuck on:   $s") else block("FET says", s)) ++
      Option.when(unexplained)(output).flatMap(block("Printed", _)) ++
      List(s"Result:     $result")
