// The Today page (issue #29). The rules below are those of ../ASSISTANT.md in
// miniature, so that the form really answers; their numbers are the same.

// ---- The advisor: a request and what the app knows -> a proposal ----------
const GEAR = {
  shoes: { name: "Buty do biegania", sport: "run", on: ["flat", "hilly", "trail"] },
  treadmill: { name: "Bieżnia", sport: "run", on: ["indoor"] },
  road: { name: "Szosówka", sport: "bike", on: ["flat", "hilly"] },
  mtb: { name: "MTB", sport: "bike", on: ["flat", "hilly", "trail"] },
  trainer: { name: "Trenażer", sport: "bike", on: ["indoor"] },
};
const TERRAIN = { flat: "Płasko", hilly: "Górki", trail: "Teren", indoor: "W domu" };
const PLACE_TEXT = { flat: "po płaskim", hilly: "po górkach", trail: "w terenie", indoor: "pod dachem" };
const FEEL = { fresh: "Świeżo", normal: "Normalnie", tired: "Zmęczenie", ill: "Choroba lub ból" };
const WANT_NAME = { threshold: "próg", intervals: "interwały", hills: "podbiegi", long: "długi trening", easy: "spokojny trening" };
const SIZES = { run: { threshold: [3, 8], intervals: [5, 3], hills: [8, 2] }, bike: { threshold: [3, 10], intervals: [4, 4], hills: [4, 4] } };
const LEAST = { run: { threshold: 2, intervals: 3, hills: 5 }, bike: { threshold: 2, intervals: 3, hills: 3 } };
const SHORTEST = { run: 20, bike: 30 }, LONG_FROM = { run: 60, bike: 90 };
const isHard = (p) => ["threshold", "intervals", "hills", "race"].includes(p);
const dur = (min) => hm(min).replace(" 00 min", "");
const round5down = (x) => Math.floor(x / 5) * 5;

/** P: where each sport is possible, and where only easily. */
function places(req, wx) {
  const open = [], shut = new Map();
  for (const g of req.gear) for (const t of GEAR[g].on) {
    if (!req.terrain.includes(t)) continue;
    const sport = GEAR[g].sport, out = t !== "indoor";
    const no = !wx || !out ? null
      : wx.code >= 95 ? ["P2", "burza w prognozie: nic na zewnątrz"]
      : wx.feels <= -15 || wx.feels >= 33 ? ["P3", `odczuwalnie ${num(wx.feels)} °C: nic na zewnątrz`]
      : sport === "bike" && wx.ice ? ["P4", "ślisko: rower na zewnątrz odpada"]
      : wx.gust >= 60 && (sport === "bike" || t === "trail") ? ["P5", `porywy do ${num(wx.gust)} km/h: ${sport === "bike" ? "rower na zewnątrz" : "las"} odpada`]
      : sport === "bike" && wx.rain >= 1 ? ["P6", `deszcz ${num(wx.rain, 1)} mm na godzinę: rower na zewnątrz odpada`]
      : wx.dark && t === "trail" ? ["P7", "po ciemku teren odpada"] : null;
    if (no) { shut.set(no[0], no[1]); continue; }
    const calm = !wx || !out ? null : wx.ice ? ["P4", "ślisko: na zewnątrz tylko spokojnie"] : wx.feels >= 27 ? ["T2", `odczuwalnie ${num(wx.feels)} °C: na zewnątrz tylko spokojnie`] : null;
    if (!open.some((p) => p.sport === sport && p.at === t)) open.push({ sport, at: t, calm });
  }
  return { open, shut: [...shut] };
}

/** H: how hard today may be: none, recovery, easy or hard. */
function ceiling(req, c) {
  if (req.feel === "ill") return ["none", [["H1", "Przy chorobie lub bólu aplikacja nie proponuje treningu."]]];
  const why = [];
  let level = "hard";
  const limit = (to, rule, text) => { if (["recovery", "easy", "hard"].indexOf(to) < ["recovery", "easy", "hard"].indexOf(level)) level = to; why.push([rule, text]); };
  if (c.doneToday) limit("recovery", "H3", "Dziś już był trening, więc najwyżej coś lekkiego.");
  if (c.gapDays >= 7) limit("easy", "H2", `Ostatni trening był ${c.gapDays} dni temu, więc na początek spokojnie.`);
  if (["hard", "long"].includes(c.yesterday)) limit("easy", "H3", `Wczoraj był ${c.yesterdayName || (c.yesterday === "long" ? "długi trening" : "mocny dzień")}, a dwóch takich dni nie stawiamy obok siebie.`);
  if (req.feel === "tired") limit(c.marksOut ? "recovery" : "easy", "H6", c.marksOut ? "Czujesz zmęczenie, a regeneracja też jest poza Twoją normą." : "Czujesz zmęczenie, więc dziś bez mocnej pracy.");
  else if (c.marksOut >= 2) limit("easy", "H7", "Sen i tętno spoczynkowe są poza Twoją normą.");
  if (c.fatigueHigh) limit("easy", "H8", "Zmęczenie jest wyraźnie wyższe niż w ostatnich dwóch miesiącach.");
  return [level, why];
}

