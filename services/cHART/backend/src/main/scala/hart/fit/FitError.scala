package hart.fit

/** Why a file could not be read. `message` is for logs; a page words its own. */
enum FitError(val message: String):

  case NotFit extends FitError("Not a FIT file")

  case Truncated(expectedBytes: Long, actualBytes: Long)
      extends FitError(s"The file is cut short: $actualBytes bytes of $expectedBytes")

  case Corrupt(detail: String) extends FitError(s"The file is damaged: $detail")

  /** A sound FIT file of another kind, such as a workout or a day's steps. */
  case NotAnActivity(detail: String) extends FitError(s"Not an activity: $detail")

  /** An activity whose summary lacks what nothing can stand in for. */
  case Incomplete(detail: String) extends FitError(s"The activity is incomplete: $detail")
