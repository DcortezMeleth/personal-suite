package bel.solver

/**
 * What FET made of a file, read from the logs it leaves and how it ended.
 *
 * The exit code alone is not enough: fet-cl ends with zero when it finishes,
 * when its time runs out and when the search finds the week impossible. It says
 * which in `logs/result.txt`. The logs alone are not enough either: a FET that
 * hangs or crashes after writing them looks like a good run.
 *
 * Nor does FET mind an element it does not know: it skips it and mentions the
 * count in `logs/file_open.log`, so a rule written under a name this FET
 * dropped would be lost without a word.
 *
 * @param loaded whether the logs show that FET took the whole file. Apart from
 *   how the search ended: a FET that hung or crashed half way had loaded it
 * @param leftOut what FET skipped in the file. Apart from the ending too: it
 *   searches the rest all the same, and may then refuse it for its own reason
 * @param exitCode what fet-cl ended with; none when it had to be killed
 * @param placed the most activities it had placed at any one time
 * @param afterSeconds when in the search it first reached that many
 * @param said FET's own words: why it refused, or what it was stuck on
 */
case class FetVerdict(ending: FetVerdict.Ending, loaded: Boolean, leftOut: Option[String],
                      placed: Int, total: Int, afterSeconds: Option[Int], said: Option[String],
                      exitCode: Option[Int]):
  import FetVerdict.Ending.*

  /** Everything wrong with the run, in the order it happened. */
  def failures: List[String] =
    val search = ending match
      case NotLoaded  => Some("FET cannot read the file")
      case Impossible => Some("FET calls the timetable impossible")
      case Unknown    => Some("FET did not run to an end")
      // Out of time is fine as long as the search had started placing.
      case OutOfTime  => Option.when(placed == 0)("FET placed nothing before its time ran out")
      case Complete   => None
    val process = exitCode match
      case None => Some("FET did not stop at its time limit, so it was killed")
      // A refusal has its own exit code, and says more than the number does.
      case Some(code) if code != 0 && ending != NotLoaded && ending != Impossible =>
        Some(s"FET ended with exit code $code")
      case _ => None
    leftOut.map(_ => "FET read the file but left part of it out").toList ++ search ++ process

  def ok: Boolean = failures.isEmpty

object FetVerdict:

  enum Ending:
    /** FET could not read the file. */
    case NotLoaded
    /** No week can keep what the file asks for. */
    case Impossible
    case OutOfTime
    case Complete
    /** FET never said: it crashed, was stopped, or did not start. */
    case Unknown

  /** The files of FET's `logs` directory; empty where FET did not write one. */
  case class Logs(result: String = "", fileOpen: String = "", errors: String = "",
                  maxPlaced: String = "", difficult: String = "")

  private val Reached = """At time (\d+) h (\d+) m (\d+) s, FET reached (\d+) activities placed""".r
  private val Added = """(?m)^Added (\d+) activities""".r
  private val Unrecognized = """(?m)^Warning: .*unrecognized fields.*$""".r
  private val Stuck = """(?m)^(?:No: \d+, )?Id: .+$""".r

  /**
   * @param total how many activities the file asks FET to place
   * @param exitCode what fet-cl ended with; none when it had to be killed
   */
  def apply(logs: Logs, total: Int, exitCode: Option[Int]): FetVerdict =
    val best = Reached.findAllMatchIn(logs.maxPlaced)
      .map(m => (m.group(4).toInt, m.group(1).toInt * 3600 + m.group(2).toInt * 60 + m.group(3).toInt))
      .toList.maxByOption(_._1)
    val complaint = Some(withoutDialogs(logs.errors)).filter(_.nonEmpty)
    // Where the search stopped. When FET calls the week impossible this is
    // the activity it could not place at all.
    val stuck = Stuck.findFirstIn(logs.difficult)

    def says(line: String) = logs.result.linesIterator.exists(_.trim.startsWith(line))
    val (ending, said) =
      if says("Cannot read input file") then (Ending.NotLoaded, complaint)
      else if says("Cannot compute internal structure") || says("Cannot precompute") then
        (Ending.Impossible, complaint)
      else if says("Impossible") then (Ending.Impossible, stuck)
      else if says("Generation successful") then (Ending.Complete, None)
      else if says("Time exceeded") then (Ending.OutOfTime, stuck)
      else (Ending.Unknown, complaint)
    val skipped = Unrecognized.findFirstIn(logs.fileOpen)
    // Of a file it could not read FET has taken few activities or none, which
    // is no news.
    val missing = Added.findFirstMatchIn(logs.fileOpen).map(_.group(1).toInt)
      .filter(_ != total && ending != Ending.NotLoaded)
      .map(n => s"FET read $n activities of the $total in the file")
    val leftOut = Option(List(skipped, missing).flatten.mkString("\n")).filter(_.nonEmpty)
    val loaded = leftOut.isEmpty && (ending match
      case Ending.NotLoaded => false
      // FET searches only once it has the whole file.
      case Ending.Unknown => says("Starting timetable generation") || best.isDefined
      case _              => true)
    // A finished week has everything placed, whatever became of the progress log.
    val placed = if ending == Ending.Complete then total else best.fold(0)(_._1)
    FetVerdict(ending, loaded, leftOut, placed, total, best.filter(_._1 == placed).map(_._2), said, exitCode)

  private val Dialog =
    """(?:Title:|Button \d+ text:|Default button:|Escape button:|Pressing default button).*""".r

  /** FET's messages without the dialogs it would have shown them in. */
  private def withoutDialogs(errors: String): String =
    errors.stripPrefix("\uFEFF").linesIterator
      .filterNot(Dialog.matches)
      .map(_.stripPrefix("Message: "))
      .mkString("\n").replaceAll("\n{3,}", "\n\n").trim