/** W: what is wanted, best first. */
function wants(req, c, level) {
  const plan = c.planned, out = [], key = plan && plan.importance === "key";
  const free = level === "hard" && c.ahead[0] !== "key";
  if (c.missed && !key && free) out.push({ ...c.missed, from: "missed", rule: "W2", why: `${c.missed.day} przepadł ważny trening (${WANT_NAME[c.missed.purpose]}), a dziś jest na niego miejsce.` });
  if (plan) out.push({ ...plan, from: "plan", rule: "W1", why: `Plan ma na dziś: ${plan.title.toLowerCase()}, ${dur(plan.min)}.` });
  else if (c.plan) out.push({ purpose: "easy", sport: c.behind, min: 45, from: "rest", rule: "W3", why: "Plan ma dziś wolne. Odpoczynek też jest dobrą odpowiedzią." });
  else {
    const hard = c.method === "polarized" ? c.easyInRow >= 4 && "intervals"
      : c.hard7 < c.hardMax && (c.method === "pyramid" && c.threshold7 ? "intervals" : "threshold");
    const hardWhy = { polarized: "Ostatnie cztery treningi były spokojne, więc w 80/20 czas na mocny.", steady: `Stały próg chce ${c.hardMax} treningów na progu w tygodniu, a ${c.hard7 ? "był jeden" : "nie było żadnego"}.`, pyramid: c.threshold7 ? "W ostatnich 7 dniach był próg; Piramida dokłada drugi, inny mocny dzień." : "W ostatnich 7 dniach nie było progu, a Piramida chce go co tydzień." }[c.method];
    const h = hard && level === "hard" && { purpose: hard, sport: c.behind, from: "method", rule: "W4", why: hardWhy };
    const l = !c.long7 && level === "hard" && { purpose: "long", sport: c.behind, from: "method", rule: "W4", why: "W ostatnich 7 dniach nie było długiego treningu, a dziś jest na niego czas." };
    out.push(...(c.method === "steady" ? [h, l] : [l, h]).filter(Boolean));
    out.push({ purpose: "easy", sport: c.behind, from: "method", rule: "W4", why: level === "hard" ? "Mocna praca i długi trening z tego tygodnia są zrobione albo dziś się nie mieszczą; reszta ma być spokojna." : "Spokojny trening zawsze pasuje do metody." });
  }
  return out;
}

