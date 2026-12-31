"use strict";
// Invented data, the same on every page. Nothing here comes from a real
// person: an imaginary athlete, a seeded random generator and the formulas
// proposed in the metrics research (issue #7). "Today" is fixed.

// ---- Days: whole numbers since 1970-01-01, so arithmetic is plain --------
const dn = (iso) => Math.round(Date.parse(iso + "T00:00:00Z") / 864e5);
const isoOf = (d) => new Date(d * 864e5).toISOString().slice(0, 10);
const dow = (d) => (d + 3) % 7; // 0 = Monday
const monday = (d) => d - dow(d);
const TODAY = dn("2027-03-11");
const FIRST_DAY = dn("2025-11-03");

// ---- Repeatable randomness ----------------------------------------------
function rnd(day, salt) {
  let t = (day * 7919 + salt * 104729 + 0x6d2b79f5) | 0;
  t = Math.imul(t ^ (t >>> 15), t | 1);
  t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
  return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
}
const noise = (day, salt) => rnd(day, salt) + rnd(day, salt + 50) + rnd(day, salt + 90) - 1.5;

// ---- The athlete, and load: TRIMP, one hour at threshold = 100 -----------
const ATHLETE = { rest: 50, max: 190, threshold: 170, thresholdPace: 290 };
const ZONE_PCT = [0.5, 0.6, 0.7, 0.8, 0.9]; // of heart-rate reserve
const ZONE_NAMES = ["Bardzo lekko", "Lekko", "Umiarkowanie", "Próg", "Maksymalnie"];
const zoneFloors = (a) => ZONE_PCT.map((p) => Math.round(a.rest + p * (a.max - a.rest)));
const weight = (hr) => {
  const x = Math.max(0, (hr - ATHLETE.rest) / (ATHLETE.max - ATHLETE.rest));
  return x * Math.exp(1.92 * x);
};
const loadOf = (min, hr) => (100 * min * weight(hr)) / (60 * weight(ATHLETE.threshold));

// ---- Workouts ------------------------------------------------------------
const SPORTS = {
  run: { name: "Bieg", color: "#2563eb" },
  bike: { name: "Rower", color: "#d97706" },
  gym: { name: "Siła", color: "#0d9488" },
};
const seg = (label, min, hr, pace, target) => ({ label, min, hr, pace, target });
function workout(kind, o) {
  const w = { kind, ...o };
  w.min = w.segs.reduce((s, x) => s + x.min, 0);
  w.load = w.kind === "gym" ? 22 : w.segs.reduce((s, x) => s + loadOf(x.min, x.hr), 0);
  return w;
}
const EASY_TARGET = "tętno poniżej 148";
const easy = (min) => workout("easy", {
  sport: "run", title: "Spokojny bieg", purpose: "Wytrzymałość", importance: "Uzupełniający",
  segs: [seg("Bieg ciągły", min, 139, 345, EASY_TARGET)],
});
const long = (min) => workout("long", {
  sport: "run", title: "Długi bieg", purpose: "Wytrzymałość na dystansie", importance: "Kluczowy",
  segs: [seg("Bieg ciągły", min, 141, 340, EASY_TARGET)],
});
const bike = (min) => workout("bike", {
  sport: "bike", title: "Spokojny rower", purpose: "Objętość bez obciążania nóg", importance: "Uzupełniający",
  segs: [seg("Jazda ciągła", min, 128, 133, "tętno poniżej 140")],
});
const gym = () => workout("gym", {
  sport: "gym", title: "Siła ogólna", purpose: "Siła i stabilizacja", importance: "Uzupełniający",
  segs: [seg("Ćwiczenia", 40, 112, null, "wysiłek 5 na 10")],
});
function repeats(kind, o, n, min, hr, pace, target, rest) {
  const segs = [seg("Rozgrzewka", 15, 134, 355, EASY_TARGET)];
  for (let i = 1; i <= n; i++) {
    segs.push(seg(`${o.rep} ${i}`, min, hr, pace, target));
    if (i < n) segs.push(seg("Przerwa w truchcie", rest, 142, 390, "swobodnie"));
  }
  segs.push(seg("Schłodzenie", 10, 134, 360, EASY_TARGET));
  return workout(kind, { sport: "run", importance: "Kluczowy", hard: true, reps: [n, min], segs, ...o });
}
const tempo = (n, m) => repeats("tempo",
  { title: `Próg ${n} × ${m} min`, purpose: "Podniesienie progu", rep: "Próg" },
  n, m, 168, 292, "4:48–4:56 /km", 2);
