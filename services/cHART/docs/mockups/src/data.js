"use strict";
// Invented data, the same on every page. Nothing here comes from a real
// person: an imaginary athlete, a seeded random generator and the formulas
// proposed in the metrics research (issue #7). "Today" is fixed.

// ---- Days: whole numbers since 1970-01-01, so arithmetic is plain --------
const dn = (iso) => Math.round(Date.parse(iso + "T00:00:00Z") / 864e5);
const isoOf = (d) => new Date(d * 864e5).toISOString().slice(0, 10);
const dow = (d) => (d + 3) % 7; // 0 = Monday
const monday = (d) => d - dow(d);
const range = (from, to) => Array.from({ length: Math.max(0, to - from + 1) }, (_, i) => from + i);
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
// On a bike the same effort shows a lower heart rate, so it has its own limits.
const ATHLETE = { rest: 50, max: 190, threshold: 170, thresholdPace: 290 };
const ON_BIKE = { rest: 50, max: 184, threshold: 162 };
const athlete = (sport) => (sport === "bike" ? ON_BIKE : ATHLETE);
const ZONE_PCT = [0.5, 0.6, 0.7, 0.8, 0.9]; // of heart-rate reserve
const ZONE_NAMES = ["Bardzo lekko", "Lekko", "Umiarkowanie", "Próg", "Maksymalnie"];
const zoneFloors = (a) => ZONE_PCT.map((p) => Math.round(a.rest + p * (a.max - a.rest)));
const weight = (hr, a) => {
  const x = Math.max(0, (hr - a.rest) / (a.max - a.rest));
  return x * Math.exp(1.92 * x);
};
for (const a of [ATHLETE, ON_BIKE]) a.hour = weight(a.threshold, a);
const loadOf = (min, hr, sport = "run") => (100 * min * weight(hr, athlete(sport))) / (60 * athlete(sport).hour);

// ---- Workouts ------------------------------------------------------------
// Running and cycling are planned; the rest is only recorded and counted.
const SPORTS = {
  run: { name: "Bieg", garmin: "Bieganie", color: "#2563eb", moves: true },
  bike: { name: "Rower", garmin: "Kolarstwo", color: "#d97706", moves: true },
  gym: { name: "Siła", garmin: "Trening siłowy", color: "#0d9488" },
  ball: { name: "Siatkówka", garmin: "Siatkówka", color: "#a855f7" },
};
const seg = (label, min, hr, pace, target) => ({ label, min, hr, pace, target });
function workout(kind, o) {
  const w = { kind, ...o };
  w.min = w.segs.reduce((s, x) => s + x.min, 0);
  w.load = w.kind === "gym" ? 22 : w.segs.reduce((s, x) => s + loadOf(x.min, x.hr, w.sport), 0);
  return w;
}
const EASY_TARGET = "tętno poniżej 148", EASY_RIDE = "tętno poniżej 140";
const easy = (min) => workout("easy", {
  sport: "run", title: "Spokojny bieg", purpose: "Wytrzymałość", importance: "Opcjonalny",
  segs: [seg("Bieg ciągły", min, 139, 345, EASY_TARGET)],
});
const long = (min) => workout("long", {
  sport: "run", title: "Długi bieg", purpose: "Wytrzymałość na dystansie", importance: "Kluczowy",
  segs: [seg("Bieg ciągły", min, 141, 340, EASY_TARGET)],
});
const ride = (min) => workout("ride", {
  sport: "bike", title: "Spokojny rower", purpose: "Objętość bez obciążania nóg", importance: "Opcjonalny",
  segs: [seg("Jazda ciągła", min, 126, 137, EASY_RIDE)],
});
const longRide = (min) => workout("long-ride", {
  sport: "bike", title: "Długi rower", purpose: "Wytrzymałość na rowerze", importance: "Kluczowy",
  segs: [seg("Jazda ciągła", min, 128, 133, EASY_RIDE)],
});
const gym = () => workout("gym", { sport: "gym", title: "Siła ogólna", segs: [seg("Ćwiczenia", 40, 112, null, "")] });
const ball = () => workout("ball", { sport: "ball", title: "Siatkówka", segs: [seg("Gra", 75, 128, null, "")] });
/** Warm-up, n × min with rests, cool-down. `again(n)` is the same with fewer,
    `brief(n)` also with a shorter warm-up and cool-down. */