const effortOnly = (p, wx) => p.at === "hilly" || p.at === "trail" || (p.at !== "indoor" && wx && (wx.wind >= 30 || wx.feels >= 27));
const easyTarget = (sport) => (sport === "run" ? "tętno poniżej 148" : "tętno poniżej 140");
/** F and L: one want in one place, or null when it does not fit. */
function shape(want, p, req, c, wx) {
  const { sport, at } = p, bike = sport === "bike", T = req.min, notes = [];
  let purpose = want.purpose;
  const make = (title, steps, more = {}) => {
    const min = steps.reduce((s, x) => s + x.min, 0);
    return { sport, at, purpose, title, steps, min, load: steps.reduce((s, x) => s + loadOf(x.min, x.hr, sport), 0), notes, ...more };
  };
  if (purpose === "easy" || purpose === "recovery") {
    const usual = want.min && want.sport === sport ? want.min : c.easy[sport];
    let min = round5down(Math.min(T, purpose === "recovery" ? Math.min(40, usual) : usual * (req.feel === "fresh" ? 1.25 : 1)));
    if (!bike && c.longest.run == null) min = Math.min(min, 30);
    if (min < SHORTEST[sport]) return null;
    if (T - min >= 20) notes.push(["L3", `Masz ${dur(T)}, ale spokojny dzień nie musi wypełniać całego czasu.`]);
    return make(bike ? "Spokojny rower" : "Spokojny bieg", [{ min, what: bike ? "Jazda ciągła" : "Bieg ciągły", target: easyTarget(sport), hr: bike ? 126 : 139 }]);
  }
  if (purpose === "long") {
    if (at === "indoor" && !bike) return null;
    const cap = c.longest[sport] == null ? 0 : round5down(bike ? c.longest.bike + 15 : c.longest.run * 1.1);
    const min = round5down(Math.min(T, want.min || Infinity, cap));
    if (min < Math.max(LONG_FROM[sport], 0.75 * (want.min || 0))) return null;
    if (cap <= Math.min(T, want.min || Infinity)) notes.push(bike ? ["L2", `Najdłuższa jazda w ostatnich 30 dniach trwała ${dur(c.longest.bike)}; dokładamy najwyżej kwadrans.`] : ["L1", `Najdłuższy bieg w ostatnich 30 dniach trwał ${dur(c.longest.run)}; dłużej niż o 10% nie warto skakać.`]);
    else if (want.min && min < want.min) notes.push(["F1", `Plan miał ${dur(want.min)}; ${dur(min)} nadal robi swoje.`]);
    return make(bike ? "Długi rower" : "Długi bieg", [{ min, what: bike ? "Jazda ciągła" : "Bieg ciągły", target: easyTarget(sport), hr: bike ? 128 : 141 }]);
  }
  // Hard work.
  if (p.calm || at === "trail") return null;
  if (purpose === "intervals" && at === "hilly") { purpose = "hills"; notes.push(["F2", bike ? "Na górkach interwały wychodzą najlepiej pod górę." : "Na górkach interwały zamieniają się w podbiegi: ten sam wysiłek, mniejsza prędkość."]); }
  if (purpose !== "threshold" && at !== "indoor" && wx && wx.feels <= -10) return null;
  const same = want.reps && want.sport === sport && want.purpose === purpose;
  const [n0, m] = same ? want.reps : SIZES[sport][purpose], rest = bike ? 3 : purpose === "threshold" && c.method === "steady" ? 1 : 2;
  const total = (n, w, d) => w + n * m + (n - 1) * rest + d;
  const cold = at !== "indoor" && wx && wx.feels < 0;
  let pick = null;
  for (const [w, d] of cold ? [[15, 10]] : [[15, 10], [10, 5]]) for (let n = n0; n >= LEAST[sport][purpose] && !pick; n--) if (total(n, w, d) <= T) pick = [n, w, d];
  if (!pick) return null;
  const [n, warm, down] = pick;
  if (n < n0 || warm < 15) notes.push(["F1", `${same && want.title ? `${want.title} trwa ${dur(want.min)}` : `Pełna wersja trwa ${dur(total(n0, 15, 10))}`}, a masz ${dur(T)}: ${[n < n0 && "ubywa powtórzeń", warm < 15 && "rozgrzewka i schłodzenie są krótsze"].filter(Boolean).join(", ")}, intensywność zostaje.`]);
  const loose = effortOnly(p, wx), steady = c.method === "steady";
  const target = purpose === "threshold" ? (bike ? "tętno 155–163" : loose ? "tętno 164–170" : steady ? "4:56–5:04 /km" : "4:48–4:56 /km") : bike || purpose === "hills" || loose ? "wysiłek 8 na 10" : "4:24–4:32 /km";
  if (loose && !bike && purpose !== "hills") notes.push(["T1", at === "hilly" ? "Po górkach pilnuj tętna albo wysiłku, nie tempa." : `Wiatr ${num(wx.wind)} km/h: pilnuj tętna albo wysiłku, nie tempa.`]);
  if (cold) notes.push(["T3", "Jest zimno, więc rozgrzewki nie skracamy."]);
  const names = { threshold: bike ? "Próg na rowerze" : steady ? "Tuż pod progiem" : "Próg", intervals: bike ? "Interwały na rowerze" : "Interwały", hills: bike ? "Interwały pod górę" : "Podbiegi" };
  const hr = purpose === "threshold" ? (bike ? 159 : 167) : bike ? 168 : 177;
  const easyHr = bike ? 120 : 134;
  const s = make(`${names[purpose]} ${n} × ${m} min`, [
    { min: warm, what: "Rozgrzewka", target: easyTarget(sport), hr: easyHr },
    { min: n * m, show: `${n} × ${m} min`, what: purpose === "threshold" ? "Równo i pod kontrolą" : "Mocno", target, hr },
    { min: (n - 1) * rest, show: `${rest} min`, what: bike ? "Lekko między powtórzeniami" : "Trucht między powtórzeniami", target: "swobodnie", hr: bike ? 130 : 142 },
    { min: down, what: "Schłodzenie", target: easyTarget(sport), hr: easyHr }], { hard: true, reps: [n, m] });
  return s;
}

/** The first place that takes the want: its own sport, then the other one. */
function fitWant(want, open, req, c, wx) {
  const order = want.purpose === "intervals" || want.purpose === "threshold" ? ["flat", "indoor", "hilly", "trail"] : ["flat", "hilly", "trail", "indoor"];
  const sports = want.purpose === "long" && want.from !== "method" ? [want.sport] : [want.sport, want.sport === "run" ? "bike" : "run"];
  for (const sport of sports) for (const at of order) {
    const p = open.find((x) => x.sport === sport && x.at === at), s = p && shape(want, p, req, c, wx);
    if (!s) continue;
    if (sport !== want.sport && want.from !== "method") s.notes.unshift(["F3", `${want.sport === "bike" ? "Na rower" : "Na bieg"} nie ma dziś warunków albo sprzętu; ta sama praca wychodzi też ${sport === "bike" ? "na rowerze" : "w biegu"}.`]);
    return s;
  }
  return null;
}

