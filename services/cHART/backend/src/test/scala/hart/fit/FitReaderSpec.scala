package hart.fit

import hart.fit.FitFiles.*
import hart.fit.FitFiles.Type.*
import java.time.{Duration, ZoneOffset}
import org.scalatest.funsuite.AnyFunSuite

class FitReaderSpec extends AnyFunSuite:

  private def read(bytes: Array[Byte]): FitActivity =
    FitReader.read(bytes).fold(e => fail(e.message), identity)

  private def seconds(n: Long) = Duration.ofSeconds(n)

  test("a run: its summary") {
    val activity = read(tenMinuteRun)
    val s        = activity.summary
    assert(activity.file == FitFileId(Some(1234567L), Some(Start)))
    assert(s.sport == "running")
    assert(s.subSport.contains("trail"))
    assert(s.start == Start)
    assert(s.utcOffset.contains(ZoneOffset.ofHours(1)))
    assert(s.elapsed.contains(seconds(600)) && s.timer.contains(seconds(600)))
    assert(s.distanceM.contains(1800.0))
    assert(s.calories.contains(110))
    assert(s.ascentM.contains(6) && s.descentM.contains(0))
    assert(s.avgHeartRate.contains(135) && s.maxHeartRate.contains(150))
    assert(s.avgSpeedMps.contains(3.0))
  }

  test("a run: a sample for every second, with each channel in its unit") {
    val samples = read(tenMinuteRun).samples
    assert(samples.size == 601)
    val s = samples(100)
    assert(s.time == at(100))
    assert(s.heartRate.contains(125))
    assert(s.speedMps.contains(3.0))
    assert(s.cadence.contains(85.5))
    assert(s.altitudeM.contains(101.0))
    assert(s.distanceM.contains(300.0))
    assert(s.position.contains(FitPosition(45.0, -22.5)))
  }

  test("a run: its laps, in order") {
    val laps = read(tenMinuteRun).laps
    assert(laps.map(_.start) == Vector(at(0), at(300)))
    assert(laps.flatMap(_.timer) == Vector(seconds(300), seconds(300)))
    assert(laps.flatMap(_.distanceM) == Vector(900.0, 900.0))
    assert(laps.flatMap(_.avgHeartRate) == Vector(127, 142))
  }

  test("a ride with a pause: the pause counts as elapsed, not as riding") {
    val moving = (0 to 60) ++ (180 to 240)
    val ride = read(encode(
      Seq(fileId(), timer(0, start)) ++
        moving.map(s => record(s, Field(6, UInt16, 8000))) ++
        Seq(
          timer(60, stopAll),
          timer(180, start),
          timer(240, stopAll),
          session(cycling, elapsed = 240, timer = 120)())))

    assert(ride.summary.sport == "cycling")
    assert(ride.summary.elapsed.contains(seconds(240)))
    assert(ride.summary.timer.contains(seconds(120)))
    assert(ride.pauses == Vector(FitPause(at(60), at(180))))
    assert(ride.samples.map(_.time) == moving.map(at).toVector)
    assert(ride.samples.forall(_.speedMps.contains(8.0)))
  }

  test("a paused ride that gives one duration does not pass it off as the other") {
    def without(field: Int)(m: Message) = m.copy(fields = m.fields.filterNot(_.number == field))
    def ride(field: Int) = read(encode(Seq(
      fileId(), timer(0, start), timer(60, stopAll), timer(180, start), timer(240, stopAll),
      without(field)(lap(0, 240)), without(field)(session(cycling, elapsed = 240, timer = 120)()))))

    val noTimer = ride(8)
    assert(noTimer.summary.elapsed.contains(seconds(240)) && noTimer.summary.timer.isEmpty)
    assert(noTimer.laps.map(l => (l.elapsed, l.timer)) == Vector((Some(seconds(240)), None)))
    assert(noTimer.pauses == Vector(FitPause(at(60), at(180))))

    val noElapsed = ride(7)
    assert(noElapsed.summary.elapsed.isEmpty && noElapsed.summary.timer.contains(seconds(120)))
    assert(noElapsed.laps.map(_.elapsed) == Vector(None))
  }

  test("without heart rate the values are missing, not zero") {
    val walk = read(encode(
      Seq(fileId()) ++
        (0 to 10).map(s => record(s, metres(s), heartRate(0xff))) ++ // 0xff: not set
        Seq(lap(0, 10, totalMetres(10)), session(walking, 10, 10)())))

    assert(walk.samples.flatMap(_.distanceM) == (0 to 10).map(_.toDouble))
    assert(walk.samples.forall(_.heartRate.isEmpty))
    assert(walk.samples.forall(_.position.isEmpty))
    assert(walk.laps.forall(_.avgHeartRate.isEmpty))
    assert(walk.summary.avgHeartRate.isEmpty && walk.summary.maxHeartRate.isEmpty)
    assert(walk.summary.distanceM.isEmpty && walk.summary.calories.isEmpty)
    assert(walk.summary.utcOffset.isEmpty)
  }

  test("a heart rate of zero is a strap without contact") {
    val activity = read(encode(Seq(
      fileId(), record(0, heartRate(0)), record(1, heartRate(99)), session(running, 1, 1)())))
    assert(activity.samples.map(_.heartRate) == Vector(None, Some(99)))
  }

  test("a lap without a duration says so") {
    val noDuration = lap(0, 10).copy(fields = lap(0, 10).fields.take(2))
    val laps = read(encode(Seq(fileId(), noDuration, session(running, 10, 10)()))).laps
    assert(laps.map(l => (l.elapsed, l.timer)) == Vector((None, None)))
  }

  // ── Corners of the format ───────────────────────────────────────────────────

  test("a file with its bytes the other way round reads the same") {
    val messages = Seq(
      fileId(), record(0, heartRate(99), metres(300)), lap(0, 10, totalMetres(300)), session(running, 10, 10)())
    assert(read(encode(messages, bigEndian = true)) == read(encode(messages)))
  }

  test("fields an app on the watch added are stepped over") {
    val activity = read(encode(Seq(
      fileId(),
      record(0, heartRate(99)).copy(extra = Seq(1, 2, 3)),
      record(1, heartRate(100)),
      session(running, 1, 1)())))
    assert(activity.samples.flatMap(_.heartRate) == Vector(99, 100))
  }

  test("a time of five bits builds on the last full one, and starts over every 32 seconds") {
    val times = Seq(5, 31, 40, 70)
    val activity = read(encode(
      Seq(fileId(), record(0)) ++
        times.map(s => Message(20, Seq(heartRate(99)), shortTime = Some(at(s)))) ++
        Seq(session(running, 70, 70)())))
    assert(activity.samples.map(_.time) == (0 +: times).map(at))
  }

  test("a sport this app has no name for is generic") {
    assert(read(encode(Seq(fileId(), session(200, 1, 1)()))).summary.sport == "generic")
  }

  // ── A strap's memory ────────────────────────────────────────────────────────

  /** One message with the strap's clock, then eight beats at a time, one each second. */
  private def strapMemory(beats: Int, fraction: Field = Field(0, UInt16, 0)): Seq[Message] =
    val clock = 4000L // wherever the strap's clock happens to be
    val anchor = Message(132, Seq(
      Field(253, UInt32, fitTime(Start)), fraction,
      Field(9, UInt32, clock), Field(6, UInt8, 110)))
    anchor +: (1 to beats).grouped(8).toSeq.map { group =>
      val times = group.map(i => (clock + i * 1024) & 0xfff)
      val bytes = times.grouped(2).flatMap(p =>
        Seq(p(0) & 0xff, p(0) >> 8 | (p(1) & 0xf) << 4, p(1) >> 4)).toSeq
      Message(132, Seq(Field(6, UInt8, group.map(110L + _)), Field(10, Bytes, bytes)))
    }

  private val swim = Seq(fileId()) ++ (0 to 16).map(s => record(s, metres(s))) :+ session(swimming, 16, 16)()

  test("heart rate the strap kept during a swim reaches the samples") {
    val expected = (0 to 16).map(s => Some(110 + s))
    assert(read(encode(swim ++ strapMemory(beats = 16))).samples.map(_.heartRate) == expected)
  }

  test("the strap's clock may start within a second, written in either of two ways") {
    // Beats fall on the half seconds, so each sample takes the one before it.
    val expected = None +: (0 to 15).map(s => Some(110 + s))
    for half <- Seq(Field(0, UInt16, 16384), Field(1, UInt8, 128)) do
      val rates = read(encode(swim ++ strapMemory(beats = 16, fraction = half))).samples.map(_.heartRate)
      assert(rates == expected, half)
  }

  test("the watch appends the strap's memory as a file without an identity") {
    val joined = encode(swim) ++ encode(strapMemory(beats = 8))
    val rates  = read(joined).samples.map(_.heartRate)
    // The last beat stands for five seconds, then the strap has nothing to say.
    assert(rates == (0 to 8).map(s => Some(110 + s)) ++ Seq.fill(4)(Some(118)) ++ Seq.fill(4)(None))
  }

  test("a strap's memory without its clock costs the heart rate, not the swim") {
    val activity = read(encode(swim ++ strapMemory(beats = 8).drop(1)))
    assert(activity.samples.size == 17)
    assert(activity.samples.forall(_.heartRate.isEmpty))
  }

  test("of two recordings joined together only the first is read") {
    val other = encode(Seq(fileId(), record(0), session(running, 1, 1)()))
    assert(read(tenMinuteRun ++ other) == read(tenMinuteRun))
  }

  // ── Several sessions ────────────────────────────────────────────────────────

  private def ride(fields: Field*) = session(cycling, 300, 300)(fields*)
  private def run(fields: Field*)  = session(running, 100, 100, second = 300)(fields*)

  private def rates(avg: Int) = Seq(Field(16, UInt8, avg), Field(17, UInt8, avg + 10))
  private def climb(up: Int, down: Int, kcal: Int) =
    Seq(Field(11, UInt16, kcal), Field(22, UInt16, up), Field(23, UInt16, down))

  test("a triathlon's sessions add up to one activity") {
    val s = read(encode(Seq(
      fileId(),
      ride(totalMetres(2400) +: (rates(130) ++ climb(20, 10, 50))*),
      run(totalMetres(300) +: (rates(150) ++ climb(1, 2, 30))*)))).summary

    assert(s.sport == "multisport")
    assert(s.start == Start)
    assert(s.elapsed.contains(seconds(400)) && s.timer.contains(seconds(400)))
    assert(s.distanceM.contains(2700.0))
    assert(s.calories.contains(80) && s.ascentM.contains(21) && s.descentM.contains(12))
    assert(s.avgHeartRate.contains(135))
    assert(s.maxHeartRate.contains(160))
    assert(s.avgSpeedMps.contains(6.75))
  }

  test("what one session lacks, the whole lacks too, rather than a part of it") {
    val s = read(encode(Seq(
      fileId(), ride(totalMetres(2400) +: (rates(130) ++ climb(20, 10, 50))*), run()))).summary

    assert(s.timer.contains(seconds(400)))
    assert(s.distanceM.isEmpty && s.avgSpeedMps.isEmpty)
    assert(s.calories.isEmpty && s.ascentM.isEmpty && s.descentM.isEmpty)
    assert(s.avgHeartRate.isEmpty && s.maxHeartRate.isEmpty)
  }

  test("a triathlon with one leg's riding time missing has no total or average of it") {
    val leg = run(totalMetres(300) +: rates(150)*)
    val s = read(encode(Seq(
      fileId(), ride(totalMetres(2400) +: rates(130)*),
      leg.copy(fields = leg.fields.filterNot(_.number == 8))))).summary

    assert(s.elapsed.contains(seconds(400)) && s.timer.isEmpty)
    assert(s.distanceM.contains(2700.0) && s.maxHeartRate.contains(160))
    assert(s.avgHeartRate.isEmpty && s.avgSpeedMps.isEmpty)
  }

  // ── Files that cannot be read ───────────────────────────────────────────────

  test("a file cut short says so, wherever it was cut") {
    val whole = tenMinuteRun
    for length <- Seq(12, 14, 15, whole.length / 2, whole.length - 1) do
      assert(FitReader.read(whole.take(length)) == Left(FitError.Truncated(whole.length, length)))
  }

  test("a damaged file is an error, whichever byte is wrong") {
    val whole = encode(Seq(
      fileId(), record(0, heartRate(99)), session(running, 1, 1)()))
    for i <- whole.indices.drop(14) do
      val damaged = whole.clone()
      damaged(i) = (damaged(i) ^ 0x55).toByte
      assert(FitReader.read(damaged).left.exists(_.isInstanceOf[FitError.Corrupt]), s"byte $i")
  }

  test("records that make no sense are an error even under a sound checksum") {
    val undefined   = Seq(0x05, 1, 2, 3)
    val pastTheEnd  = Seq(0x40, 0, 0, 20, 0, 1, 3, 200, 2, 0x00, 99)
    val halfDefined = Seq(0x40, 0, 0)
    for records <- Seq(undefined, pastTheEnd, halfDefined) do
      assert(FitReader.read(sealFile(records)).left.exists(_.isInstanceOf[FitError.Corrupt]))
  }

  test("a field that is not a number of its type is an error if it is read, and skipped if not") {
    def withRecord(r: Message) = FitReader.read(encode(Seq(fileId(), r, session(running, 1, 1)())))
    for bad <- Seq(
        Message(20, Seq(Field(253, UInt32Cut, fitTime(Start)), heartRate(99))),
        Message(20, Seq(Field(253, Text, 65), heartRate(99))),
        Message(20, Seq(Field(253, UInt32, Nil), heartRate(99))),
        record(0, Field(5, UInt32Cut, 300)))
    do assert(withRecord(bad).left.exists(_.isInstanceOf[FitError.Corrupt]), bad)

    val unread = withRecord(record(0, heartRate(99), Field(200, UInt32Cut, 1), Field(201, Text, 65)))
    assert(unread.exists(_.samples.flatMap(_.heartRate) == Vector(99)))
  }

  test("a damaged or cut part after the first is an error too") {
    val more = encode(strapMemory(beats = 8))
    val cut  = tenMinuteRun ++ more.dropRight(1)
    assert(FitReader.read(cut) == Left(FitError.Truncated(cut.length + 1, cut.length)))
    assert(FitReader.read(tenMinuteRun ++ "junk".getBytes).left.exists(_.isInstanceOf[FitError.Corrupt]))
  }

  test("a session without a start or a duration is incomplete, not zero seconds long") {
    def without(fields: Int*) =
      val s = session(running, 10, 10)()
      s.copy(fields = s.fields.filterNot(f => fields.contains(f.number)))
    for bad <- Seq(without(7, 8), without(2)) do
      assert(FitReader.read(encode(Seq(fileId(), bad))).left.exists(_.isInstanceOf[FitError.Incomplete]))
      // Nor may it drop out of a triathlon's totals.
      assert(FitReader.read(encode(Seq(fileId(), ride(), bad))).left.exists(_.isInstanceOf[FitError.Incomplete]))
    assert(read(encode(Seq(fileId(), session(running, 0, 0)()))).summary.timer.contains(Duration.ZERO))
  }

  test("something else entirely is not a FIT file") {
    assert(FitReader.read(Array.emptyByteArray) == Left(FitError.NotFit))
    assert(FitReader.read("<gpx>not a FIT file</gpx>".getBytes) == Left(FitError.NotFit))
  }

  test("a FIT file of another kind, or without a summary, is not an activity") {
    for bytes <- Seq(
        encode(Seq(fileId(workoutFile))),
        encode(Seq(fileId(), record(0, heartRate(99)))))
    do assert(FitReader.read(bytes).left.exists(_.isInstanceOf[FitError.NotAnActivity]))
  }

  test("one bad file among many does not stop the rest") {
    val results = FitReader.readAll(Seq("a" -> tenMinuteRun, "b" -> tenMinuteRun.take(500), "c" -> tenMinuteRun))
    assert(results.map(_._1) == Vector("a", "b", "c"))
    assert(results.map(_._2.isRight) == Vector(true, false, true))
  }
