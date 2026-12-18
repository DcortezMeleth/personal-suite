package bel.domain

import io.circe.generic.semiauto.*
import io.circe.{Decoder, Encoder}
import java.util.UUID

enum Severity:
  /** The plan cannot exist as the data stands. */
  case Blocking
  /** It can, but something looks wrong and is worth a second look. */
  case Warning

object Severity:
  given Encoder[Severity] = Encoder[String].contramap(_.toString)
  given Decoder[Severity] = Decoder[String].emap(s =>
    scala.util.Try(valueOf(s)).toEither.left.map(_.getMessage))

/**
 * @param entityId the class, teacher or unit the finding is about, so a screen
 *   can show it beside the row it concerns rather than only on a page of its
 *   own. A list of problems somewhere else is a list someone has to remember
 *   to go and read.
 */
case class Finding(
  severity: Severity,
  subject: String,
  message: String,
  entityId: Option[UUID] = None
)

object Finding:
  given Encoder[Finding] = deriveEncoder
  given Decoder[Finding] = deriveDecoder

/** Everything the checks need, gathered once. */
case class SchoolSnapshot(
  settings: SchedulingSettings,
  slotsPerDay: Int,
  teachingDays: Int,
  classes: List[SchoolClass],
  teachers: List[Teacher],
  subjects: List[Subject],
  lessonLines: List[LessonLine],
  crossClassUnits: List[CrossClassUnit],
  /** One student taught alone — hours that book a teacher like any other. */
  individualPlans: List[IndividualPlan] = Nil,
  teacherSubjects: Map[UUID, Set[UUID]],
  /**
   * How many of a class attend each optional subject, by (class, subject).
   *
   * What makes the week legal rather than merely tidy. A subject only part of
   * a class attends leaves the rest free for that hour, and a pupil left free
   * mid-day has a window the school does not allow. Told these counts, the
   * solver sees the pupils who are not in the lesson and keeps its own no-gaps
   * promise to them; told nothing, it has to be ordered to put the lesson at
   * the end of the day, which is stricter than the school is and was what made
   * this school's week impossible. See ADR 0006.
   */
  optionalAttendance: Map[(UUID, UUID), Int] = Map.empty,
  roomsOfKind: Map[UUID, Int],
  totalRooms: Int,
  homeroomSubjectCode: String = "zaj. z wych."
)

/**
 * What the data says before anyone tries to schedule it.
 *
 * The expensive failure is a solver run that spends an hour proving something
 * impossible, so anything that can be decided by counting is decided here. The
 * severity says which: blocking means no arrangement of these hours can work,
 * warning means it can but something reads oddly.
 */