function advise(req, c, wx) {
  const unknown = [];
  if (!wx) unknown.push("Nie znam pogody. Sprawdź ją przed wyjściem; zakładam, że jest sucho i bez skrajności.");
  if (!c.plan) unknown.push(`Nie ma planu, więc wybieram według metody: ${({ pyramid: "Piramida", steady: "Stały próg", polarized: "80/20" })[c.method]}.`);
  const [level, limits] = ceiling(req, c);
  if (level === "none") return { session: null, title: "Dziś odpoczynek", why: limits, unknown: [], effect: c.planned ? "Trening z planu czeka. Gdy wrócisz, aplikacja zaproponuje, jak ruszyć dalej." : "", tips: ["Gdy objawy trwają albo ból wraca, zapytaj lekarza lub fizjoterapeutę. Aplikacja nie ocenia zdrowia."], others: [] };
  const { open, shut } = places(req, wx), list = wants(req, c, level);
  const why = [], tooHard = (w) => level !== "hard" && (isHard(w.purpose) || w.purpose === "long");
  let chosen = null, session = null, lost = null;
  for (const w of list) {
    if (!tooHard(w)) session = fitWant(level === "recovery" ? { ...w, purpose: "recovery" } : w, open, req, c, wx);
    if (session) { chosen = w; break; }
    if (w.importance === "key" && w.from === "plan") lost = w;
  }
  // F4 and F5: the key session waits for a better day, today stays easy.
  if (!session) session = fitWant({ purpose: level === "recovery" ? "recovery" : "easy", sport: lost ? lost.sport : c.behind, from: "method" }, open, req, c, wx);
  why.push(...limits);
  const lostToWeather = lost && lost.purpose !== "long" && (shut.length > 0 || open.some((p) => p.calm && p.sport === lost.sport));
  if (!session) {
    const more = [["min", { min: 45 }, "z 45 minutami"], ...Object.keys(GEAR).filter((g) => !req.gear.includes(g)).map((g) => ["gear", { gear: [...req.gear, g], terrain: GEAR[g].on[0] === "indoor" ? [...new Set([...req.terrain, "indoor"])] : req.terrain }, { shoes: "z butami do biegania", treadmill: "z bieżnią", road: "z szosówką", mtb: "z MTB", trainer: "z trenażerem" }[g]])]
      .filter(([k]) => k !== "min" || req.min < 45).map(([, change, text]) => { const a = advise({ ...req, ...change, quiet: true }, c, wx); return a.session && `Dałoby się ${text}: ${a.session.title.toLowerCase()}, ${dur(a.session.min)}.`; });
    return { session: null, title: "Dziś nic sensownego się nie mieści", why: [...shut.map(([r, t]) => [r, t[0].toUpperCase() + t.slice(1) + "."]), ...(open.length ? [["F6", `${dur(req.min)} to za mało: bieg ma sens od 20 minut, rower od 30.`]] : shut.length ? [] : [["P1", "Żaden z zaznaczonych sprzętów nie pasuje do tego terenu."]])], unknown, effect: planEffect(null, null, c), tips: req.quiet ? [] : [...new Set(more.filter(Boolean))].slice(0, 2), others: [] };
  }
  if (chosen) why.unshift([chosen.rule, chosen.why]);
  else if (lost) why.unshift(["W1", `Plan ma na dziś: ${lost.title.toLowerCase()}, ${dur(lost.min)}.`], ...(tooHard(lost) || lostToWeather ? [] : [["F4", `To się dziś nie mieści, a ${lost.purpose === "long" ? "mocno skrócony długi trening przestaje być długi" : "krótsza wersja nie miałaby sensu"}.`]]));
  why.push(...shut.filter(([, t]) => !t.startsWith("ślisko") || session.at === "indoor").map(([r, t]) => [r, t[0].toUpperCase() + t.slice(1) + "."]));
  const calm = open.find((p) => p.calm && p.sport === session.sport && p.at === session.at);
  if (calm) why.push([calm.calm[0], calm.calm[1][0].toUpperCase() + calm.calm[1].slice(1) + "."]);
  if (c.missed && chosen?.from !== "missed" && level === "hard" && c.ahead[0] === "key") why.push(["H4", "Jutro w planie jest ważny trening, więc zaległego dziś nie wstawiamy."]);
  why.push(...session.notes);
  const effect = planEffect(session, chosen, c);
  const others = []; // [session, when to take it, what it does to the plan]
  if (session.hard || session.purpose === "long") {
    const e = fitWant(c.planned?.purpose === "easy" ? { ...c.planned, from: "plan" } : { purpose: "easy", sport: session.sport, from: "method" }, open, req, c, wx);
    if (e) others.push([e, "gdy jednak nie masz na to siły", planEffect(e, null, c)]);
  }
  const swap = session.hard && fitWant({ purpose: chosen.purpose, sport: session.sport === "run" ? "bike" : "run", from: "method" }, open.filter((p) => p.sport !== session.sport), req, c, wx);
  if (swap && swap.hard) others.push([swap, swap.sport === "bike" ? "ta sama praca, lżej dla nóg" : "ta sama praca w biegu", planEffect(swap, chosen, c)]);
  return { session, title: session.title, why, unknown, effect, tips: !session.hard && session.purpose !== "long" ? ["Odpoczynek zamiast tego też jest w porządku."] : [], others };
}
/** F4: the next easy day this week with no key neighbour. `ahead` runs from
 *  tomorrow to next Monday, which is only ever a neighbour. */
