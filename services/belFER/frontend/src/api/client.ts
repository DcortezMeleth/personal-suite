// Hand-rolled fetch wrapper, matching delFIN's. Errors come back from the
// backend as {"error": "..."} and are unwrapped into a thrown Error so callers
// only ever deal with one failure shape.
const BASE = "/api";

async function unwrap<T>(response: Response): Promise<T> {
  if (!response.ok) {
    let message = `${response.status} ${response.statusText}`;
    try {
      const body = await response.json();
      if (body?.error) message = body.error;
    } catch {
      // Body was not JSON; the status line is the best we have.
    }
    throw new Error(message);
  }
  return response.json() as Promise<T>;
}

function send<T>(method: string, path: string, body?: unknown): Promise<T> {
  return fetch(`${BASE}${path}`, {
    method,
    headers: { "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
  }).then(unwrap<T>);
}

// 204 responses have no body, so they cannot go through unwrap's json().
async function sendNoContent(method: string, path: string, body?: unknown): Promise<void> {
  const response = await fetch(`${BASE}${path}`, {
    method,
    headers: body === undefined ? undefined : { "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (!response.ok) {
    let message = `${response.status} ${response.statusText}`;
    try {
      const body = await response.json();
      if (body?.error) message = body.error;
    } catch {
      // No JSON body; the status line is the best we have.
    }
    throw new Error(message);
  }
}

export interface Health {
  status: string;
  service: string;
}

export interface SchedulingSettings {
  maxConsecutiveTeacherGaps: number;
  defaultTeacherMaxWorkingDays: number;
  defaultTeacherMaxLessonsPerDay: number;
  optimisation: Optimisation;
}

/**
 * What a good week is, as distinct from a legal one — ADR 0005.
 *
 * Two kinds, and FET decides which is which. A bound is absolute and can make
 * a week impossible; a weight is a strength from 0 to 100 and cannot. Nulls
 * and zeroes mean "not asked for", which is where a school starts.
 */
export interface Optimisation {
  /**
   * Bound. Free hours a teacher may have in one day — what FET actually
   * counts. Unset, the run length from the Szkoła page stands in for it,
   * which is far stricter than the rule it stands for.
   */
  maxTeacherGapsPerDay: number | null;
  /** Bound. Free hours a teacher may have across the week. */
  maxTeacherGapsPerWeek: number | null;
  /** Bound. The short end of a class's day. */
  minClassHoursDaily: number | null;
  /** Preference. The long end, with its strength below. */
  maxClassHoursDaily: number | null;
  classDayWeight: number;
  homeRoomWeight: number;
  softRoomWeight: number;
  /**
   * Bound. A class's longest day minus its shortest, in lessons (RULES P2).
   * Said to FET per class, as a range of day lengths around its own average.
   */
  maxClassDaySpread: number | null;
}

export interface School {
  id: string;
  name: string;
  years: number;
  settings: SchedulingSettings;
  createdAt: string;
}

export interface TimeSlot {
  id: string;
  position: number;
  startsAt: string;
  endsAt: string;
}

export interface TimeSlotInput {
  position: number;
  startsAt: string;
  endsAt: string;
}

export interface RoomKind {
  id: string;
  name: string;
}

export interface Room {
  id: string;
  number: string;
  name: string | null;
  fitsWholeClass: boolean;
  kinds: RoomKind[];
}

export interface RoomInput {
  number: string;
  name: string | null;
  fitsWholeClass: boolean;
  kindIds: string[];
}

export interface Subject {
  id: string;
  code: string;
  name: string;
  optional: boolean;
  requiredRoomKind: RoomKind | null;
  roomRequirementHard: boolean;
}

export interface SubjectInput {
  code: string;
  name: string;
  optional: boolean;
  requiredRoomKindId: string | null;
  roomRequirementHard: boolean;
}

/**
 * How many of a class attend one optional subject.
 *
 * `attending === null` means nobody has said, which is not the same as nobody
 * attending: unsaid leaves the solver on the blunter rule that forces the
 * lesson to the end of the day, and zero is a real answer meaning the subject
 * is not taught in that class this year.
 */
export interface Attendance {
  classId: string;
  subjectId: string;
  attending: number | null;
}

export interface UnavailabilityBlock {
  dayOfWeek: number;
  fromPosition: number;
  toPosition: number;
}

export interface Teacher {
  id: string;
  code: string;
  firstName: string;
  lastName: string;
  homeRoomId: string | null;
  subjectIds: string[];
  // null means "inherit the school default", not "no limit".
  maxWorkingDays: number | null;
  maxLessonsPerDay: number | null;
  pensum: number | null;
  unavailability: UnavailabilityBlock[];
}

export type TeacherInput = Omit<Teacher, "id">;

export interface SchoolClass {
  id: string;
  year: number;
  letter: string;
  specialisation: string | null;
  homeroomTeacherId: string | null;
  studentCount: number | null;
  girlCount: number | null;
  name: string;
}

export type SchoolClassInput = Omit<SchoolClass, "id" | "name">;

export type LessonAudience = "WHOLE_CLASS" | "GROUP_1" | "GROUP_2";
export type LessonKind = "BASE" | "EXTENSION";

export interface LessonLine {
  id: string;
  classId: string;
  subjectId: string;
  audience: LessonAudience;
  kind: LessonKind;
  teacherId: string | null;
  supportTeacherId: string | null;
  blocks: number[];
  hours: number;
}

export type LessonLineInput = Omit<LessonLine, "id" | "hours">;

export interface AllocationSummary {
  occupiedHours: number;
  problems: string[];
}

export interface CrossClassGroup {
  id: string;
  label: string;
  teacherId: string | null;
  classIds: string[];
}

/**
 * A group as the form sends it. An existing group keeps its `id`, so the server
 * changes it in place and saved plans keep its lessons; a new group has none.
 */
export type CrossClassGroupInput = Omit<CrossClassGroup, "id"> & { id?: string };

export interface CrossClassUnit {
  id: string;
  subjectId: string;
  name: string;
  requiredRoomKindId: string | null;
  blocks: number[];
  groups: CrossClassGroup[];
  hours: number;
}

export interface CrossClassUnitInput {
  subjectId: string;
  name: string;
  requiredRoomKindId: string | null;
  blocks: number[];
  groups: CrossClassGroupInput[];
}

export interface ImportCounts {
  teachers: number;
  subjects: number;
  classes: number;
  lessonLines: number;
  crossClassUnits: number;
  crossClassGroups: number;
  /** Lessons of individual tuition, which may have been edited by hand since. */
  individualLessons: number;
}

export interface ImportNote {
  level: string;
  message: string;
}

export interface WeekSegment {
  from: number;
  to: number;
  weeks: number;
  allocations: number;
  hoursPerWeek: number;
}

export interface ImportPreview {
  schoolName: string;
  counts: ImportCounts;
  notes: ImportNote[];
  replaces: ImportCounts;
  /** What the import loses that the arkusz does not bring back. */
  discards: string[];
  segments: WeekSegment[];
}

// FormData must not carry an explicit Content-Type: the browser has to set it
// itself so that the multipart boundary matches the body.
function upload<T>(path: string, file: File, weekFrom: number, weekTo: number): Promise<T> {
  const form = new FormData();
  form.append("file", file);
  form.append("weekFrom", String(weekFrom));
  form.append("weekTo", String(weekTo));
  return fetch(`${BASE}${path}`, { method: "POST", body: form }).then(unwrap<T>);
}

export interface Finding {
  severity: "Blocking" | "Warning";
  subject: string;
  message: string;
  // Which class, teacher or unit the finding is about, so a screen can show it
  // beside the row it concerns.
  entityId: string | null;
}

export interface ClassLoad {
  id: string;
  name: string;
  occupied: number;
  capacity: number;
}

export interface TeacherLoad {
  id: string;
  name: string;
  allocated: number;
  pensum: number | null;
}

/** One lesson at one hour, with every name already resolved by the backend. */
export interface PlanEntry {
  day: number;
  position: number;
  length: number;
  subject: string;
  teachers: string[];
  room: string | null;
  classes: string[];
  /** 1 or 2 when only one half of a class is in it. */
  half: number | null;
  /** One student taught alone: shown on the teacher's plan, not the class's. */
  individual: boolean;
  /** Which lesson and block: how a hand edit names it (MANUAL_EDITS.md). */
  lesson: string;
}

/** A plan copied for editing by hand: only such a copy takes edits. */
export const MADE_BY_HAND = "ręcznie";

/** One hand edit. Days and positions zero-based, as in PlanEntry. */
export type PlanEdit =
  | { kind: "move"; lesson: string; day: number; position: number }
  | { kind: "swap"; lesson: string; other: string }
  | { kind: "room"; lesson: string; room: string | null }
  | {
      kind: "restore";
      placements: { lesson: string; day: number; position: number; room: string | null }[];
    };

/** "warn": only free periods or the length of a day got worse. */
export type EditLevel = "ok" | "warn" | "bad";

export interface EditDone {
  level: EditLevel;
  rulesKept: number;
  rulesTotal: number;
  /** What is in the way at the new hour, in words. */
  conflicts: string[];
  /** Rules broken more than before the edit. */
  worse: { code: string; what: string; ok: boolean; detail: string }[];
  /** Sent back as an edit, puts everything this one changed as it was. */
  undo: PlanEdit;
}

export interface EditPreview {
  moves: { day: number; position: number; level: EditLevel; problems: string[] }[];
  swaps: { lesson: string; level: EditLevel; problems: string[] }[];
}

export interface RoomChoice {
  id: string;
  number: string;
  name: string | null;
  /** The lesson using it at that hour, if any. */
  takenBy: string | null;
  suitable: boolean;
}

export interface Timetable {
  planId: string;
  name: string;
  madeBy: string;
  createdAt: string;
  rulesKept: number | null;
  rulesTotal: number | null;
  days: string[];
  slotsPerDay: number;
  classes: string[];
  teachers: string[];
  rooms: string[];
  /**
   * The six components FET was rolled with. Null for plans made before they
   * were recorded, which cannot be reproduced.
   */
  randomSeed: string | null;
  entries: PlanEntry[];
  /**
   * Lessons in the saved plan that no longer match anything in the school —
   * normally 0. Anything else means the plan predates a change to the
   * assignments and is missing hours.
   */
  unresolved: number;
}

/** One rule, as the generate result reports it. */
export interface RuleResult {
  code: string;
  what: string;
  ok: boolean;
  detail: string;
}

/**
 * A generation run, in whatever state it has reached.
 *
 * One shape for every state, because the page asks the same question on a
 * timer and wants the same answer back with more of it filled in. "rejected"
 * means FET answered and the answer breaks one of our rules — it is shown,
 * not kept. A plan only becomes the school's when it passes.
 */
export interface Generation {
  status: "running" | "saved" | "rejected" | "failed" | "cancelled" | "stopped";
  startedAt: string;
  finishedAt: string | null;
  tookMillis: number | null;
  planId: string | null;
  placed: number | null;
  unplaced: number | null;
  rulesKept: number | null;
  rulesTotal: number | null;
  broken: RuleResult[];
  notChecked: string[];
  message: string | null;
  /**
   * How far FET has got, while it is still going. A high-water mark rather
   * than a position — it backtracks constantly — so it climbs and then sits
   * still, which is itself the signal worth showing.
   */
  placedSoFar: number | null;
  activities: number | null;
  /**
   * Who is searching while it runs: "serwer" with its own searches, and any
   * remote worker that has joined (ADR 0007). Empty once it is over.
   */
  searchers: Searcher[];
  /** Where the saved week was found: "serwer" or a worker's name. */
  foundOn: string | null;
  /** For a re-plan: the version it starts from (REPLAN.md). */
  basedOn: string | null;
}

export interface Searcher {
  where: string;
  searches: number;
  placed: number | null;
}

/** A teacher's idle hours in the finished week, for the ones who have any. */
export interface TeacherGaps {
  teacher: string;
  gaps: number;
  longestRun: number;
  days: number;
}

export interface PlanSummary {
  id: string;
  name: string;
  madeBy: string;
  createdAt: string;
  tookMillis: number | null;
  rulesKept: number | null;
  rulesTotal: number | null;
  current: boolean;
  /** Where it was found: "serwer" or a remote worker's name; null before it was recorded. */
  madeOn: string | null;
  /** The version it was re-planned from, if it was. */
  basedOn: string | null;
}

/** What changed from one version to another (REPLAN.md §2). */
export interface PlanChanges {
  againstId: string;
  againstName: string;
  total: number;
  stayed: number;
  moved: number;
  /** Same hour, another room: counted, not listed. */
  roomOnly: number;
  added: number;
  removed: number;
  lessons: PlanChange[];
}

export interface PlanChange {
  change: "moved" | "added" | "removed";
  classes: string[];
  subject: string;
  teacher: string | null;
  from: { day: string; position: number } | null;
  to: { day: string; position: number } | null;
}

export interface ValidationReport {
  blocking: Finding[];
  warnings: Finding[];
  classes: ClassLoad[];
  teachers: TeacherLoad[];
}

/**
 * Nauczanie indywidualne: one student taught alone.
 *
 * Identified by class and an ordinal within it, never by name — the hours are
 * the school's business and the student is not. They matter because they book
 * a teacher: five hours of tuition is five fewer for everything else.
 */
export interface TuitionLesson {
  id: string;
  subjectId: string;
  teacherId: string | null;
  subject: string;
  teacher: string | null;
  blocks: number[];
  hours: number;
}

/** RULES S9: the kind of individual pupil, which the arkusz does not say. */
export type TuitionKind = "REMOTE" | "ON_SITE" | "MIXED";

export interface TuitionPlan {
  id: string;
  classId: string;
  className: string;
  ordinal: number;
  hours: number;
  lessons: TuitionLesson[];
  /** Unset until the planner chooses; planned as on-site until then. */
  kind: TuitionKind | null;
  /** A mixed pupil's half of the class. */
  half: 1 | 2 | null;
  /** Whether the class has lessons in halves, so the half matters. */
  classSplit: boolean;
}

export interface TuitionSettings {
  kind: TuitionKind | null;
  half: 1 | 2 | null;
}

/** One lesson of a plan as the tuition page saves it; blocks as on a class's allocation. */
export interface TuitionLessonInput {
  subjectId: string;
  teacherId: string | null;
  blocks: number[];
}

export interface TuitionSummary {
  plans: number;
  hours: number;
  teachers: number;
  byClass: TuitionPlan[];
}

export const api = {
  // /health sits at the root rather than under /api, so that a readiness probe
  // does not depend on the API routes being wired up.
  health: () => fetch("/health").then(unwrap<Health>),

  listSchools: () => send<School[]>("GET", "/schools"),
  createSchool: (name: string, years: number) =>
    send<School>("POST", "/schools", { name, years }),
  updateSchool: (id: string, body: { name: string; years: number; settings: SchedulingSettings }) =>
    send<School>("PUT", `/schools/${id}`, body),

  /**
   * Its own call, because its own screen edits it. Folded into the school
   * update, the Szkoła page would clear every weight it knows nothing about
   * each time somebody renamed the school.
   */
  updateOptimisation: (id: string, body: Optimisation) =>
    send<School>("PUT", `/schools/${id}/optimisation`, body),

  listTimeSlots: (schoolId: string) => send<TimeSlot[]>("GET", `/schools/${schoolId}/time-slots`),
  replaceTimeSlots: (schoolId: string, slots: TimeSlotInput[]) =>
    send<TimeSlot[]>("PUT", `/schools/${schoolId}/time-slots`, slots),

  listRoomKinds: (schoolId: string) => send<RoomKind[]>("GET", `/schools/${schoolId}/room-kinds`),
  createRoomKind: (schoolId: string, name: string) =>
    send<RoomKind>("POST", `/schools/${schoolId}/room-kinds`, { name }),
  deleteRoomKind: (id: string) => sendNoContent("DELETE", `/room-kinds/${id}`),

  listRooms: (schoolId: string) => send<Room[]>("GET", `/schools/${schoolId}/rooms`),
  createRoom: (schoolId: string, input: RoomInput) =>
    send<Room>("POST", `/schools/${schoolId}/rooms`, input),
  updateRoom: (schoolId: string, id: string, input: RoomInput) =>
    send<Room>("PUT", `/schools/${schoolId}/rooms/${id}`, input),
  deleteRoom: (id: string) => sendNoContent("DELETE", `/rooms/${id}`),

  listSubjects: (schoolId: string) => send<Subject[]>("GET", `/schools/${schoolId}/subjects`),
  createSubject: (schoolId: string, input: SubjectInput) =>
    send<Subject>("POST", `/schools/${schoolId}/subjects`, input),
  listAttendance: (schoolId: string) =>
    send<Attendance[]>("GET", `/schools/${schoolId}/attendance`),

  setAttendance: (schoolId: string, entry: Attendance) =>
    sendNoContent("PUT", `/schools/${schoolId}/attendance`, entry),

  setTuitionKind: (schoolId: string, planId: string, settings: TuitionSettings) =>
    sendNoContent("PUT", `/schools/${schoolId}/individual-plans/${planId}`, settings),
  addTuitionPupil: (schoolId: string, classId: string) =>
    send<{ id: string }>("POST", `/schools/${schoolId}/individual-plans`, { classId }),
  deleteTuitionPupil: (schoolId: string, planId: string) =>
    sendNoContent("DELETE", `/schools/${schoolId}/individual-plans/${planId}`),
  addTuitionLesson: (schoolId: string, planId: string, input: TuitionLessonInput) =>
    send<{ id: string }>("POST", `/schools/${schoolId}/individual-plans/${planId}/lessons`, input),
  updateTuitionLesson: (schoolId: string, lessonId: string, input: TuitionLessonInput) =>
    sendNoContent("PUT", `/schools/${schoolId}/individual-lessons/${lessonId}`, input),
  deleteTuitionLesson: (schoolId: string, lessonId: string) =>
    sendNoContent("DELETE", `/schools/${schoolId}/individual-lessons/${lessonId}`),

  updateSubject: (id: string, input: SubjectInput) => send<Subject>("PUT", `/subjects/${id}`, input),
  deleteSubject: (id: string) => sendNoContent("DELETE", `/subjects/${id}`),

  listTeachers: (schoolId: string) => send<Teacher[]>("GET", `/schools/${schoolId}/teachers`),
  createTeacher: (schoolId: string, input: TeacherInput) =>
    send<Teacher>("POST", `/schools/${schoolId}/teachers`, input),
  updateTeacher: (schoolId: string, id: string, input: TeacherInput) =>
    send<Teacher>("PUT", `/schools/${schoolId}/teachers/${id}`, input),
  deleteTeacher: (id: string) => sendNoContent("DELETE", `/teachers/${id}`),

  listClasses: (schoolId: string) => send<SchoolClass[]>("GET", `/schools/${schoolId}/classes`),
  createClass: (schoolId: string, input: SchoolClassInput) =>
    send<SchoolClass>("POST", `/schools/${schoolId}/classes`, input),
  updateClass: (schoolId: string, id: string, input: SchoolClassInput) =>
    send<SchoolClass>("PUT", `/schools/${schoolId}/classes/${id}`, input),
  deleteClass: (id: string) => sendNoContent("DELETE", `/classes/${id}`),
  generateClasses: (schoolId: string, year: number, letters: string[]) =>
    send<SchoolClass[]>("POST", `/schools/${schoolId}/classes/generate`, { year, letters }),

  listLessonLines: (classId: string) => send<LessonLine[]>("GET", `/classes/${classId}/lesson-lines`),
  createLessonLine: (schoolId: string, input: LessonLineInput) =>
    send<LessonLine>("POST", `/schools/${schoolId}/lesson-lines`, input),
  updateLessonLine: (schoolId: string, id: string, input: LessonLineInput) =>
    send<LessonLine>("PUT", `/schools/${schoolId}/lesson-lines/${id}`, input),
  deleteLessonLine: (id: string) => sendNoContent("DELETE", `/lesson-lines/${id}`),
  allocationSummary: (schoolId: string, classId: string) =>
    send<AllocationSummary>("GET", `/schools/${schoolId}/classes/${classId}/allocation-summary`),

  listCrossClassUnits: (schoolId: string) => send<CrossClassUnit[]>("GET", `/schools/${schoolId}/cross-class-units`),
  createCrossClassUnit: (schoolId: string, input: CrossClassUnitInput) =>
    send<CrossClassUnit>("POST", `/schools/${schoolId}/cross-class-units`, input),
  updateCrossClassUnit: (schoolId: string, id: string, input: CrossClassUnitInput) =>
    send<CrossClassUnit>("PUT", `/schools/${schoolId}/cross-class-units/${id}`, input),
  deleteCrossClassUnit: (id: string) => sendNoContent("DELETE", `/cross-class-units/${id}`),

  previewImport: (schoolId: string, file: File, weekFrom: number, weekTo: number) =>
    upload<ImportPreview>(`/schools/${schoolId}/import/preview`, file, weekFrom, weekTo),
  applyImport: (schoolId: string, file: File, weekFrom: number, weekTo: number) =>
    upload<Record<string, number>>(`/schools/${schoolId}/import/apply`, file, weekFrom, weekTo),

  validate: (schoolId: string) => send<ValidationReport>("GET", `/schools/${schoolId}/validation`),

  listPlans: (schoolId: string) => send<PlanSummary[]>("GET", `/schools/${schoolId}/plans`),
  /** Starts a run, or joins the one already going. */
  individualPlans: (schoolId: string) =>
    send<TuitionSummary>("GET", `/schools/${schoolId}/individual-plans`),

  startGeneration: (schoolId: string) =>
    send<Generation>("POST", `/schools/${schoolId}/plans/generate`),

  generationStatus: (schoolId: string) =>
    send<Generation>("GET", `/schools/${schoolId}/plans/generation`),

  /** Stops a run. Nothing is kept from it — FET answers only on finishing. */
  cancelGeneration: (schoolId: string) =>
    send<Generation>("DELETE", `/schools/${schoolId}/plans/generation`),

  currentPlan: (schoolId: string) => send<Timetable>("GET", `/schools/${schoolId}/plans/current`),
  plan: (schoolId: string, planId: string) =>
    send<Timetable>("GET", `/schools/${schoolId}/plans/${planId}`),
  teacherGaps: (schoolId: string) =>
    send<TeacherGaps[]>("GET", `/schools/${schoolId}/plans/current/gaps`),
  makePlanCurrent: (schoolId: string, planId: string) =>
    sendNoContent("POST", `/schools/${schoolId}/plans/${planId}/current`),
  renamePlan: (schoolId: string, planId: string, name: string) =>
    sendNoContent("PUT", `/schools/${schoolId}/plans/${planId}`, { name }),
  /** Refused (409) for the school's current plan. */
  deletePlan: (schoolId: string, planId: string) =>
    sendNoContent("DELETE", `/schools/${schoolId}/plans/${planId}`),
  /**
   * Fits a version to today's school, moving as little as it can (REPLAN.md).
   * Runs like a generation: the answer is the run, followed by generationStatus.
   */
  replanPlan: (schoolId: string, planId: string) =>
    send<Generation>("POST", `/schools/${schoolId}/plans/${planId}/replan`),
  /** What moved between a version and the one it was re-planned from. */
  planChanges: (schoolId: string, planId: string) =>
    send<PlanChanges>("GET", `/schools/${schoolId}/plans/${planId}/changes`),
  /** Copies a version for editing by hand and makes the copy current. */
  startEditing: (schoolId: string, planId: string) =>
    send<{ id: string; name: string }>("POST", `/schools/${schoolId}/plans/${planId}/edit`),
  editPlan: (schoolId: string, planId: string, edit: PlanEdit) =>
    send<EditDone>("POST", `/schools/${schoolId}/plans/${planId}/edits`, edit),
  /** Every hour and swap for a picked lesson, each judged as if done. */
  previewEdit: (schoolId: string, planId: string, lesson: string) =>
    send<EditPreview>("POST", `/schools/${schoolId}/plans/${planId}/preview`, { lesson }),
  roomsFor: (schoolId: string, planId: string, lesson: string) =>
    send<RoomChoice[]>(
      "GET",
      `/schools/${schoolId}/plans/${planId}/rooms?lesson=${encodeURIComponent(lesson)}`,
    ),
};
