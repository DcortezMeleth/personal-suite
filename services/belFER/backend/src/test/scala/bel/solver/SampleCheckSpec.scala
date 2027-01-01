package bel.solver

import bel.domain.Validation
import bel.importer.{ArkuszMapper, ArkuszParser}
import org.scalatest.funsuite.AnyFunSuite

/**
 * The school the FET check is run on, without FET: that the sample sheet
 * arrives whole, and that it is a fair question to put to the engine.
 */
class SampleCheckSpec extends AnyFunSuite:

  private lazy val sheet: Array[Byte] =
    val stream = getClass.getResourceAsStream("/services/belFER/testdata/arkusz/full-semester.xml")
    try stream.readAllBytes() finally stream.close()

  private lazy val plan =
    ArkuszMapper.map(ArkuszParser.parse(sheet).fold(fail(_), identity), ArkuszMapper.WeekRange(1, 19))
  private lazy val school = SampleCheck.school(sheet).fold(fail(_), identity)

  test("everything the import plan holds reaches the school"):
    assert(school.classes.size == plan.classes.size)
    assert(school.teachers.size == plan.teachers.size)
    assert(school.subjects.size == plan.subjects.size)
    assert(school.lessonLines.map(_.hours).sum == plan.lessonLines.flatMap(_.blocks).sum)
    assert(school.lessonLines.count(_.teacherId.isDefined) == plan.lessonLines.count(_.teacherCode.isDefined))
    assert(school.crossClassUnits.map(_.groups.size).sum == plan.crossClassUnits.map(_.groups.size).sum)
    assert(school.individualPlans.map(_.hours).sum == plan.individualPlans.flatMap(_.lessons).flatMap(_.blocks).sum)

  test("nothing we check ourselves rules the week out, so an impossible verdict is news"):
    assert(Validation.ruleOutAnyWeek(school).isEmpty, Validation.ruleOutAnyWeek(school))

  test("PE is in the PE rooms, and both specialist kinds have rooms"):
    assert(school.subjects.exists(_.requiredRoomKind.isDefined))
    assert(school.crossClassUnits.exists(_.requiredRoomKindId.isDefined))
    assert(school.roomsOfKind.values.forall(_ > 0))

  test("the same sheet always gives the same file"):
    def file = FetExport(SampleCheck.school(sheet).fold(fail(_), identity), SampleCheck.setup.rooms)
    assert(file.xml == file.xml)