function laterDay(c, hardToday) {
  const a = c.ahead, i = a.findIndex((x, d) => d < a.length - 1 && x === "easy" && (d ? a[d - 1] !== "key" : !hardToday) && a[d + 1] !== "key");
  return i < 0 ? null : INTO[(8 - a.length + i) % 7];
}
/** What doing `s` today does to the plan. `did` is the want whose work it is;
 *  without one, a key session of today or a missed one has to move or drop. */
function planEffect(s, did, c) {
  if (!c.plan) return s ? "Nie ma planu, więc to tylko podpowiedź: nie ma czego zatwierdzać. Gdy zrobisz ten trening, policzy się jak każdy." : "";
  const p = c.planned, out = [], lost = [], key = p?.importance === "key";
  const asPlanned = s && p && s.title === p.title && s.min === p.min;
  if (did?.from === "missed") out.push(`Zaległy trening przechodzi na dziś${s.sport !== did.sport ? ` jako „${s.title}”` : ""}${p ? `, a „${p.title.toLowerCase()}” wypada` : ""}.`);
  else {
    if (key && did?.from !== "plan") lost.push([`Trening „${p.title}”`, p]);
    else if (s) out.push(!p ? "Dochodzi lekki trening poza planem." : asPlanned ? "Dzisiejszy trening z planu zostaje." : "Ten trening zastępuje dzisiejszy z planu.");
    if (c.missed) lost.push([`Zaległy „${c.missed.title}”`, c.missed]);
  }
  const day = laterDay(c, !!s && (s.hard || s.purpose === "long"));
  lost.forEach(([name], i) => out.push(!day ? `${name} przepada, bo w tym tygodniu nie ma już na to dobrego dnia. Nie nadrabiamy tego później.`
    : i ? `${name} przepada: przenosimy najwyżej jeden trening.` : `${name} przechodzi na ${day}, w miejsce spokojnego treningu.`));
  if (!out.length) return "";
  return out.join(" ") + (day && lost.length ? "" : " Reszta tygodnia bez zmian.");
}