const racePace = (n, m) => repeats("race-pace",
  { title: `Tempo startowe ${n} × ${m} min`, purpose: "Oswojenie tempa startu", rep: "Tempo" },
  n, m, 166, 298, "4:55–5:02 /km", 3);
const hard = (n, m) => repeats("intervals",
  { title: `Interwały ${n} × ${m} min`, purpose: "Wydolność", rep: "Interwał" },
  n, m, 177, 268, "4:24–4:32 /km", 2);
const race = () => workout("race", {
  sport: "run", title: "Start: półmaraton", purpose: "Cel planu", importance: "Kluczowy", hard: true,
  segs: [seg("Półmaraton", 105, 170, 298, "4:58 /km")],
});

// ---- The plan: 16 weeks to a half marathon ("Piramida") -------------------
const PLAN_START = dn("2027-01-04");
const RACE_DAY = dn("2027-04-25");
const PHASES = [
  { name: "Baza", from: 1, to: 8, about: "Jeden mocniejszy dzień; rośnie długi bieg." },
  { name: "Budowa", from: 9, to: 12, about: "Dwa mocniejsze dni; dłuższa praca na progu." },
  { name: "Faza startowa", from: 13, to: 14, about: "Tempo startowe i dłuższe odcinki." },
  { name: "Świeżość", from: 15, to: 16, about: "Ta sama intensywność, dużo mniej objętości." },
];
const phaseOf = (week) => PHASES.find((p) => week >= p.from && week <= p.to);
const LIGHT_WEEKS = [4, 8, 12];
// [target load, long run in minutes, Tuesday, Thursday]
const RECIPE = [
  [230, 80, tempo(3, 6)], [239, 85, tempo(3, 7)], [249, 90, tempo(3, 8)], [175, 70, tempo(3, 5)],
  [259, 95, tempo(3, 8)], [269, 100, tempo(3, 9)], [280, 105, tempo(3, 10)], [196, 75, tempo(2, 8)],
  [291, 105, tempo(3, 10), hard(5, 3)], [303, 110, tempo(4, 8), hard(6, 3)],
  [315, 115, tempo(3, 12), hard(5, 4)], [220, 85, tempo(2, 10)],
  [328, 120, racePace(3, 12), hard(5, 4)], [320, 110, racePace(3, 15), hard(5, 3)],
  [235, 80, racePace(2, 12), hard(4, 3)], [0, 0, racePace(2, 10)],
];
/** One week as seven slots, Monday first; an empty slot is a rest day. */
function planWeek(week, scale = 1) {
  const [target, longMin, tue, thu] = RECIPE[week - 1];
  if (week === 16) return [null, tue, easy(35), easy(45), null, easy(30), race()];
  const days = [null, tue, null, thu || easy(40), LIGHT_WEEKS.includes(week) || week === 15 ? null : gym(), null, long(longMin)];
  const fixed = days.reduce((s, w) => s + (w ? w.load : 0), 0);
  const k = Math.max(0.55, (target * scale - fixed) / (easy(45).load + bike(75).load));
  const round5 = (m) => Math.round(m / 5) * 5;
  days[2] = easy(round5(45 * k));
  days[5] = bike(round5(75 * k));
  return days;
}
const weekLoad = (days) => days.reduce((s, w) => s + (w ? w.load : 0), 0);
const PLAN = Array.from({ length: 16 }, (_, i) => planWeek(i + 1));
const weekOf = (d) => Math.floor((d - PLAN_START) / 7) + 1;
const plannedOn = (d) => (d >= PLAN_START && d <= RACE_DAY ? PLAN[weekOf(d) - 1][dow(d)] : null);

// ---- What was done -------------------------------------------------------
// The imaginary owner imported a Strava archive on this day, so nothing
// after it can carry a Strava record.
const ARCHIVE_DAY = dn("2027-03-07");
const STATUS = {
  done: { icon: "✓", name: "Wykonany", cls: "ok" },
  partial: { icon: "◐", name: "Częściowo", cls: "warn" },
  replaced: { icon: "⇄", name: "Zastąpiony", cls: "warn" },
  missed: { icon: "✕", name: "Opuszczony", cls: "bad" },
  extra: { icon: "+", name: "Poza planem", cls: "mute" },
  planned: { icon: "○", name: "Zaplanowany", cls: "mute" },
};
const DEVIATIONS = {
  "2027-01-20": "missed", "2027-02-11": "missed", "2027-02-12": "missed", "2027-02-13": "missed",
  "2027-03-03": "replaced", "2027-03-04": "partial", "2027-03-06": "missed",
};
const STRAVA_TITLES = {
  easy: ["Rozruch przed pracą", "Spokojnie, bez zegarka na oczach", "Lekko po wczoraj"],
  long: ["Długie niedzielne", "Długo i spokojnie", "Niedziela w deszczu"],
  bike: ["Kręcenie nogami", "Rower zamiast kanapy"],
  tempo: ["Próg, weszło", "Mocny wtorek"],
  intervals: ["Interwały pod wiatr"],
};