object Validation:

  def run(s: SchoolSnapshot): List[Finding] =
    val capacity = s.slotsPerDay * s.teachingDays
    classCapacity(s, capacity) ++
      halfCapacity(s, capacity) ++
      edgeOfDay(s) ++
      roomCapacity(s, capacity) ++
      specialistRooms(s, capacity) ++
      blocksAcrossDays(s) ++
      groupBalance(s) ++
      sharedTeacherSplits(s) ++
      teacherLoad(s, capacity) ++
      // Overtime past pensum is not reported: the school says it is ordinary
      // rather than remarkable, and the teacher load table on the same page
      // already shows the figure for anyone who wants it.
      teacherSubjects(s) ++
      homeroomHour(s) ++
      crossClassBalance(s) ++
      individualPupils(s)

  /**
   * The blocking findings that rule out any week, so generation is refused
   * rather than left to search for an hour.
   *
   * Not every blocking finding: an individual pupil with no kind or half yet
   * is blocking because the week will be wrong for them, but FET still lays
   * one out (they are planned as on-site meanwhile), and the planner may want
   * to see it before deciding.
   */
  def ruleOutAnyWeek(s: SchoolSnapshot): List[Finding] =
    val incomplete = individualPupils(s).toSet
    run(s).filter(f => f.severity == Severity.Blocking && !incomplete.contains(f))

  // ── Classes ───────────────────────────────────────────────────────────────

  private def classCapacity(s: SchoolSnapshot, capacity: Int): List[Finding] =
    s.classes.flatMap { cls =>
      val own = ClassAllocation.occupiedHours(s.lessonLines.filter(_.classId == cls.id))
      val cross = s.crossClassUnits.filter(_.classIds.contains(cls.id)).map(_.hours).sum
      val total = own + cross
      if total > capacity then
        Some(Finding(Severity.Blocking, cls.name,
          s"$total godz. tygodniowo, a w planie mieści się $capacity — nie da się ułożyć",
          Some(cls.id)))
      else if total == capacity then
        Some(Finding(Severity.Warning, cls.name,
          s"$total godz. wypełnia cały tydzień co do godziny — brak miejsca na jakikolwiek ruch",
          Some(cls.id)))
      else None
    }

  /**
   * The same sum again, but for each half of a class on its own.
   *
   * The check above counts a class's week as its whole-class hours plus one
   * half's, which is right while the halves have the same number of hours —
   * they sit in the same slots, so one of them stands for both. When they do
   * not, the longer half is in school for hours the sum never counted, and a
   * class can pass the first check while one of its halves has a forty-four
   * hour week in a building that is open for forty.
   *
   * We did not have this, and found out by handing the school to a program
   * that did: FET refused the file in seconds over exactly this sum. Worth
   * keeping for its own sake — it costs nothing and it is the difference
   * between a clear answer now and a search that fails later for reasons that
   * take an afternoon to attribute.
   */
  private def halfCapacity(s: SchoolSnapshot, capacity: Int): List[Finding] =
    s.classes.flatMap { cls =>
      val mine = s.lessonLines.filter(_.classId == cls.id)
      val whole = mine.filter(_.audience == LessonAudience.WHOLE_CLASS).map(_.hours).sum
      val cross = s.crossClassUnits.filter(_.classIds.contains(cls.id)).map(_.hours).sum
      List(LessonAudience.GROUP_1, LessonAudience.GROUP_2).flatMap { half =>
        val own = mine.filter(_.audience == half).map(_.hours).sum
        val total = whole + cross + own
        val label = if half == LessonAudience.GROUP_1 then "1" else "2"
        Option.when(total > capacity)(Finding(Severity.Blocking, cls.name,
          s"grupa $label ma $total godz. tygodniowo, a w planie mieści się $capacity " +
            s"— nie da się ułożyć",
          Some(cls.id)))
      }
    }

  /**
   * Lessons that have to open or close the day, counted per class.
   *
   * An optional subject nobody has entered attendance for is sent to FET as
   * "first or last" (RULES S2), and a day has only two such places, so a week
   * has `2 × days` of them. Past that no week exists. Well before it the
   * search gets slow: in December 2026 the first-to-third years, at one or two
   * such lessons each, were planned in under five minutes, and the same school
   * with four or five in each fourth-year class (ZRZU marked optional) had not
   * finished after an hour. The thresholds are that observation, not a proof.
   *
   * Counted per half, as FET checks the rule per subgroup: a half-class
   * optional line binds only its own half. The class is reported at its worse
   * half.
   */
  private def edgeOfDay(s: SchoolSnapshot): List[Finding] =
    val optional = s.subjects.filter(_.optional).map(x => x.id -> x.name).toMap
    def known(classId: UUID, subjectId: UUID) =
      s.optionalAttendance.get((classId, subjectId)).exists(_ > 0)
    val places = 2 * s.teachingDays
    s.classes.flatMap { cls =>
      val lines = s.lessonLines.filter(l =>
        l.classId == cls.id && optional.contains(l.subjectId) && !known(cls.id, l.subjectId))
      // As FetExport words it: one rule for the whole unit, dropped only when
      // every class in it has its attendance entered.
      val units = s.crossClassUnits.filter(u =>
        u.classIds.contains(cls.id) && optional.contains(u.subjectId) &&
          !u.classIds.forall(known(_, u.subjectId)))
      def count(half: LessonAudience) =
        lines.filter(l => l.audience == LessonAudience.WHOLE_CLASS || l.audience == half)
          .map(_.blocks.size).sum + units.map(_.blocks.size).sum
      val worst = List(LessonAudience.GROUP_1, LessonAudience.GROUP_2).map(count).max
      val bySubject =
        (lines.map(l => l.subjectId -> l.blocks.size) ++ units.map(u => u.subjectId -> u.blocks.size))
          .groupMapReduce(_._1)(_._2)(_ + _).toList
          .map((id, n) => s"${optional(id)} $n").sorted.mkString(", ")
      val what = s"${lessons(worst)} być pierwszą albo ostatnią lekcją dnia ($bySubject)"
      if worst > places then
        Some(Finding(Severity.Blocking, cls.name,
          s"$what, a w tygodniu jest tylko $places takich miejsc — nie da się ułożyć",
          Some(cls.id)))
      else if worst >= places - 1 then
        Some(Finding(Severity.Warning, cls.name,
          s"$what — to prawie wszystkie początki i końce dni w tygodniu. " +
            "Plan może okazać się niewykonalny",
          Some(cls.id)))
      else if worst >= EdgeOfDaySlow then
        Some(Finding(Severity.Warning, cls.name,
          s"$what. Przy tylu takich lekcjach generowanie może trwać bardzo długo " +
            "albo nie skończyć się wcale",
          Some(cls.id)))
      else None
    }

  /** "1 lekcja musi", "4 lekcje muszą", "5 lekcji musi" — Polish counts three ways. */
  private def lessons(n: Int): String =
    s"$n ${Polish.plural(n, "lekcja musi", "lekcje muszą", "lekcji musi")}"

  /** From this many first-or-last lessons a class is reported; see edgeOfDay. */
  val EdgeOfDaySlow = 4

  /**
   * Two lessons cannot share a room, so the week has only so much room-time in
   * it. Counting that is instant; discovering it by search costs a run.
   *
   * A slot where a class is split needs two rooms, not one — which is why this
   * counts lines rather than the class's occupied hours.
   */
  private def roomCapacity(s: SchoolSnapshot, capacity: Int): List[Finding] =
    val needed =
      s.lessonLines.map(_.hours).sum +
        // Each group of a unit is taught somewhere of its own, simultaneously.
        s.crossClassUnits.map(u => u.hours * u.groups.size).sum
    val available = s.totalRooms * capacity
    if s.totalRooms == 0 then
      List(Finding(Severity.Blocking, "Sale",
        "Nie wpisano żadnej sali — arkusz ich nie zawiera, trzeba je dodać ręcznie"))
    else if needed > available then
      List(Finding(Severity.Blocking, "Sale",
        s"$needed godzin lekcyjnych wymaga sali, a ${s.totalRooms} sal daje tylko " +
          s"$available miejsc w tygodniu"))
    else Nil

  /**
   * At most one block of a subject per day, so a subject needing more blocks
   * than there are teaching days cannot be placed however much room there is.
   *
   * Counted across every line of the subject, not per line. Base and extension
   * hours are one subject and compete for the same days, and the import makes
   * every hour its own block — so a class with five base and two extension
   * hours of maths arrives as seven blocks wanting seven days, while no single
   * line looks wrong. That is the shape this check exists to catch.
   */
  /**
   * A specialist room is only so many hours of the week.
   *
   * The sports hall has three sections, so it offers three lessons an hour and
   * a hundred and twenty in a week however cleverly they are arranged. Asking
   * for a hundred and thirty-eight is not a hard scheduling problem, it is an
   * impossible one, and counting says so before anything is searched.
   *
   * This went unnoticed because nothing required the hall at all: the room
   * kind existed, the three sections carried it, and no subject asked for it —
   * so PE was timetabled into ordinary classrooms and the arithmetic never
   * came up. A requirement nobody states cannot be broken.
   */
  private def specialistRooms(s: SchoolSnapshot, capacity: Int): List[Finding] =
    val kinds = s.subjects.flatMap(x => x.requiredRoomKind.map(_ -> x)).groupBy(_._1)
    kinds.toList.sortBy(_._1.name).flatMap { (kind, subjects) =>
      val wanted = subjects.map(_._2.id).toSet
      val lineHours = s.lessonLines.filter(l => wanted.contains(l.subjectId)).map(_.hours).sum
      // Every group of a unit needs a room of its own, at the same hour.
      val unitHours = s.crossClassUnits.filter(u => wanted.contains(u.subjectId))
        .map(u => u.hours * u.groups.size).sum
      val needed = lineHours + unitHours
      val have = s.roomsOfKind.getOrElse(kind.id, 0)
      val offered = have * capacity

      if have == 0 && needed > 0 then
        Some(Finding(Severity.Blocking, kind.name,
          s"$needed godz. wymaga tej pracowni, a nie ma ani jednej takiej sali"))
      else if needed > offered then
        Some(Finding(Severity.Blocking, kind.name,
          s"$needed godz. wymaga tej pracowni, a $have sal daje najwyżej $offered godz. " +
            "tygodniowo — nie da się ułożyć"))
      else None
    }

  private def blocksAcrossDays(s: SchoolSnapshot): List[Finding] =
    val names = s.subjects.map(x => x.id -> x.name).toMap
    val classNames = s.classes.map(c => c.id -> c.name).toMap
    s.lessonLines
      .groupBy(l => (l.classId, l.subjectId, l.audience))
      .toList
      .sortBy((key, _) => (classNames.getOrElse(key._1, ""), names.getOrElse(key._2, "")))
      .flatMap { case ((classId, subjectId, audience), lines) =>
        val blocks = lines.map(_.blocks.size).sum
        if blocks > s.teachingDays then
          val half = audience match
            case LessonAudience.WHOLE_CLASS => ""
            case LessonAudience.GROUP_1     => " (grupa 1)"
            case LessonAudience.GROUP_2     => " (grupa 2)"
          Some(Finding(Severity.Blocking, classNames.getOrElse(classId, "?"),
            s"${names.getOrElse(subjectId, "?")}$half: $blocks bloków, a dni nauki jest " +
              s"${s.teachingDays} — najwyżej jeden blok dziennie. Połącz godziny w bloki " +
              "dwugodzinne.",
            Some(classId)))
        else None
      }

  /** Both halves must be busy at once, so their hours have to match. */
  private def groupBalance(s: SchoolSnapshot): List[Finding] =
    val names = s.subjects.map(x => x.id -> x.name).toMap
    s.classes.flatMap { cls =>
      ClassAllocation
        .problems(s.lessonLines.filter(_.classId == cls.id), names)
        .map(p => Finding(if p.blocking then Severity.Blocking else Severity.Warning,
          cls.name, p.message, Some(cls.id)))
    }

  /**
   * A split whose two halves are taught by the same person.
   *
   * They cannot be taught at once, so the other half of the class is not in
   * school for them. That is schedulable — the lesson goes at an end of the
   * day so the other half comes in later or leaves earlier — but it is worth
   * saying out loud, because it is not what the school wants and it is easy to
   * create by accident when assigning teachers.
   */
  /**
   * Split subjects whose two groups fall to one teacher — and whether that
   * actually costs the class anything.
   *
   * One person cannot teach both halves at once, so each such hour occupies a
   * slot in which only half the class is present. On its own that is not a
   * problem: another split subject pairs against it, one half doing maths
   * while the other does English, then swapped the next hour. Only the
   * residue with nothing to pair against forces half a class to arrive later
   * or leave earlier.
   *
   * The warning used to state the forcing as a certainty for every such
   * subject, which read as "all of these will be pushed to the edges of the
   * day" and alarmed the planner it was written for. It is reported now only
   * when there is a residue, and says how many hours it is.
   */
  private def sharedTeacherSplits(s: SchoolSnapshot): List[Finding] =
    val names = s.subjects.map(x => x.id -> x.name).toMap
    s.classes.flatMap { cls =>
      val mine = s.lessonLines.filter(_.classId == cls.id)
      val stranded = ClassAllocation.unpairableHours(mine)

      val shared = mine
        .filter(_.audience != LessonAudience.WHOLE_CLASS)
        .groupBy(_.subjectId)
        .toList
        .filter { (_, lines) =>
          val first = lines.filter(_.audience == LessonAudience.GROUP_1).flatMap(_.teacherId).toSet
          val second = lines.filter(_.audience == LessonAudience.GROUP_2).flatMap(_.teacherId).toSet
          first.intersect(second).nonEmpty
        }
        .map((subjectId, _) => names.getOrElse(subjectId, "?"))
        .sorted

      // One line per class listing its subjects. The school's own arkusz has
      // nearly a hundred of these; a line each would bury everything else on
      // the page, and beside a class row the list is what is useful anyway.
      if shared.isEmpty || stranded == 0 then None
      else
        Some(Finding(Severity.Warning, cls.name,
          s"${shared.mkString(", ")}: obie grupy prowadzi ta sama osoba. " +
            s"$stranded godz. z tego nie ma się z czym złożyć w parę, " +
            "więc tyle razy pół oddziału przyjdzie później albo wyjdzie wcześniej " +
            "(resztę da się ułożyć parami z innym dzielonym przedmiotem)",
          Some(cls.id)))
    }

  // ── Teachers ──────────────────────────────────────────────────────────────

  /**
   * A unit's hours count once for a teacher however many of its groups they
   * lead. Every group runs at the same time, so leading two is not twice the
   * work — it is impossible, which `crossClassBalance` reports separately.
   */
  private def crossClassHours(s: SchoolSnapshot, teacherId: UUID): Int =
    s.crossClassUnits.filter(_.groups.exists(_.teacherId.contains(teacherId))).map(_.hours).sum

  /** Everything a teacher stands in front of a class for. */
  /**
   * Everything a teacher is booked for.
   *
   * Public because the report shows this figure and must show the same one:
   * it used to compute its own, which left out the hours spent supporting
   * somebody else's lesson and so understated exactly the teachers whose load
   * is hardest to see.
   */
  def teacherHours(s: SchoolSnapshot, teacherId: UUID): Int =
    s.lessonLines.filter(_.teacherId.contains(teacherId)).map(_.hours).sum +
      // Supporting a lesson is time spent teaching it, so it counts against
      // pensum the same way the load ceiling already counts it.
      s.lessonLines.filter(_.supportTeacherId.contains(teacherId)).map(_.hours).sum +
      crossClassHours(s, teacherId)

  private def teacherLoad(s: SchoolSnapshot, capacity: Int): List[Finding] =
    s.teachers.flatMap { teacher =>
      val total = teacherHours(s, teacher.id)
      val name = s"${teacher.lastName} ${teacher.firstName}"

      // Counted as distinct slots rather than summed lengths: two blocks that
      // overlap — Monday 1-4 and Monday 3-6 — describe six blocked slots, not
      // eight, and summing them invents a shortage that is not there.
      val blocked = teacher.unavailability
        .flatMap(b => (b.fromPosition to b.toPosition).map(b.dayOfWeek -> _))
        .distinct
        .size
      val available = capacity - blocked
      val maxDays = teacher.maxWorkingDays.getOrElse(s.settings.defaultTeacherMaxWorkingDays)
      val maxPerDay = teacher.maxLessonsPerDay.getOrElse(s.settings.defaultTeacherMaxLessonsPerDay)
      val byLimits = maxDays * maxPerDay

      // Blocked hours and the per-teacher limits both reduce what can be
      // scheduled; whichever bites first is the real ceiling.
      val ceiling = math.min(available, byLimits)

      if total > ceiling then
        Some(Finding(Severity.Blocking, name,
          s"$total godz. przydziału, a zmieścić się może najwyżej $ceiling " +
            s"(dostępność $available, limity $byLimits)", Some(teacher.id)))
      else None
    }

  /**
   * Teaching above pensum is nadgodziny, which is normal and paid — so it is
   * one line saying how many, not a line per teacher. Thirty-eight identical
   * warnings would bury the two that need acting on, and the figures are in
   * the teacher table underneath anyway.
   */
  private def teacherSubjects(s: SchoolSnapshot): List[Finding] =
    val subjectNames = s.subjects.map(x => x.id -> x.name).toMap
    val teacherNames = s.teachers.map(t => t.id -> s"${t.lastName} ${t.firstName}").toMap
    s.lessonLines
      .flatMap(line => line.teacherId.map(_ -> line.subjectId))
      .distinct
      .flatMap { (teacherId, subjectId) =>
        val teaches = s.teacherSubjects.getOrElse(teacherId, Set.empty)
        if teaches.nonEmpty && !teaches.contains(subjectId) then
          Some(Finding(Severity.Warning, teacherNames.getOrElse(teacherId, "?"),
            s"przydzielono ${subjectNames.getOrElse(subjectId, "?")}, " +
              "a przedmiot nie jest wpisany jako uczony", Some(teacherId)))
        else None
      }

  // ── Classes and their wychowawca ──────────────────────────────────────────

  private def homeroomHour(s: SchoolSnapshot): List[Finding] =
    val homeroomSubject = s.subjects.find(_.code == s.homeroomSubjectCode)
    s.classes.flatMap { cls =>
      val missing =
        if cls.homeroomTeacherId.isEmpty then
          List(Finding(Severity.Warning, cls.name, "brak wychowawcy", Some(cls.id)))
        else Nil

      // Godzina wychowawcza is the wychowawca's hour by definition; anyone else
      // taking it means one of the two is wrong. Three cases, said apart: taught
      // by someone else, taught by nobody, and no wychowawca at all (above).
      // Nobody used to pass, because an absent teacher differs from nobody.
      val wrongTeacher = (homeroomSubject, cls.homeroomTeacherId) match
        case (Some(subject), Some(wychowawca)) =>
          // One line per class however many of its hours are mis-assigned:
          // the same sentence twice says nothing the first did not.
          val hours = s.lessonLines.filter(l => l.classId == cls.id && l.subjectId == subject.id)
          val someoneElse = Option.when(hours.exists(_.teacherId.exists(_ != wychowawca)))(
            Finding(Severity.Warning, cls.name,
              s"${subject.name} prowadzi ktoś inny niż wychowawca", Some(cls.id)))
          val nobody = Option.when(hours.exists(_.teacherId.isEmpty))(
            Finding(Severity.Warning, cls.name,
              s"${subject.name} nie ma przypisanego nauczyciela — powinien je prowadzić wychowawca",
              Some(cls.id)))
          someoneElse.toList ++ nobody
        case _ => Nil

      missing ++ wrongTeacher
    }

  // ── Cross-class lessons ───────────────────────────────────────────────────

  private def crossClassBalance(s: SchoolSnapshot): List[Finding] =
    s.crossClassUnits.flatMap { unit =>
      val tooManyGroups = unit.requiredRoomKindId
        .flatMap(s.roomsOfKind.get)
        .filter(_ < unit.groups.size)
        .map(available => Finding(Severity.Blocking, unit.name,
          s"${unit.groups.size} grup, a sal tego typu ${available} — " +
            "wszystkie odbywają się jednocześnie", Some(unit.id)))

      // Every group of a unit runs at once, so one teacher cannot hold two of
      // them. Nothing downstream would notice: the solver would place the unit
      // happily and the teacher would be in two rooms at the same time.
      val doubleBooked = unit.groups
        .flatMap(_.teacherId)
        .groupBy(identity)
        .collect { case (teacherId, repeats) if repeats.sizeIs > 1 => teacherId }
        .toList
      val sameTeacherTwice =
        if doubleBooked.nonEmpty then
          Some(Finding(Severity.Blocking, unit.name,
            s"${doubleBooked.size} nauczycieli prowadzi po kilka grup tego zespołu, " +
              "a wszystkie odbywają się jednocześnie", Some(unit.id)))
        else None

      val unassigned = unit.groups.count(_.teacherId.isEmpty)
      val noTeacher =
        if unassigned > 0 then
          Some(Finding(Severity.Warning, unit.name, s"$unassigned grup bez nauczyciela", Some(unit.id)))
        else None

      tooManyGroups.toList ++ sameTeacherTwice.toList ++ noTeacher.toList
    }


  // ── Individual pupils (RULES S9) ──────────────────────────────────────────

  /**
   * What the planner still has to say about each individual pupil: the kind,
   * and for a mixed pupil whose class has lessons in halves, which half. The
   * arkusz carries neither. Until the kind is set the pupil is planned as
   * on-site, which never double-books them and never leaves them waiting but
   * misses a mixed pupil's lessons with the class — hence blocking.
   */
  private def individualPupils(s: SchoolSnapshot): List[Finding] =
    val classes = s.classes.map(c => c.id -> c.name).toMap
    val split = s.lessonLines.filter(_.audience != LessonAudience.WHOLE_CLASS).map(_.classId).toSet
    s.individualPlans.sortBy(p => (classes.getOrElse(p.classId, "?"), p.ordinal)).flatMap { plan =>
      val who = s"${classes.getOrElse(plan.classId, "?")} / ${plan.ordinal}"
      // A pupil added on the tuition page starts empty. Harmless to the
      // week, but most likely forgotten halfway.
      val empty = Option.when(plan.lessons.isEmpty)(Finding(Severity.Warning, who,
        "Uczeń nie ma żadnych zajęć — dodaj je na stronie Nauczanie indywidualne albo usuń ucznia",
        Some(plan.classId)))
      empty.toList ++ (plan.kind match
        case None => List(Finding(Severity.Blocking, who,
          "Nie wybrano rodzaju nauczania indywidualnego (zdalne, stacjonarne, mieszane) — " +
            "do tego czasu uczeń jest planowany jak stacjonarny", Some(plan.classId)))
        case Some(TuitionKind.MIXED) if plan.half.isEmpty && split.contains(plan.classId) =>
          List(Finding(Severity.Blocking, who,
            "Uczeń mieszany bez wybranej grupy — nie wiadomo, na które lekcje w grupach chodzi " +
              "z oddziałem", Some(plan.classId)))
        case _ => Nil)
    }