// ---- Situations: the examples of ASSISTANT.md, by number ------------------
const MILD = { temp: 12, feels: 11, wind: 12, gust: 22, rain: 0, code: 2 };
const COLD = { temp: 1, feels: -3, wind: 16, gust: 30, rain: 0, code: 3 };
const KNOWN = { plan: true, method: "pyramid", planned: null, missed: null, ahead: [], yesterday: "easy", gapDays: 1, marksOut: 0, hard7: 0, hardMax: 2, easyInRow: 2, long7: true, threshold7: false, behind: "run", easy: { run: 45, bike: 60 }, longest: { run: 100, bike: 135 } };
const planned = (purpose, sport, title, min, o = {}) => ({ purpose, sport, title, min, importance: purpose === "easy" ? "optional" : "key", ...o });
/** The days from tomorrow to next Monday: key, easy, or rest (no room). */
const next = (days) => ({ ahead: days.split(" ") });
const ask = (min, terrain, gear, feel = "normal") => ({ min, terrain: terrain.split(" "), gear: gear.split(" "), feel });
const EXAMPLES = [
  ["Zimno, godzina, płasko, tylko buty", ask(60, "flat", "shoes"), { planned: planned("threshold", "run", "Próg 4 × 8 min", 63, { reps: [4, 8] }), ...next("easy rest easy key easy") }, COLD],
  ["Przepadł wtorkowy próg", ask(75, "flat hilly", "shoes"), { planned: planned("easy", "run", "Spokojny bieg", 45), missed: planned("threshold", "run", "Próg 3 × 10 min", 59, { reps: [3, 10], day: "We wtorek" }), ...next("rest easy key easy") }, MILD],
  ["Długi bieg, a jest tylko godzina", ask(60, "flat trail", "shoes"), { planned: planned("long", "run", "Długi bieg", 110), ...next("rest rest easy easy") }, MILD],
  ["Deszcz, szosa albo trenażer", ask(45, "flat indoor", "road trainer"), { method: "steady", planned: planned("threshold", "bike", "Próg na rowerze 3 × 10 min", 61, { reps: [3, 10] }), ...next("easy key easy key easy easy") }, { ...MILD, temp: 7, feels: 4, rain: 2.4, code: 63 }],
  ["Stały próg bez planu, 2 godziny", ask(120, "flat hilly", "shoes"), { plan: false, method: "steady", hard7: 2, long7: false, longest: { run: 80, bike: 60 } }, MILD],
  ["80/20 bez planu, same górki", ask(60, "hilly", "shoes", "fresh"), { plan: false, method: "polarized", easyInRow: 4 }, MILD],
  ["Wczoraj mecz, dziś interwały", ask(90, "flat", "road"), { method: "polarized", yesterday: "hard", yesterdayName: "mocny mecz siatkówki", planned: planned("intervals", "bike", "Interwały na rowerze 5 × 4 min", 57, { reps: [5, 4] }), ...next("rest easy rest easy") }, MILD],
  ["Bez prognozy i planu, MTB w terenie", ask(180, "trail", "mtb"), { plan: false, long7: false, behind: "bike" }, null],
  ["Zmęczenie i zła noc", ask(60, "flat", "shoes", "tired"), { marksOut: 1, planned: planned("threshold", "run", "Próg 3 × 8 min", 53, { reps: [3, 8] }), ...next("rest easy key easy") }, MILD],
  ["Upał, a w planie próg", ask(60, "flat", "shoes"), { planned: planned("threshold", "run", "Próg 3 × 8 min", 53, { reps: [3, 8] }), ...next("rest easy rest easy") }, { ...MILD, temp: 29, feels: 30, code: 0 }],
  ["Gołoledź i tylko szosówka", ask(60, "flat", "road"), { planned: planned("easy", "bike", "Spokojny rower", 60), ...next("rest easy key easy") }, { ...COLD, temp: 0, feels: -4, rain: 0.3, code: 66, ice: true }],
  ["Boli kolano", ask(60, "flat", "shoes", "ill"), { planned: planned("easy", "run", "Spokojny bieg", 45), ...next("rest easy key easy") }, MILD],
  ["Niedziela, a w poniedziałek ważny trening", ask(60, "flat", "shoes"), { planned: planned("easy", "run", "Spokojny bieg", 45), missed: planned("threshold", "run", "Próg 3 × 8 min", 53, { reps: [3, 8], day: "We wtorek" }), ...next("key") }, MILD],
  ["Sobota, pół godziny na próg", ask(30, "flat", "shoes"), { planned: planned("threshold", "run", "Próg 4 × 8 min", 63, { reps: [4, 8] }), ...next("easy key") }, MILD],
].map(([name, req, c, wx]) => ({ name, req, c: { ...KNOWN, ...c }, wx }));

// ---- The page -------------------------------------------------------------
// The imaginary athlete's own day, read from the same plan as the other pages.
const PURPOSE_OF = { easy: "easy", ride: "easy", bike: "easy", long: "long", "long-ride": "long", tempo: "threshold", intervals: "intervals", "race-pace": "threshold", race: "race" };
const fromPlan = (w) => w && PURPOSE_OF[w.kind] ? planned(PURPOSE_OF[w.kind], w.sport, w.title, w.min, { reps: w.reps }) : null;
const thisWeek = range(monday(TODAY), monday(TODAY) + 6), ahead = range(TODAY + 1, monday(TODAY) + 7);
const keyOn = (d) => fromPlan(plannedOn(d))?.importance === "key";
const missedDay = thisWeek.find((d) => d < TODAY && keyOn(d) && statusOf(d) === "missed");
const recent = (n) => range(TODAY - n, TODAY - 1).flatMap(activitiesOn);
const isLong = (a) => a.kind.startsWith("long"), wasHard = (a) => ["threshold", "intervals", "race"].includes(PURPOSE_OF[a.kind]);
const before = activitiesOn(TODAY - 1), longestOf = (s) => Math.max(...recent(30).filter((a) => a.sport === s).map((a) => a.sec / 60));
const INTO = ["poniedziałek", "wtorek", "środę", "czwartek", "piątek", "sobotę", "niedzielę"], ON = ["W poniedziałek", "We wtorek", "W środę", "W czwartek", "W piątek", "W sobotę", "W niedzielę"];
const OWN = { ...KNOWN, planned: fromPlan(plannedOn(TODAY)), missed: missedDay ? { ...fromPlan(plannedOn(missedDay)), day: ON[dow(missedDay)] } : null,
  ahead: ahead.map((d) => keyOn(d) ? "key" : fromPlan(plannedOn(d)) ? "easy" : "rest"), yesterday: before.some(wasHard) ? "hard" : before.some(isLong) ? "long" : "easy", marksOut: recovery(TODAY).filter((r) => r.key !== "hrv" && r.state === "out").length,
  longest: { run: longestOf("run"), bike: longestOf("bike") } };
const HOURS = [[17, 2, -1, 21, 0], [18, 1, -3, 22, 0], [19, 1, -3, 19, 0], [20, 0, -4, 16, 0.2], [21, 0, -4, 14, 0.4]]; // hour, temp, feels, wind, rain
const OWN_DAY = { name: "Dziś", req: ask(45, "flat", "shoes"), c: OWN, wx: { ...COLD, temp: 1, feels: -3, wind: 22, gust: 38 } };