/** Fifteen-second samples from the segments: heart rate lags, pace wobbles. */
function makeStream(day, w, hrShift, paceFactor) {
  const s = { t: [], hr: [], pace: [], dist: [], seg: [] };
  let hr = 92, dist = 0, t = 0, wob = 0;
  w.segs.forEach((x, si) => {
    for (let k = 0; k < x.min * 4; k++) {
      const goal = x.hr + hrShift + (t / 3600) * 2.5;
      hr += (goal - hr) * 0.22 + (rnd(day, t + 7) - 0.5) * 3;
      wob = wob * 0.85 + (rnd(day, t + 9) - 0.5) * 9;
      const pace = x.pace == null ? null : (x.pace + wob) * paceFactor;
      if (pace) dist += (15 / pace) * 1000;
      t += 15;
      s.t.push(t); s.hr.push(Math.round(hr)); s.pace.push(pace); s.dist.push(dist); s.seg.push(si);
    }
  });
  return s;
}
const ACTIVITIES = [];
function record(day, w, o = {}) {
  // Slower a year ago: the point of the pace trend.
  const paceFactor = w.sport === "run" ? 1 + Math.max(0, (TODAY - day) / 365) * 0.06 : 1;
  const st = makeStream(day, w, noise(day, 3) * 3, paceFactor);
  const noHr = o.noHr || false;
  const load = w.kind === "gym" ? 22 : noHr ? w.load : st.hr.reduce((s, hr) => s + loadOf(0.25, hr), 0);
  const early = dow(day) >= 5 ? 8 : 6;
  const sources = o.sources || (w.sport === "gym" || day > ARCHIVE_DAY ? ["garmin"] : ["garmin", "strava"]);
  const titles = STRAVA_TITLES[w.kind];
  const own = sources.includes("strava") && titles ? titles[Math.floor(rnd(day, 21) * titles.length)] : null;
  const a = {
    id: isoOf(day) + (o.suffix || ""), day, workout: w, sport: w.sport, kind: w.kind,
    title: own || w.title, garminTitle: w.sport === "run" ? "Bieganie" : w.sport === "bike" ? "Kolarstwo" : "Trening siłowy",
    start: `${early}:${String(Math.floor(rnd(day, 31) * 50) + 10).padStart(2, "0")}`,
    sec: w.min * 60, dist: w.sport === "gym" ? 0 : st.dist[st.dist.length - 1],
    avgHr: noHr ? null : Math.round(st.hr.reduce((x, y) => x + y, 0) / st.hr.length),
    maxHr: noHr ? null : Math.max(...st.hr),
    load, estimated: noHr || w.kind === "gym", sources, stream: st,
    status: o.status || "extra", plan: o.plan || null, maybeDuplicate: o.maybeDuplicate || null,
  };
  ACTIVITIES.push(a);
  return a;
}
// Before the plan: less regular, more cycling in summer, a break in November.
for (let d = FIRST_DAY; d < PLAN_START; d++) {
  const month = +isoOf(d).slice(5, 7), summer = month >= 5 && month <= 9;
  const f = month === 11 ? 0.6 : 0.8 + 0.25 * Math.sin((d - FIRST_DAY) / 60);
  if (rnd(d, 1) < (month === 11 ? 0.4 : 0.14)) continue;
  const m = (x) => Math.max(20, Math.round((x * f * (0.9 + rnd(d, 2) * 0.2)) / 5) * 5);
  const w = [null, easy(m(50)), summer ? bike(m(70)) : null, rnd(d, 4) < 0.6 ? tempo(3, 6) : easy(m(45)),
    rnd(d, 5) < 0.5 ? gym() : null, bike(m(summer ? 120 : 65)), long(m(82))][dow(d)];
  if (w) record(d, w);
}
for (let d = PLAN_START; d < TODAY; d++) {
  const p = plannedOn(d);
  if (!p) continue;
  const how = DEVIATIONS[isoOf(d)];
  if (how === "missed") continue;
  if (how === "replaced") record(d, bike(50), { status: "replaced", plan: p });
  else if (how === "partial") record(d, hard(3, 3), { status: "partial", plan: p });
  else record(d, p, { status: "done", plan: p });
}
// A ride recorded by a second device, close to the watch's but not close
// enough to be merged without asking.
record(dn("2027-02-27"), bike(45), {
  suffix: "-b", sources: ["strava"], noHr: true, maybeDuplicate: "2027-02-27",
});
ACTIVITIES.sort((a, b) => a.day - b.day || (a.id < b.id ? -1 : 1));
const activitiesOn = (d) => ACTIVITIES.filter((a) => a.day === d);
const activityById = (id) => ACTIVITIES.find((a) => a.id === id);
/** What became of a planned workout; "planned" from today on. */
function statusOf(d) {
  if (!plannedOn(d)) return null;
  if (d >= TODAY) return "planned";
  const a = activitiesOn(d).find((x) => x.plan);
  return a ? a.status : "missed";
}

