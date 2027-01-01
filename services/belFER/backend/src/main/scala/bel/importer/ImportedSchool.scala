package bel.importer

import bel.domain.*
import java.nio.charset.StandardCharsets.UTF_8
import java.util.UUID

/**
 * The school an import plan would leave in the database, built without one.
 *
 * `ImportRepository` writes a plan and `SnapshotLoader` reads the school back;
 * this is the two of them in one step, for a check that should need no
 * Postgres (SampleCheck). Each list is in the order its repository returns it.
 * A column one of them starts to fill has to be filled here too.
 *
 * Identifiers are made from what they name rather than at random: the same
 * plan always gives the same school, and so the same FET file.
 */
object ImportedSchool:

  /**
   * What the arkusz does not say and the planner enters by hand.
   *
   * @param kindOfRoom the kind of room a subject's lessons have to be in, by
   *   the subject's name; None where any classroom will do
   */
  case class Setup(
    settings: SchedulingSettings,
    slotsPerDay: Int,
    rooms: List[Room],
    kindOfRoom: String => Option[RoomKind])

  def apply(plan: ImportPlan, setup: Setup): SchoolSnapshot =
    val teacherIds = plan.teachers.map(t => t.code -> id("teacher", t.code)).toMap
    val subjectIds = plan.subjects.map(s => s.code -> id("subject", s.code)).toMap
    val classIds = plan.classes.map(c => c.code -> id("class", c.code)).toMap
    def teacher(code: Option[String]) = code.flatMap(teacherIds.get)

    val taught =
      (plan.lessonLines.flatMap(l => l.teacherCode.map(_ -> l.subjectCode)) ++
        plan.crossClassUnits.flatMap(u => u.groups.flatMap(_.teacherCode).map(_ -> u.subjectCode)))
        .distinct
        .flatMap((t, s) => teacherIds.get(t).zip(subjectIds.get(s)))
        .groupMap(_._1)(_._2)

    val subjects = plan.subjects.map { s =>
      val kind = setup.kindOfRoom(s.name)
      Subject(subjectIds(s.code), s.code, s.name, s.optional, kind, roomRequirementHard = kind.isDefined)
    }.sortBy(_.name)
    val kindBySubject = subjects.map(s => s.id -> s.requiredRoomKind).toMap

    val teachers = plan.teachers.map { t =>
      val own = teacherIds(t.code)
      Teacher(own, t.code, t.firstName, t.lastName, None, taught.getOrElse(own, Nil), None, None, t.pensum, Nil)
    }.sortBy(t => (t.lastName, t.firstName))

    val classes = plan.classes.map(c =>
      SchoolClass(classIds(c.code), c.year, c.letter, c.profile, teacher(c.homeroomTeacherCode),
        c.studentCount, c.girlCount)).sortBy(c => (c.year, c.letter))

    val lines = plan.lessonLines.zipWithIndex.map((l, i) =>
      LessonLine(id("line", i), classIds(l.classCode), subjectIds(l.subjectCode), l.audience, l.kind,
        teacher(l.teacherCode), None, l.blocks))

    val units = plan.crossClassUnits.zipWithIndex.map { (u, i) =>
      val subject = subjectIds(u.subjectCode)
      CrossClassUnit(id("unit", i), subject, u.name, kindBySubject(subject).map(_.id), u.blocks,
        u.groups.zipWithIndex.map((g, j) =>
          CrossClassGroup(id("group", i, j), g.label, teacher(g.teacherCode),
            g.classCodes.flatMap(classIds.get).distinct)).sortBy(_.label))
    }.sortBy(_.name)

    val tuition = plan.individualPlans.zipWithIndex.flatMap((p, i) =>
      classIds.get(p.classCode).map(classId =>
        IndividualPlan(id("plan", i), classId, p.ordinal,
          p.lessons.zipWithIndex.flatMap((l, j) => subjectIds.get(l.subjectCode).map(subject =>
            IndividualLesson(id("lesson", i, j), subject, teacher(l.teacherCode), l.blocks))))))
      .sortBy(_.ordinal)

    val kinds = setup.rooms.flatMap(_.kinds).distinct
    SchoolSnapshot(
      settings = setup.settings,
      slotsPerDay = setup.slotsPerDay,
      teachingDays = SchoolWeek.TeachingDays,
      classes = classes,
      teachers = teachers,
      subjects = subjects,
      lessonLines = lines,
      crossClassUnits = units,
      individualPlans = tuition,
      teacherSubjects = teachers.map(t => t.id -> t.subjectIds.toSet).toMap,
      roomsOfKind = kinds.map(k => k.id -> setup.rooms.count(_.kinds.contains(k))).toMap,
      totalRooms = setup.rooms.size)

  /** An identifier that is the same every time for the same thing. */
  def id(what: String, which: Any*): UUID =
    UUID.nameUUIDFromBytes((what +: which).mkString("/").getBytes(UTF_8))