let now = OWN_DAY, req = { ...now.req };
const toggles = (name, options, on) => `<div class="picks" data-picks="${name}">${Object.entries(options).map(([v, t]) => `<button type="button" data-v="${v}" aria-pressed="${on(v)}">${t.name || t}</button>`).join("")}</div>`;
const TIMES = { 20: "20 min", 30: "30 min", 45: "45 min", 60: "1 h", 75: "1 h 15", 90: "1 h 30", 120: "2 h", 180: "3 h" };

frame(`
  <div class="today-page">
  <div class="head"><div><h1>Dziś</h1><p class="sub">${DAYS[dow(TODAY)]}, ${fmtDate(TODAY)}, 17:05</p></div><span class="chip mock">Makieta · dane zmyślone</span></div>
  <div class="today-cols"><div class="today-col">
    ${card("W planie", '<div id="plan" class="stack"></div>')}
    ${card("Pogoda", '<div id="wx"></div>')}
    ${card("Co teraz?", '<form id="ask" class="stack"></form>')}
  </div><div class="today-col"><div id="answer" aria-live="polite"></div>
    ${card("Wypróbuj inne sytuacje", `<div class="stack"><p class="note">To tylko część makiety. Każda sytuacja ma własny plan, historię i pogodę; numery są z opisu reguł (ASSISTANT.md).</p>
      <div class="situations"><button type="button" data-ex="-1">Dziś, jak wyżej</button>${EXAMPLES.map((e, i) => `<button type="button" data-ex="${i}">${i + 1}. ${e.name}</button>`).join("")}</div></div>`)}
  </div></div></div>`);

