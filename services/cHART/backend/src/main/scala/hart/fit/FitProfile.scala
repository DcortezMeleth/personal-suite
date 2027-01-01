package hart.fit

/**
 * The part of FIT's profile cHART reads: what the numbers in a file stand
 * for. A sport that is not listed reads as `generic`.
 */
private[fit] object FitProfile:

  object Message:
    val FileId   = 0
    val Session  = 18
    val Lap      = 19
    val Record   = 20
    val Event    = 21
    val Activity = 34
    val Hr       = 132

    val all: Set[Int] = Set(FileId, Session, Lap, Record, Event, Activity, Hr)

  /** The kinds of file, by `file_id`'s type. */
  val ActivityFile = 4
  val Files: Map[Int, String] = Map(
    1 -> "device", 2 -> "settings", 3 -> "sport", ActivityFile -> "activity", 5 -> "workout",
    6 -> "course", 7 -> "schedules", 9 -> "weight", 10 -> "totals", 11 -> "goals",
    14 -> "blood pressure", 15 -> "monitoring", 20 -> "activity summary", 28 -> "daily monitoring",
    32 -> "monitoring", 34 -> "segment", 35 -> "segment list")

  val TimerEvent = 0
  val Start      = 0
  /** stop, stop all, stop and disable, stop and disable all */
  val Stops: Set[Int] = Set(1, 4, 8, 9)

  val Generic    = "generic"
  val Multisport = "multisport"

  val Sports: Map[Int, String] = Map(
    0 -> Generic, 1 -> "running", 2 -> "cycling", 3 -> "transition", 4 -> "fitness_equipment",
    5 -> "swimming", 6 -> "basketball", 7 -> "soccer", 8 -> "tennis", 9 -> "american_football",
    10 -> "training", 11 -> "walking", 12 -> "cross_country_skiing", 13 -> "alpine_skiing",
    14 -> "snowboarding", 15 -> "rowing", 16 -> "mountaineering", 17 -> "hiking", 18 -> Multisport,
    19 -> "paddling", 20 -> "flying", 21 -> "e_biking", 22 -> "motorcycling", 23 -> "boating",
    24 -> "driving", 25 -> "golf", 26 -> "hang_gliding", 27 -> "horseback_riding", 28 -> "hunting",
    29 -> "fishing", 30 -> "inline_skating", 31 -> "rock_climbing", 32 -> "sailing",
    33 -> "ice_skating", 34 -> "sky_diving", 35 -> "snowshoeing", 36 -> "snowmobiling",
    37 -> "stand_up_paddleboarding", 38 -> "surfing", 39 -> "wakeboarding", 40 -> "water_skiing",
    41 -> "kayaking", 42 -> "rafting", 43 -> "windsurfing", 44 -> "kitesurfing", 45 -> "tactical",
    46 -> "jumpmaster", 47 -> "boxing", 48 -> "floor_climbing", 49 -> "baseball", 53 -> "diving",
    62 -> "hiit", 64 -> "racket", 65 -> "wheelchair_push_walk", 66 -> "wheelchair_push_run",
    67 -> "meditation", 69 -> "disc_golf", 71 -> "cricket", 72 -> "rugby", 73 -> "hockey",
    74 -> "lacrosse", 75 -> "volleyball", 76 -> "water_tubing", 77 -> "wakesurfing",
    80 -> "mixed_martial_arts", 82 -> "snorkeling", 83 -> "dance", 84 -> "jump_rope")

  /** The finer names of the sports the owner may do; the rest count as not given. */
  val SubSports: Map[Int, String] = Map(
    1 -> "treadmill", 2 -> "street", 3 -> "trail", 4 -> "track", 5 -> "spin", 6 -> "indoor_cycling",
    7 -> "road", 8 -> "mountain", 9 -> "downhill", 10 -> "recumbent", 11 -> "cyclocross",
    12 -> "hand_cycling", 13 -> "track_cycling", 14 -> "indoor_rowing", 15 -> "elliptical",
    16 -> "stair_climbing", 17 -> "lap_swimming", 18 -> "open_water", 19 -> "flexibility_training",
    20 -> "strength_training", 21 -> "warm_up", 22 -> "match", 23 -> "exercise", 24 -> "challenge",
    25 -> "indoor_skiing", 26 -> "cardio_training", 27 -> "indoor_walking", 28 -> "e_bike_fitness",
    29 -> "bmx", 30 -> "casual_walking", 31 -> "speed_walking", 32 -> "bike_to_run_transition",
    33 -> "run_to_bike_transition", 34 -> "swim_to_bike_transition", 37 -> "backcountry",
    38 -> "resort", 41 -> "whitewater", 42 -> "skate_skiing", 43 -> "yoga", 44 -> "pilates",
    45 -> "indoor_running", 46 -> "gravel_cycling", 47 -> "e_bike_mountain", 48 -> "commuting",
    49 -> "mixed_surface", 50 -> "navigate", 51 -> "track_me", 52 -> "map",
    58 -> "virtual_activity", 59 -> "obstacle", 62 -> "breathing", 65 -> "sail_race",
    67 -> "ultra", 68 -> "indoor_climbing", 69 -> "bouldering", 70 -> "hiit", 73 -> "amrap",
    74 -> "emom", 75 -> "tabata", 84 -> "pickleball", 85 -> "padel", 94 -> "squash",
    95 -> "badminton", 96 -> "racquetball", 97 -> "table_tennis")