function repeats(kind, o, n, min, rest, [warm, cool] = [15, 10]) {
  const on = o.sport === "bike", edge = (label, m) => (on ? seg(label, m, 120, 140, EASY_RIDE) : seg(label, m, 134, 355, EASY_TARGET));
  const segs = [edge("Rozgrzewka", warm)];
  for (let i = 1; i <= n; i++) {
    segs.push(seg(`${o.rep} ${i}`, min, o.hr, o.pace, o.target));
    if (i < n) segs.push(on ? seg("Lekkie kręcenie między powtórzeniami", rest, 130, 150, "swobodnie") : seg("Trucht między powtórzeniami", rest, 142, 390, "swobodnie"));
  }
  segs.push(edge("Schłodzenie", cool));
  return workout(kind, { importance: "Kluczowy", hard: true, reps: [n, min], segs, again: (k) => repeats(kind, o, k, min, rest, [warm, cool]), brief: (k) => repeats(kind, o, k, min, rest, [10, 5]), ...o, title: `${o.name} ${n} × ${min} min` });
}
const tempo = (n, m) => repeats("tempo", { sport: "run", name: "Próg", purpose: "Podniesienie progu", rep: "Próg", hr: 168, pace: 292, target: "4:48–4:56 /km" }, n, m, 2);
const steady = (n, m) => repeats("tempo", { sport: "run", name: "Tuż pod progiem", purpose: "Dużo pracy, mało zmęczenia", rep: "Próg", hr: 164, pace: 300, target: "4:56–5:04 /km" }, n, m, 1);
const racePace = (n, m) => repeats("race-pace", { sport: "run", name: "Tempo startowe", purpose: "Oswojenie tempa startu", rep: "Tempo", hr: 166, pace: 298, target: "4:55–5:02 /km" }, n, m, 3);
const fast = (n, m) => repeats("intervals", { sport: "run", name: "Interwały", purpose: "Wydolność", rep: "Interwał", hr: 177, pace: 268, target: "4:24–4:32 /km" }, n, m, 2);
// No power meter: heart rate for the threshold, effort for short repeats.
const rideTempo = (n, m) => repeats("tempo", { sport: "bike", name: "Próg na rowerze", purpose: "Podniesienie progu, lżej dla nóg", rep: "Próg", hr: 159, pace: 112, target: "tętno 155–163" }, n, m, 3);
const rideFast = (n, m) => repeats("intervals", { sport: "bike", name: "Interwały na rowerze", purpose: "Wydolność, lżej dla nóg", rep: "Interwał", hr: 168, pace: 102, target: "wysiłek 8 na 10" }, n, m, 3);
/** The longest version that fits the day. When even the first is too long, its
    brief form with as many repeats as fit: one always does in half an hour. */
const fit = (make, options, level, limit) => {
  const fits = (w) => w.min <= limit, first = make(...options[0]);
  return options.slice(0, Math.max(0, level) + 1).map((o) => make(...o)).filter(fits).at(-1)
    ?? range(1, first.reps[0]).map(first.brief).filter(fits).at(-1);
};
const TEMPO_STEPS = [[3, 6], [3, 7], [3, 8], [3, 9], [3, 10], [4, 8], [3, 12], [4, 10]];
const STEADY_STEPS = [[4, 6], [4, 7], [4, 8], [5, 7], [5, 8]];
const FAST_STEPS = [[4, 3], [5, 3], [6, 3], [5, 4], [6, 4]];
const PACE_STEPS = [[2, 10], [3, 10], [3, 12], [3, 15]];
const RIDE_STEPS = [[2, 10], [3, 8], [3, 10], [3, 12], [3, 14]];
const RIDE_FAST_STEPS = [[4, 4], [5, 4], [6, 4]];