function drawPlan() {
  const { planned: p, missed, plan, marksOut } = now.c, own = now === OWN_DAY;
  const marks = own ? recovery(TODAY).filter((r) => r.key !== "hrv") : [{ name: "Tętno spoczynkowe", state: marksOut ? "out" : "ok" }, { name: "Sen", state: marksOut > 1 ? "out" : "ok" }];
  $("#plan").innerHTML = `<p class="value" style="margin:0">${p ? p.title : plan ? "Dzień wolny" : "Nie ma planu"}</p>
    ${p ? `<div class="row">${sportTag(p.sport)}<span class="chip">${dur(p.min)}</span><span class="chip">${p.importance === "key" ? "Kluczowy" : "Opcjonalny"}</span></div>` : ""}
    ${missed ? `<p>${missed.day} przepadł ważny trening: ${missed.title.toLowerCase()}.</p>` : ""}
    <div class="row">${marks.map((r) => `<span class="row" style="flex-wrap:nowrap"><span class="note">${r.name}</span>${recoveryChip(r.state)}</span>`).join("")}</div>
    ${own && p ? '<button type="button" class="btn" id="details">Szczegóły treningu</button>' : ""}`;
  if ($("#details")) $("#details").addEventListener("click", () => workoutDialog(TODAY));
}
function drawWeather() {
  const wx = now.wx, own = now === OWN_DAY;
  $("#wx").innerHTML = !wx ? '<p><b>Brak prognozy.</b> Open-Meteo nie odpowiada. Propozycja powstanie bez niej.</p>' : `<div class="stack">
    <p class="wx-now"><b>${num(wx.temp)} °C</b><span>odczuwalnie ${num(wx.feels)} °C</span><span>wiatr ${num(wx.wind)} km/h</span><span>${wx.rain ? `deszcz ${num(wx.rain, 1)} mm/h` : "bez deszczu"}</span></p>
    ${own ? `<table class="wx-hours"><thead><tr><th>Godzina</th><th class="num">Temp.</th><th class="num">Odczuw.</th><th class="num">Wiatr</th><th class="num">Deszcz</th></tr></thead><tbody>${HOURS.map(([h, t, f, w, r]) => `<tr><td>${h}:00</td><td class="num">${num(t)}°</td><td class="num">${num(f)}°</td><td class="num">${w} km/h</td><td class="num">${r ? num(r, 1) + " mm" : "–"}</td></tr>`).join("")}</tbody></table>` : ""}
    <p class="note">Prognoza: <a href="https://open-meteo.com/">Open-Meteo</a> (CC BY 4.0), z 16:40. Miejscowość z <a href="settings.html">Ustawień</a>.</p></div>`;
}
/** What the form still needs: at least one terrain and one piece of equipment. */
const lacking = () => [!req.terrain.length && "Zaznacz, gdzie możesz trenować.", !req.gear.length && "Zaznacz, co masz pod ręką."].filter(Boolean);
function drawForm() {
  $("#ask").innerHTML = `
    <fieldset><legend>Ile masz czasu?</legend>${toggles("min", TIMES, (v) => +v === req.min)}<p class="note">Razem z rozgrzewką, bez przebierania się.</p></fieldset>
    <fieldset><legend>Gdzie? <small>można kilka</small></legend>${toggles("terrain", TERRAIN, (v) => req.terrain.includes(v))}</fieldset>
    <fieldset><legend>Co masz pod ręką? <small>można kilka</small></legend>${toggles("gear", GEAR, (v) => req.gear.includes(v))}</fieldset>
    <fieldset><legend>Jak się czujesz?</legend>${toggles("feel", FEEL, (v) => v === req.feel)}</fieldset>
    <button type="submit" class="btn primary wide">Zaproponuj</button>`;
  $$("#ask [data-picks] button").forEach((b) => b.addEventListener("click", () => {
    const name = b.parentNode.dataset.picks, v = b.dataset.v;
    if (Array.isArray(req[name])) req[name] = req[name].includes(v) ? req[name].filter((x) => x !== v) : [...req[name], v];
    else req[name] = name === "min" ? +v : v;
    $$("button", b.parentNode).forEach((x) => x.setAttribute("aria-pressed", Array.isArray(req[name]) ? req[name].includes(x.dataset.v) : String(req[name]) === x.dataset.v));
    $("#ask [type=submit]").disabled = lacking().length > 0;
    dropAnswer();
  }));
}
const proposalSteps = (s) => `<ol class="steps">${s.steps.map((x) => `<li><span>${x.show || `${x.min} min`}</span><span>${x.what}</span><span>${x.target}</span></li>`).join("")}</ol>`;
/** A proposal belongs to its request: once that changes, it is gone. */
function dropAnswer() {
  $("#answer").innerHTML = '<section class="card answer none"><div class="body"><p>' + (lacking().join(" ") || "Warunki się zmieniły. Naciśnij „Zaproponuj”, żeby dostać nową propozycję.") + '</p></div></section>';
}
function drawAnswer(a, accepted = false) {
  const s = a.session;
  $("#answer").innerHTML = `<section class="card answer${s ? "" : " none"}"><header><h2>${s ? "Propozycja" : "Odpowiedź"}</h2></header><div class="body stack">
    <p class="value" style="margin:0">${a.title}</p>
    ${s ? `<div class="row">${sportTag(s.sport)}<span class="chip">${dur(s.min)}</span><span class="chip">${PLACE_TEXT[s.at]}</span><span class="chip">Obciążenie ~${num(s.load)}</span></div>${proposalSteps(s)}` : ""}
    ${a.why.length ? `<div><h3>Dlaczego</h3><ul class="why">${a.why.map(([rule, text]) => `<li>${text} <small title="Numer reguły w ASSISTANT.md">${rule}</small></li>`).join("")}</ul></div>` : ""}
    ${a.unknown.length ? `<div><h3>Czego nie wiem</h3><ul class="why">${a.unknown.map((t) => `<li>${t}</li>`).join("")}</ul></div>` : ""}
    ${a.effect ? `<div><h3>Co to zmienia w planie</h3><p>${a.effect}</p></div>` : ""}
    ${a.tips.map((t) => `<p class="note">${t}</p>`).join("")}
    ${!s || !now.c.plan ? "" : accepted ? '<p class="banner info" role="status">Przyjęte. W aplikacji trafiłoby to do kalendarza; makieta nic nie zapisuje.</p>' : '<button type="button" class="btn primary wide" id="take">Biorę to</button>'}
    ${s && a.others.length && !accepted ? `<div><h3>Albo</h3>${a.others.map(([o, text, effect], i) => `<button type="button" class="other-way" data-o="${i}"><b>${o.title}, ${dur(o.min)}</b><span>${PLACE_TEXT[o.at]}; ${text}</span>${now.c.plan ? `<span>${effect}</span>` : ""}</button>`).join("")}</div>` : ""}
  </div></section>`;
  if ($("#take")) $("#take").addEventListener("click", () => drawAnswer(a, true));
  $$("[data-o]").forEach((b) => b.addEventListener("click", () => {
    const [o, text, effect] = a.others[+b.dataset.o];
    drawAnswer({ ...a, session: o, title: o.title, why: [["", `Twój wybór: ${text}.`], ...o.notes], effect, tips: [], others: [] });
  }));
}
function show(scroll) {
  $$("[data-ex]").forEach((b) => b.setAttribute("aria-pressed", (EXAMPLES[+b.dataset.ex] || OWN_DAY) === now));
  drawAnswer(advise(req, now.c, now.wx));
  if (scroll) $("#answer").scrollIntoView({ block: "start" });
}
$("#ask").addEventListener("submit", (e) => { e.preventDefault(); show(true); });
$$("[data-ex]").forEach((b) => b.addEventListener("click", () => {
  now = EXAMPLES[+b.dataset.ex] || OWN_DAY;
  req = { ...now.req };
  drawPlan(); drawWeather(); drawForm(); show(true);
}));
drawPlan(); drawWeather(); drawForm(); show(false);