// ---- Fitness, fatigue, form ----------------------------------------------
/** Folds daily load over 42 and 7 days. Form is the morning's. */
function curves(from, to, plan = PLAN) {
  const out = { fitness: [], fatigue: [], form: [] };
  let fit = 28, fat = 28;
  for (let d = FIRST_DAY; d <= to; d++) {
    const morning = fit - fat;
    const p = d >= TODAY && d <= RACE_DAY ? plan[weekOf(d) - 1][dow(d)] : null;
    const load = d < TODAY ? activitiesOn(d).reduce((s, a) => s + a.load, 0) : p ? p.load : 0;
    fit += (load - fit) / 42;
    fat += (load - fat) / 7;
    if (d >= from) { out.fitness.push(fit); out.fatigue.push(fat); out.form.push(morning); }
  }
  return out;
}

// ---- Nights and days -----------------------------------------------------
const NO_WATCH = ["2027-02-21", "2027-01-16", "2026-12-26", "2026-10-10", "2026-08-02"].map(dn);
const HEALTH = [];
for (let d = FIRST_DAY; d <= TODAY; d++) {
  const ill = d >= dn("2027-02-10") && d <= dn("2027-02-15") ? 1 : 0;
  const trend = (d - FIRST_DAY) / (TODAY - FIRST_DAY);
  const off = NO_WATCH.includes(d);
  const trained = activitiesOn(d).some((a) => a.sport === "run");
  HEALTH.push({
    day: d,
    sleep: off ? null : Math.round(428 + (dow(d) >= 5 ? 32 : 0) + noise(d, 11) * 48 + ill * 40),
    rhr: off ? null : Math.round(53.5 - trend * 3.5 + noise(d, 12) * 2.6 + ill * 6),
    hrv: off ? null : Math.round(56 + trend * 8 + noise(d, 13) * 9 - ill * 15),
    // Today is not over, so it has no step count yet.
    steps: off || d === TODAY ? null : Math.round((6800 + (trained ? 4600 : 0) + noise(d, 14) * 2600) * (ill ? 0.4 : 1)),
  });
}
const healthOn = (d) => HEALTH[d - FIRST_DAY] || null;
const mean = (v) => v.reduce((s, x) => s + x, 0) / v.length;
function lastDays(key, d, n) {
  const v = [];
  for (let k = d - n + 1; k <= d; k++) { const h = healthOn(k); if (h && h[key] != null) v.push(h[key]); }
  return v;
}
const average7 = (key, d) => { const v = lastDays(key, d, 7); return v.length >= 4 ? mean(v) : null; };
/** The usual range: the last 60 days, average ± half a standard deviation. */
function usual(key, d) {
  const v = lastDays(key, d, 60).map(Math.log);
  if (v.length < 14) return null;
  const m = mean(v), sd = Math.sqrt(mean(v.map((x) => (x - m) ** 2)));
  return [Math.exp(m - sd / 2), Math.exp(m + sd / 2)];
}
/** Only the unwelcome side counts as outside. */
function recovery(d) {
  const one = (key, name, badHigh) => {
    const avg = average7(key, d), band = usual(key, d), night = healthOn(d);
    if (avg == null || !band || !night || night[key] == null) return { key, name, state: "none", avg: null, band };
    const out = badHigh ? avg > band[1] : avg < band[0];
    return { key, name, state: out ? "out" : "ok", avg, band };
  };
  return [one("rhr", "Tętno spoczynkowe", true), one("hrv", "HRV", false), one("sleep", "Sen", false)];
}