// ---- The plan: PLANNING §5.2 in miniature --------------------------------
const PLAN_START = dn("2027-01-04");
const weekOf = (d) => Math.floor((d - PLAN_START) / 7) + 1;
const weekStart = (w) => PLAN_START + 7 * (w - 1);
const NOW = weekOf(TODAY);
const METHODS = {
  pyramid: { name: "Piramida", when: "Domyślna: na co dzień i na start", split: [80, 15, 5], days: "3–6 dni w tygodniu",
    idea: "Dużo spokojnego ruchu, co tydzień długi trening i jeden lub dwa mocniejsze dni, głównie na progu. Bez startu idzie cyklami: trzy tygodnie rosną, czwarty jest lżejszy.",
    plus: "Wybacza opuszczone treningi: większość tygodnia można przesunąć albo pominąć.", minus: "Przy krótkich startach i dużym stażu inne metody mogą dać więcej." },
  steady: { name: "Stały próg", when: "Mało czasu, bez daty", split: [75, 25, 0], days: "4–6 dni w tygodniu",
    idea: "Ten sam tydzień w kółko: dwa treningi tuż pod progiem, reszta spokojnie. Bez faz i bez lżejszych tygodni.",
    plus: "Najprostszy do utrzymania; dużo efektu z godziny.", minus: "Nie szykuje formy na konkretny dzień. Popularny, ale słabo zbadany." },
  polarized: { name: "80/20", when: "Pięć i więcej treningów", split: [80, 5, 15], days: "5–7 dni w tygodniu",
    idea: "Cztery treningi na pięć są naprawdę spokojne, piąty naprawdę mocny: krótkie interwały zamiast progu. Środek się omija.",
    plus: "Wyraźny podział: wiadomo, kiedy odpuścić, a kiedy cisnąć.", minus: "Przy trzech treningach w tygodniu mocnego wychodzi za mało. Interwały źle mierzy tętno z nadgarstka." },
};
const DEFAULT_PLAN = { goal: null, method: "pyramid", sports: "both", limits: [0, 75, 60, 75, 0, 150, 120] };
// distance in km: [expected minutes, name]
const EVENTS = {
  run: { 5: [24, "5 km"], 10: [50, "10 km"], 21: [105, "Półmaraton"], 42: [225, "Maraton"] },
  bike: { 60: [140, "60 km"], 100: [235, "100 km"], 150: [370, "150 km"] },
};
const eventWorkout = (g) => {
  const [min, name] = EVENTS[g.sport][g.km];
  return workout("race", { sport: g.sport, title: `Start: ${name.toLowerCase()}`, purpose: "Cel planu", importance: "Kluczowy", hard: true,
    segs: [seg(name, min, g.sport === "run" ? 168 : 148, (min * 60) / g.km, "równo od początku")] });
};
/** Cycles without an end; phases counted back from an event; the past stays. */
function phasesOf(cfg) {
  const cycle = (k, to = 4 * k) => ({ name: `Cykl ${k}`, from: 4 * k - 3, to, about: k % 2 ? "Jeden mocniejszy dzień w tygodniu." : "Dwa mocniejsze dni w tygodniu." });
  if (!cfg.goal) {
    return cfg.method === "steady"
      ? [cycle(1), cycle(2), cycle(3, NOW), { name: "Stały tydzień", from: NOW + 1, to: 16, about: "Ten sam tydzień, bez faz." }]
      : [1, 2, 3, 4].map((k) => cycle(k));
  }
  const end = weekOf(cfg.goal.day), n = end - NOW, tail = Math.min(4, n), build = Math.max(0, Math.min(4, n - 8)), base = n - tail - build;
  const out = [cycle(1), cycle(2), cycle(3, NOW)];
  let from = NOW + 1;
  for (const [name, weeks, about] of [["Baza", base, "Jeden mocniejszy dzień; rośnie długi trening."], ["Budowa", build, "Dwa mocniejsze dni; dłuższa praca na progu."],
    ["Faza startowa", Math.max(0, tail - 2), "Tempo startowe i dłuższe odcinki."], ["Świeżość", Math.min(2, tail), "Ta sama intensywność, dużo mniej objętości."]]) {
    if (weeks > 0) { out.push({ name, from, to: from + weeks - 1, about }); from += weeks; }
  }
  return out;
}
const phaseIn = (phases, w) => phases.find((p) => w >= p.from && w <= p.to);
const isLight = (w, phase) => w % 4 === 0 && /^(Cykl|Baza|Budowa)/.test(phase.name);
/** Which day holds what: the longest day the ride, the next one the long run. */
function assign(limits, sports) {
  const free = range(0, 6).filter((i) => limits[i] > 0);
  const byLength = [...free].sort((a, b) => limits[b] - limits[a] || b - a);
  const gap = (a, b) => Math.min(Math.abs(a - b), 7 - Math.abs(a - b));
  const longs = sports === "both" && free.length > 3 ? byLength.slice(0, 2) : byLength.slice(0, 1);
  const rest = free.filter((i) => !longs.includes(i));
  const first = rest.find((i) => longs.every((l) => gap(i, l) > 1)) ?? rest[0];
  const second = rest.find((i) => i !== first && gap(i, first) > 1 && longs.every((l) => gap(i, l) > 1));
  return { longs, first, second, rest };
}
/** One week as seven slots, Monday first; an empty slot is a rest day. */
function planWeek(w, cfg, scale = 1) {
  const phase = phaseIn(phasesOf(cfg), w), { limits, sports, method, goal } = cfg, days = Array(7).fill(null);
  const light = isLight(w, phase), steadyNow = method === "steady" && w > NOW, taper = phase.name === "Świeżość";
  // Building weeks grow by 4% up to one and a half times the start.
  const grown = range(1, (steadyNow ? NOW : w) - 1).filter((k) => k % 4).length;
  let m = Math.min(1.5, 1.04 ** grown) * scale;
  if (light) m *= 0.7;
  if (taper) m *= w === phase.to ? 0.45 : 0.7;
  const level = Math.floor(grown * 0.6), slot = assign(limits, sports);
  const only = sports === "both" ? null : sports;
  // What the hard days hold is all that the methods differ in.
  let two = steadyNow || /Budowa|Faza/.test(phase.name) || (/Cykl/.test(phase.name) && Number(phase.name.slice(5)) % 2 === 0 && !light);
  let hardSports = [only || "run", only || "bike"];
  if (method === "polarized" && w > NOW) { two = false; if (!only && w % 2 === 0) hardSports = ["bike"]; }
  const make = (sport, limit) => {
    const run = sport === "run", at = light || taper || scale < 1 ? 0 : level;
    if (steadyNow) return run ? fit(steady, STEADY_STEPS, 2, limit) : fit(rideTempo, RIDE_STEPS, 2, limit);
    if (method === "polarized" && w > NOW) return run ? fit(fast, FAST_STEPS, at, limit) : fit(rideFast, RIDE_FAST_STEPS, at, limit);
    if (run && goal?.sport === "run" && /Faza|Świeżość/.test(phase.name)) return fit(racePace, PACE_STEPS, at, limit);
    return run ? fit(tempo, TEMPO_STEPS, at, limit) : fit(rideTempo, RIDE_STEPS, at, limit);
  };
  days[slot.first] = make(hardSports[0], limits[slot.first]);
  if (two && slot.second != null) days[slot.second] = only === "run" && !steadyNow ? fit(fast, FAST_STEPS, light ? 0 : level - 3, limits[slot.second]) : make(hardSports[1], limits[slot.second]);

  const round5 = (x) => Math.round(x / 5) * 5, clamp = (x, lo, hi) => Math.max(Math.min(lo, hi), Math.min(hi, round5(x)));
  const left = { run: (only ? 245 : 145) * m, bike: (only ? 245 : 105) * m };
  days.forEach((x) => { if (x) left[x.sport] -= x.load; });
  const longRun = (limit) => long(clamp(78 * m, 40, limit));
  const open = slot.rest.filter((i) => !days[i]);
  let next = days.some((x) => x?.sport === "bike") ? "run" : "bike";
  const easies = open.map((i) => { const sport = only || (hardSports[1] ? next : "run"); next = next === "run" ? "bike" : "run"; return [i, sport]; });
  const [rideDay, runDay] = slot.longs;
  if (only !== "bike") { const i = only ? rideDay : runDay ?? rideDay; days[i] = longRun(limits[i]); left.run -= days[i].load; }
  const perMin = { run: easy(60).load / 60, bike: ride(60).load / 60 };
  const runs = easies.filter(([, s]) => s === "run").length, rides = easies.length - runs;
  easies.forEach(([i, s]) => {
    const share = s === "run" ? left.run / runs : only ? (left.bike * 0.5) / rides : 50 * perMin.bike * m;
    days[i] = (s === "run" ? easy : ride)(clamp(share / perMin[s], 30, Math.min(75, limits[i])));
    if (s === "bike") left.bike -= days[i].load;
  });
  if (only === "bike" || (!only && runDay != null)) days[rideDay] = longRide(clamp(left.bike / perMin.bike, 60, limits[rideDay]));

  if (goal && w === weekOf(goal.day)) {
    const at = dow(goal.day);
    range(0, 6).forEach((i) => { if (i >= at || i === at - 1) days[i] = null; else if (days[i]?.kind.startsWith("long")) days[i] = null; });
    days[at] = eventWorkout(goal);
  }
  return days;
}
const weekLoad = (days, sport) => days.reduce((s, x) => s + (x && (!sport || x.sport === sport) ? x.load : 0), 0);
// After the illness in week 6 the next one was accepted at 80%.
const buildPlan = (cfg) => range(1, phasesOf(cfg).at(-1).to).map((w) => planWeek(w, cfg, w === 7 ? 0.8 : 1));
// What the plan page rebuilds; the other pages show the default.
let PHASES = phasesOf(DEFAULT_PLAN), PLAN = buildPlan(DEFAULT_PLAN);
/** A new goal or method replaces only the weeks ahead. */
function rebuild(cfg) {
  const past = PLAN.slice(0, NOW);
  PHASES = phasesOf(cfg);
  PLAN = [...past, ...range(NOW + 1, PHASES.at(-1).to).map((w) => planWeek(w, cfg))];
}
const planEnd = () => weekStart(PLAN.length) + 6;
const inPlan = (w) => w >= 1 && w <= PLAN.length;
const phaseText = (w) => {
  const p = phaseIn(PHASES, w);
  return `${p.name}, tydzień ${w - p.from + 1}${/Cykl/.test(p.name) ? " z 4" : ` z ${p.to - p.from + 1}`}${isLight(w, p) ? ", lżejszy" : ""}`;
};
const plannedOn = (d) => (inPlan(weekOf(d)) ? PLAN[weekOf(d) - 1][dow(d)] : null);

