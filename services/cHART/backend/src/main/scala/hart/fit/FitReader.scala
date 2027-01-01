package hart.fit

import hart.fit.FitProfile.Message
import java.time.{Duration, Instant, ZoneOffset}
import scala.util.Try

/**
 * Reads an activity's original FIT file. [[FitDecoder]] takes the format
 * apart; this gives the messages their meaning. Those the app has no use for
 * are skipped.
 */
object FitReader:

  /**
   * Each file with its own result, in the order given, so that one bad file
   * does not stop the rest. `K` is whatever the caller knows a file by.
   */
  def readAll[K](files: Seq[(K, Array[Byte])]): Vector[(K, Either[FitError, FitActivity])] =
    files.iterator.map((key, bytes) => key -> read(bytes)).toVector

  def read(bytes: Array[Byte]): Either[FitError, FitActivity] =
    for
      parts <- FitDecoder.decode(bytes, Message.all)
      // A watch appends what the strap kept as parts without an identity of
      // their own. One that has its own is another recording, and not read.
      messages = parts.head ++ parts.tail.takeWhile(!_.exists(_.number == Message.FileId)).flatten
      // Values no watch would write, such as a time zone of a week, are
      // damage too, wherever they surface.
      activity <- Try(toActivity(messages)).toEither.left.map(Malformed.toError).flatten
    yield activity

  // ── Messages to an activity ─────────────────────────────────────────────────

  private def toActivity(messages: Vector[FitMessage]): Either[FitError, FitActivity] =
    def all(number: Int) = messages.filter(_.number == number)

    val fileId = all(Message.FileId).headOption
    val kind   = fileId.flatMap(whole(_, 0))
    val offset = all(Message.Activity).headOption.flatMap(utcOffset)

    for
      _ <- kind.filter(_ != FitProfile.ActivityFile).map { k =>
             FitError.NotAnActivity(s"the file's type is ${FitProfile.Files.getOrElse(k, k.toString)}")
           }.toLeft(())
      sessions = all(Message.Session)
      _        <- Either.cond(sessions.nonEmpty, (), FitError.NotAnActivity("it has no summary"))
      // One leg left out of a triathlon would make every total wrong, so a
      // session that cannot be read stops the file.
      legs <- sessions.foldLeft[Either[FitError, Vector[FitSummary]]](Right(Vector.empty)) {
                (read, s) => read.flatMap(done => summary(s, offset).map(done :+ _))
              }
    yield FitActivity(
      file = FitFileId(
        serialNumber = fileId.flatMap(_.value(3)).map(_.toLong),
        createdAt = fileId.flatMap(f => instant(f.value(4)))),
      summary = combine(legs.sortBy(_.start)),
      laps = all(Message.Lap).flatMap(lap),
      samples = FitStrap.fill(all(Message.Record).flatMap(sample), messages),
      pauses = pauses(all(Message.Event))
    )

  private def summary(s: FitMessage, offset: Option[ZoneOffset]): Either[FitError, FitSummary] =
    for
      start <- instant(s.value(2)).toRight(FitError.Incomplete("its summary has no start"))
      elapsed = elapsedTime(s)
      timer   = timerTime(s)
      _ <- elapsed.orElse(timer).toRight(FitError.Incomplete("its summary has no duration"))
    yield FitSummary(
      sport = whole(s, 5).flatMap(FitProfile.Sports.get).getOrElse(FitProfile.Generic),
      subSport = whole(s, 6).flatMap(FitProfile.SubSports.get),
      start = start,
      utcOffset = offset,
      elapsed = elapsed,
      timer = timer,
      distanceM = scaled(s, 9, 100),
      calories = whole(s, 11),
      ascentM = whole(s, 22),
      descentM = whole(s, 23),
      avgHeartRate = heartRate(s, 16),
      maxHeartRate = heartRate(s, 17),
      avgSpeedMps = scaled(s, 124, 1000).orElse(scaled(s, 14, 1000)),
      maxSpeedMps = scaled(s, 125, 1000).orElse(scaled(s, 15, 1000))
    )

  /**
   * A triathlon is one file with a session for each leg and each change
   * between them. They add up to one activity; the average heart rate is
   * weighted by time. A figure that any leg lacks is missing from the whole:
   * the rest of it would look like a total and be too small.
   */
  private def combine(legs: Vector[FitSummary]): FitSummary =
    legs match
      case Vector(only) => only
      case _ =>
        val sports = legs.map(_.sport).distinct

        def every[A](value: FitSummary => Option[A]): Option[Vector[A]] =
          val known = legs.flatMap(value)
          Option.when(known.size == legs.size)(known)

        val timer = every(_.timer).map(_.reduce(_ plus _))

        def perSecond(total: Double): Option[Double] =
          timer.map(_.toMillis).filter(_ > 0).map(total * 1000 / _)

        val distance = every(_.distanceM).map(_.sum)

        FitSummary(
          sport = if sports.size == 1 then sports.head else FitProfile.Multisport,
          subSport = if legs.map(_.subSport).distinct.size == 1 then legs.head.subSport else None,
          start = legs.head.start,
          utcOffset = legs.head.utcOffset,
          elapsed = every(_.elapsed).map(_.reduce(_ plus _)),
          timer = timer,
          distanceM = distance,
          calories = every(_.calories).map(_.sum),
          ascentM = every(_.ascentM).map(_.sum),
          descentM = every(_.descentM).map(_.sum),
          avgHeartRate = every(s => s.avgHeartRate.zip(s.timer).map((rate, t) => rate * (t.toMillis / 1000.0)))
            .flatMap(beats => perSecond(beats.sum)).map(math.round(_).toInt),
          maxHeartRate = every(_.maxHeartRate).map(_.max),
          avgSpeedMps = distance.flatMap(perSecond),
          maxSpeedMps = every(_.maxSpeedMps).map(_.max)
        )

  private def lap(l: FitMessage): Option[FitLap] =
    instant(l.value(2)).map { start =>
      FitLap(
        start = start,
        elapsed = elapsedTime(l),
        timer = timerTime(l),
        distanceM = scaled(l, 9, 100),
        avgHeartRate = heartRate(l, 15),
        maxHeartRate = heartRate(l, 16),
        avgSpeedMps = scaled(l, 110, 1000).orElse(scaled(l, 13, 1000))
      )
    }

  private def sample(r: FitMessage): Option[FitSample] =
    instant(r.value(FitDecoder.Timestamp)).map { time =>
      FitSample(
        time = time,
        heartRate = heartRate(r, 3),
        speedMps = scaled(r, 73, 1000).orElse(scaled(r, 6, 1000)),
        cadence = r.value(4).map(_ + scaled(r, 53, 128).getOrElse(0.0)),
        altitudeM = scaled(r, 78, 5).orElse(scaled(r, 2, 5)).map(_ - 500),
        distanceM = scaled(r, 5, 100),
        position =
          for
            latitude  <- r.value(0)
            longitude <- r.value(1)
          yield FitPosition(degrees(latitude), degrees(longitude))
      )
    }

  /** From each stop of the timer to the next start; the last stop is the end. */
  private def pauses(events: Vector[FitMessage]): Vector[FitPause] =
    val timer =
      for
        e    <- events if whole(e, 0).contains(FitProfile.TimerEvent)
        time <- instant(e.value(FitDecoder.Timestamp))
        kind <- whole(e, 1)
      yield time -> kind

    timer.foldLeft((Option.empty[Instant], Vector.empty[FitPause])) {
      case ((stopped, found), (time, FitProfile.Start)) =>
        (None, found ++ stopped.filter(_.isBefore(time)).map(FitPause(_, time)))
      case ((stopped, found), (time, kind)) if FitProfile.Stops(kind) =>
        (stopped.orElse(Some(time)), found)
      case (state, _) => state
    }._2

  // ── Values ──────────────────────────────────────────────────────────────────

  /** FIT counts seconds from the last day of 1989. */
  private val Epoch = Instant.parse("1989-12-31T00:00:00Z")

  private[fit] def instant(seconds: Option[Double]): Option[Instant] =
    seconds.map(s => Epoch.plusSeconds(s.toLong))

  private def scaled(m: FitMessage, field: Int, scale: Double): Option[Double] =
    m.value(field).map(_ / scale)

  private def whole(m: FitMessage, field: Int): Option[Int] = m.value(field).map(_.toInt)

  /** Zero is a strap that lost contact, not a heart rate. */
  private def heartRate(m: FitMessage, field: Int): Option[Int] = whole(m, field).filter(_ > 0)

  /**
   * Sessions and laps number these two alike. They differ by the pauses, so
   * the one a file leaves out stays missing.
   */
  private def elapsedTime(m: FitMessage): Option[Duration] = duration(m, 7)
  private def timerTime(m: FitMessage): Option[Duration]   = duration(m, 8)

  private def duration(m: FitMessage, field: Int): Option[Duration] =
    m.value(field).map(ms => Duration.ofMillis(ms.toLong))

  /** FIT divides the half circle into 2^31 "semicircles". */
  private def degrees(semicircles: Double): Double = semicircles * 180 / (1L << 31)

  /** The file gives one moment twice, in UTC and as the watch showed it. */
  private def utcOffset(a: FitMessage): Option[ZoneOffset] =
    for
      utc    <- a.value(FitDecoder.Timestamp)
      local  <- a.value(5)
      offset <- Try(ZoneOffset.ofTotalSeconds((local - utc).toInt)).toOption
    yield offset