// ---- What was done -------------------------------------------------------
// The history came from a Strava archive on this day, later ones by its API
// (drawn as if Q22 were answered with a yes).
const ARCHIVE_DAY = dn("2027-02-07");
const STATUS = {
  done: { icon: "✓", name: "Wykonany", cls: "ok" },
  partial: { icon: "◐", name: "Częściowo", cls: "warn" },
  replaced: { icon: "⇄", name: "Zastąpiony", cls: "warn" },
  missed: { icon: "✕", name: "Opuszczony", cls: "bad" },
  extra: { icon: "+", name: "Poza planem", cls: "mute" },
  planned: { icon: "○", name: "Zaplanowany", cls: "mute" },
};
const DEVIATIONS = {
  "2027-01-21": "missed", "2027-02-10": "missed", "2027-02-11": "missed", "2027-02-13": "missed", "2027-02-14": "missed",
  "2027-02-18": "partial", "2027-03-03": "replaced", "2027-03-09": "missed",
};
const STRAVA_TITLES = {
  easy: ["Rozruch przed pracą", "Spokojnie, bez zegarka na oczach", "Lekko po wczoraj"],
  long: ["Długie niedzielne", "Długo i spokojnie", "Niedziela w deszczu"],
  ride: ["Kręcenie nogami", "Rower zamiast kanapy"],
  "long-ride": ["Sobota na dwóch kołach", "Długo i pod wiatr"],
  tempo: ["Próg, weszło", "Mocny dzień"],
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
  // Slower a year ago: the point of the pace trend. Days differ a little.
  const paceFactor = w.sport === "run" && w.kind !== "race" ? (1 + Math.max(0, (TODAY - day) / 365) * 0.06) * (1 + noise(day, 5) * 0.02) : 1;
  const st = makeStream(day, w, noise(day, 3) * 3, paceFactor);
  const noHr = o.noHr || false, moves = SPORTS[w.sport].moves;
  const load = w.kind === "gym" ? 22 : noHr ? w.load : st.hr.reduce((s, hr) => s + loadOf(0.25, hr, w.sport), 0);
  const early = moves ? (dow(day) >= 5 ? 8 : 6) : 19;
  const sources = o.sources || (moves ? ["garmin", "strava"] : ["garmin"]);
  const titles = STRAVA_TITLES[w.kind];
  const own = sources.includes("strava") && titles ? titles[Math.floor(rnd(day, 21) * titles.length)] : null;
  const a = {
    id: isoOf(day) + (o.suffix || ""), day, workout: w, sport: w.sport, kind: w.kind,
    title: own || w.title, garminTitle: SPORTS[w.sport].garmin,
    start: `${early}:${String(Math.floor(rnd(day, 31) * 50) + 10).padStart(2, "0")}`,
    sec: w.min * 60, dist: moves ? st.dist[st.dist.length - 1] : 0,
    avgHr: noHr ? null : Math.round(st.hr.reduce((x, y) => x + y, 0) / st.hr.length),
    maxHr: noHr ? null : Math.max(...st.hr),
    load, estimated: noHr || w.kind === "gym", sources, stream: st,
    status: o.status || "extra", plan: o.plan || null, maybeDuplicate: o.maybeDuplicate || null,
  };
  ACTIVITIES.push(a);
  return a;
}
// All-out runs, so that the best times have something to show.
const trial = (km, min, hr) => workout("race", { sport: "run", title: `Bieg na ${km} km`, segs: [seg(`${km} km`, min, hr, (min * 60) / km / 1.01, "")] });
const TRIALS = { "2026-05-03": trial(5, 24, 176), "2026-09-20": trial(10, 49, 173), "2026-12-06": trial(5, 23.5, 177) };
// Before the plan: less regular, more cycling in summer, a break in November.
for (let d = FIRST_DAY; d < PLAN_START; d++) {
  const month = +isoOf(d).slice(5, 7), summer = month >= 5 && month <= 9;
  if (TRIALS[isoOf(d)]) { record(d, TRIALS[isoOf(d)]); continue; }
  const f = month === 11 ? 0.6 : 0.8 + 0.25 * Math.sin((d - FIRST_DAY) / 60);
  if (rnd(d, 1) < (month === 11 ? 0.4 : 0.14)) continue;
  const m = (x) => Math.max(20, Math.round((x * f * (0.9 + rnd(d, 2) * 0.2)) / 5) * 5);
  const w = [rnd(d, 6) < 0.3 ? ball() : null, easy(m(50)), summer ? ride(m(70)) : null, rnd(d, 4) < 0.6 ? tempo(3, 6) : easy(m(45)),
    rnd(d, 5) < 0.5 ? gym() : null, longRide(m(summer ? 120 : 65)), long(m(82))][dow(d)];
  if (w) record(d, w);
}
for (let d = PLAN_START; d < TODAY; d++) {
  const p = plannedOn(d), how = DEVIATIONS[isoOf(d)];
  if (!p) {
    const ill = weekOf(d) === 6;
    if (!ill && dow(d) === 4 && rnd(d, 5) < 0.6) record(d, gym());
    if (!ill && dow(d) === 0 && rnd(d, 6) < 0.3) record(d, ball());
  } else if (how === "missed") continue;
  else if (how === "replaced") record(d, ball(), { status: "replaced", plan: p });
  else if (how === "partial") record(d, p.again(p.reps[0] - 1), { status: "partial", plan: p });
  else record(d, p, { status: "done", plan: p });
}
// A ride recorded by a second device, close to the watch's but not close
// enough to be merged without asking.
record(dn("2027-02-27"), ride(80), {
  suffix: "-b", sources: ["strava"], noHr: true, maybeDuplicate: "2027-02-27",
});
ACTIVITIES.sort((a, b) => a.day - b.day || (a.id < b.id ? -1 : 1));
const BY_DAY = new Map();
ACTIVITIES.forEach((a) => BY_DAY.set(a.day, [...(BY_DAY.get(a.day) || []), a]));
const activitiesOn = (d) => BY_DAY.get(d) || [];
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
    const p = d >= TODAY && weekOf(d) <= plan.length ? plan[weekOf(d) - 1][dow(d)] : null;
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
    bed: off ? null : Math.round((dow(d) === 4 || dow(d) === 5 ? 20 : -25) + noise(d, 15) * 38), // minutes after midnight
    rhr: off ? null : Math.round(53.5 - trend * 3.5 + noise(d, 12) * 2.6 + ill * 6),
    stress: off ? null : Math.round(31 - trend * 3 + noise(d, 13) * 9 + ill * 14),
    battery: off ? null : Math.round(Math.min(98, 78 + trend * 4 + noise(d, 16) * 16 - ill * 30)), // the morning's highest
    // Today is not over, so it has no step count yet.
    steps: off || d === TODAY ? null : Math.round((6800 + (trained ? 4600 : 0) + noise(d, 14) * 2600) * (ill ? 0.4 : 1)),
  });
}
// Garmin renews VO₂max only after a run; between runs the last one stands.
let vo2 = 46;
HEALTH.forEach((h, i) => {
  const ran = activitiesOn(h.day).some((a) => a.sport === "run");
  if (ran) vo2 = Math.round(46 + (3.5 * i) / HEALTH.length + noise(h.day, 17) * 0.5);
  h.vo2 = vo2;
});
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
  // Two marks, not one score. HRV would be a third, if Garmin returns any.
  return [one("rhr", "Tętno spoczynkowe", true), one("sleep", "Sen", false)];
}
