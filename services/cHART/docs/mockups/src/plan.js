// The address may ask for a week (#2027-03-08), a method from Settings
// (#metoda=steady), the goal (#cel) or the proposal (#propozycja).
let cfg = { ...DEFAULT_PLAN, limits: [...DEFAULT_PLAN.limits] };
let draft = null, tab = "plan", selected = NOW, answer = null;
let weekLimits = {}; // weeks with days of their own, until the plan is rebuilt
const hash = decodeURIComponent(location.hash.slice(1));
if (/^\d{4}-\d{2}-\d{2}$/.test(hash) && inPlan(weekOf(dn(hash)))) selected = weekOf(dn(hash));
if (hash === "cel") tab = "goal";
const HISTORY = [
  ["15 lutego", "Tydzień 7 na 80%", "Po chorobie: cały tydzień spokojniej, próg krótszy.", "przyjęta propozycja"],
  ["4 stycznia", "Nowy plan", "Ogólna sprawność, Piramida, bieg i rower.", "ustawione ręcznie"],
];
const byHand = (what, details) => HISTORY.unshift(["dziś", what, details, "ustawione ręcznie"]);
const asked = /^metoda=(\w+)$/.exec(hash);
if (asked && METHODS[asked[1]] && asked[1] !== cfg.method) { cfg.method = asked[1]; rebuild(cfg); byHand(`Metoda: ${METHODS[cfg.method].name}`, `Tygodnie od ${NOW + 1} powstały na nowo.`); selected = NOW + 1; }

// A key workout missed on Tuesday goes to an easy day of the same week that
// is not beside another hard one (PLANNING §5.5). Both answers keep whatever
// was moved by hand, before or after.
const MISSED = weekStart(NOW) + 1, missedWorkout = plannedOn(MISSED), dropped = plannedOn(TODAY);
/** The week with the missed workout today and the easy run gone. Anything else
    moved to today takes the easy run's place. */
function caughtUp(week) {
  const out = [...week], from = out.indexOf(dropped);
  out[from] = out[dow(TODAY)];
  out[dow(TODAY)] = missedWorkout;
  out[dow(MISSED)] = null;
  return out;
}
let accepted = null; // the week just before and after accepting, and its line in the history
/** Takes back the proposal alone: exactly, unless the week was changed since. */
function takenBack(week) {
  if (week.every((x, i) => x === accepted.after[i])) return accepted.before;
  const out = [...week];
  out[out.indexOf(missedWorkout)] = dropped;
  out[dow(MISSED)] = missedWorkout;
  return out;
}
const doneIn = (w, sport) => range(weekStart(w), weekStart(w) + 6).flatMap(activitiesOn).filter((a) => !sport || a.sport === sport).reduce((s, a) => s + a.load, 0);
const SPORTS_TEXT = { both: "bieg i rower", run: "bieg", bike: "rower" };
const goalText = (g) => (g ? `${EVENTS[g.sport][g.km][1]}, ${fmtDate(g.day)}` : "Ogólna sprawność");

frame(`<div class="head"><div><h1>Plan</h1><p class="sub" id="aim"></p></div>${segmented("tab", [["plan", "Plan"], ["goal", "Cel, metoda i dni"]], tab)}</div><div id="view" class="grid" style="grid-template-columns:minmax(0,1fr)"></div>`);
const toTab = (v) => $(`[data-seg="tab"] [data-v="${v}"]`).click();

const FROM_DAY = ["z poniedziałku", "z wtorku", "ze środy", "z czwartku", "z piątku", "z soboty", "z niedzieli"];
const TO_DAY = ["poniedziałek", "wtorek", "środę", "czwartek", "piątek", "sobotę", "niedzielę"];
const fromTo = (x, i, k) => `${x.title} ${FROM_DAY[i]} na ${TO_DAY[k]}`;

function effect(week) {
  const plan = PLAN.map((w, i) => (i === NOW - 1 ? week : w)), sunday = weekStart(NOW) + 6, c = curves(sunday, sunday, plan);
  return { load: doneIn(NOW) + week.slice(dow(TODAY)).reduce((s, x) => s + (x ? x.load : 0), 0), fitness: c.fitness[0], form: c.fitness[0] - c.fatigue[0] };
}
function proposal() {
  if (answer) {
    return `<div class="banner info" id="propozycja"><p>${answer === "yes" ? `<b>Przyjęte.</b> ${missedWorkout.title} jest znów w planie, a spokojny bieg wypadł. Inne treningi zostały.` : "<b>Plan zostaje, jak był.</b> Wtorkowy próg jest opuszczony i nikt go nie nadrabia."}</p><button type="button" class="btn small" id="undo">Cofnij</button></div>`;
  }
  const now = PLAN[NOW - 1], then = caughtUp(now), a = effect(now), b = effect(then), today = dow(TODAY), other = now.indexOf(dropped), asBuilt = other === today && !now[today + 1] && now[6]?.kind === "long";
  const what = (x) => (x ? `${x.title}, ${hm(x.min)}` : "odpoczynek"), warn = warnings(then), row = (name, x, y) => `<tr><td>${name}</td><td class="num" data-l="teraz">${x}</td><td class="num" data-l="po zmianie"><b>${y}</b></td></tr>`;
  return card("Propozycja po opuszczonym treningu", `<div class="grid g2"><div class="stack">
      <p>We wtorek przepadł <b>${missedWorkout.title}</b>, kluczowy trening tygodnia. Można go zrobić <b>dziś</b>, a spokojny bieg odpuścić.</p>
      <p class="note">${asBuilt ? "Dlaczego tak: dziś jest spokojny dzień, jutro odpoczynek, a do długiego biegu w niedzielę zostają dwa dni." : "Wypada tylko spokojny bieg. Propozycja uwzględnia treningi przeniesione ręcznie."}${warn.length ? ` <b>Uwaga:</b> ${warn.join(" ")}` : ""} Opuszczonego obciążenia nie dokłada się do następnych tygodni.</p>
      <div class="row"><button type="button" class="btn primary" id="yes">Przyjmij zmianę</button><button type="button" class="btn" id="no">Zostaw plan</button></div>
      <p class="note">Dopóki nie przyjmiesz, plan się nie zmienia.</p></div>
    <div class="rows"><table><thead><tr><th>Co się zmieni</th><th class="num">Teraz</th><th class="num">Po zmianie</th></tr></thead><tbody>
      ${row(`Dziś, ${DAYS[today]}`, what(now[today]), what(then[today]))}${other === today ? "" : row(DAYS[other], what(dropped), what(then[other]))}
      ${row("Obciążenie tygodnia", num(a.load), num(b.load))}
      ${row("Kondycja w niedzielę wieczorem", num(a.fitness, 1), num(b.fitness, 1))}
      ${row("Forma w poniedziałek rano", signed(a.form), signed(b.form))}</tbody></table></div></div>`, { id: "propozycja", actions: '<span class="chip warn">czeka na odpowiedź</span>' });
}

function planView() {
  const p = phaseIn(PHASES, NOW), g = cfg.goal;
  $("#aim").textContent = `${goalText(g)} · ${SPORTS_TEXT[cfg.sports]}`;
  $("#view").innerHTML = `
    <div class="grid g4">
      ${tile("Cel", g ? EVENTS[g.sport][g.km][1] : "Ogólna sprawność", g ? `za ${g.day - TODAY} dni, ${DAYS[dow(g.day)]} ${fmtDay(g.day)}` : "bez daty; start można dodać w każdej chwili")}
      ${tile("Metoda", METHODS[cfg.method].name, '<a href="#cel" id="change">Zmień cel, metodę lub dni</a>')}
      ${tile("Teraz", p.name, `${phaseText(NOW).replace(`${p.name}, `, "")}. ${p.about}`)}
      ${tile("Ten tydzień", `${num(doneIn(NOW))} <span class="note">z ${num(weekLoad(PLAN[NOW - 1]))}</span>`, `bieg ${num(doneIn(NOW, "run"))} z ${num(weekLoad(PLAN[NOW - 1], "run"))}, rower ${num(doneIn(NOW, "bike"))} z ${num(weekLoad(PLAN[NOW - 1], "bike"))}`)}
    </div>
    ${proposal()}
    <div id="week"></div>
    ${card("Obciążenie tygodni", `<div class="phases">${PHASES.map((x) => `<div style="flex:${x.to - x.from + 1} 1 0;min-width:0" title="${x.name}: ${x.about}">${x.name}</div>`).join("")}</div><div id="load"></div><p class="note" style="margin-top:8px">Wybierz tydzień, żeby zobaczyć jego treningi. ${g ? "Fazy liczą się wstecz od startu." : cfg.method === "steady" ? "Od następnego tygodnia każdy jest taki sam." : "Trzy tygodnie rosną, czwarty jest lżejszy."}${g ? "" : " Plan nie ma końca: kolejne tygodnie dojdą same."} Wykonane liczy też sporty spoza planu.</p>`)}
    ${card("Dokąd prowadzi plan", `<div id="future"></div><p class="sub-title">Forma</p><div id="form"></div><p class="note" style="margin-top:8px" id="end"></p>`)}
    ${card("Co się zmieniało", `<div class="rows"><table><thead><tr><th>Kiedy</th><th>Zmiana</th><th>Szczegóły</th><th>Skąd</th></tr></thead><tbody>${HISTORY.map(([a, b, c, d]) => `<tr><td>${a}</td><td><b>${b}</b></td><td>${c}</td><td class="sub">${d}</td></tr>`).join("")}</tbody></table></div>`)}`;
  $("#change").addEventListener("click", (e) => { e.preventDefault(); toTab("goal"); });
  const settle = (v) => {
    const before = PLAN[NOW - 1];
    if (v === "yes") { accepted = { before, after: caughtUp(before), entry: ["dziś", fromTo(missedWorkout, dow(MISSED), dow(TODAY)), "Spokojny bieg wypadł.", "przyjęta propozycja"] }; PLAN[NOW - 1] = [...accepted.after]; HISTORY.unshift(accepted.entry); }
    else if (answer === "yes") { PLAN[NOW - 1] = [...takenBack(before)]; HISTORY.splice(HISTORY.indexOf(accepted.entry), 1); }
    answer = v;
    selected = NOW;
    planView();
    scrollTo(0, 0);
  };
  if (answer) $("#undo").onclick = () => settle(null);
  else { $("#yes").onclick = () => settle("yes"); $("#no").onclick = () => settle("no"); }
  pick(selected);

  const to = planEnd(), days = range(PLAN_START, to), t = days.indexOf(TODAY), c = curves(PLAN_START, to);
  const past = (v) => v.map((x, i) => (i < t ? x : null)), next = (v) => v.map((x, i) => (i >= t - 1 ? x : null));
  const base = { n: days.length, group: "future", x: (i) => fmtDate(days[i]), xTicks: days.map((d, i) => [i, fmtShort(d)]).filter(([i]) => i % 14 === 0) };
  const marks = [{ i: t, name: "dziś" }, ...(g ? [{ i: days.indexOf(g.day), name: "start" }] : [])];
  const duo = (name, color, v) => [{ type: "line", name, color, values: past(v) }, { type: "line", name: `${name}, prognoza`, color, dash: true, values: next(v) }];
  chart($("#future"), { ...base, height: 230, top: 18, noX: true, min: 0, marks, label: "Kondycja i zmęczenie w planie", series: [...duo("Kondycja", "#2563eb", c.fitness), ...duo("Zmęczenie", "#d97706", c.fatigue)] });
  chart($("#form"), { ...base, height: 120, fmt: signed, min: -30, max: 30, ticks: [-20, 0, 20], label: "Forma w planie", series: duo("Forma", "#334155", c.form).map((s) => ({ ...s, quiet: true })) });
  const at = (v, d) => v[days.indexOf(d)];
  $("#end").textContent = `Linia przerywana: jeśli plan zostanie wykonany. ${g
    ? `Rano w dniu startu: kondycja około ${num(at(c.fitness, g.day - 1))}, forma ${signed(at(c.form, g.day))}. Lekki spadek kondycji przed startem jest zamierzony.`
    : `Kondycja rośnie powoli: z ${num(at(c.fitness, TODAY - 1))} dziś do około ${num(c.fitness.at(-1))} za ${PLAN.length - NOW} tygodni. To normalne, nie warto gonić tej liczby.`}`;
}
function loadChart() {
  const n = PLAN.length;
  chart($("#load"), { n, height: 200, xName: "Tydzień", x: (i) => `Tydzień ${i + 1}, od ${fmtDay(weekStart(i + 1))}`, xTicks: range(0, n - 1).map((i) => [i, `${i + 1}`]), label: "Obciążenie zaplanowane i wykonane", selected: selected - 1,
    series: [{ type: "ghost", name: "Plan", color: "#cbd5e1", values: PLAN.map((w) => weekLoad(w)) }, { type: "bar", name: "Wykonane", color: "#2563eb", values: range(1, n).map((w) => (weekStart(w) < TODAY ? doneIn(w) : null)) }],
    onPick: (i) => pick(i + 1) });
}
/** What the app would say about a week after a workout is moved by hand. */
function warnings(days) {
  const out = [];
  days.forEach((x, i) => {
    const y = days[i + 1];
    if (x && y && ((x.hard && (y.hard || y.kind === "long")) || (x.kind === "long" && y.hard))) out.push(`${x.title} i ${y.title.toLowerCase()} wypadają dzień po dniu (${DAYS_SHORT[i]}, ${DAYS_SHORT[i + 1]}).`);
  });
  return out;
}
function weekView() {
  const w = selected, days = PLAN[w - 1], from = weekStart(w), warn = warnings(days), sports = ["run", "bike"].filter((s) => weekLoad(days, s));
  const rest = (i) => (answer === "yes" && w === NOW && from + i === MISSED ? "próg przeniesiony" : "odpoczynek");
  $("#week").innerHTML = card(`Tydzień ${w} · ${phaseText(w)}`, `
    <div class="row" style="margin-bottom:12px"><b>${fmtDay(from)} – ${fmtDay(from + 6)}</b>${sports.map((s) => `${sportTag(s)}<span class="note">${from < TODAY ? `${num(doneIn(w, s))} z ` : ""}${num(weekLoad(days, s))}</span>`).join("")}<span class="note">razem ${from < TODAY ? `${num(doneIn(w))} z ` : ""}${num(weekLoad(days))} obciążenia</span>${from > TODAY ? '<button type="button" class="btn small" id="other">Inne dni w tym tygodniu…</button>' : ""}</div>
    ${warn.length ? `<div class="banner" style="margin-bottom:16px"><p><b>Uwaga:</b> ${warn.join(" ")} Możesz tak zostawić.</p></div>` : ""}
    <div class="rows"><table><thead><tr><th>Dzień</th><th>Trening</th><th>Sport</th><th>Waga</th><th class="num">Czas</th><th class="num">Obciążenie</th><th>Stan</th><th>Przenieś na</th></tr></thead><tbody>${days.map((x, i) => {
    const d = from + i, name = `${DAYS_SHORT[i]} ${fmtShort(d)}${d === TODAY ? " <b>dziś</b>" : ""}`, acts = activitiesOn(d), a = acts.find((q) => q.plan);
    const extra = acts.filter((q) => !q.plan).map((q) => `<a href="activity.html#${q.id}">${q.title}</a> <span class="note">poza planem</span>`).join(", ");
    if (!x) return `<tr><td>${name}</td><td class="muted" colspan="7">${rest(i)}${extra ? ` · ${extra}` : ""}</td></tr>`;
    const st = statusOf(d);
    return `<tr class="${d === TODAY ? "on" : ""}"><td>${name}</td><td class="full"><button type="button" class="btn small" data-w="${d}">${x.title}</button>${a && a.sport !== x.sport ? ` <span class="note">zamiast tego: ${a.title.toLowerCase()}</span>` : ""}</td><td>${sportTag(x.sport)}</td><td>${x.importance}</td><td class="num">${a ? `${hmShort(a.sec / 60)} z ` : ""}${hmShort(x.min)}</td><td class="num" data-l="Obciążenie">${a ? `${num(a.load)} z ` : ""}${num(x.load)}</td><td>${a ? `<a href="activity.html#${a.id}">${statusChip(st)}</a>` : statusChip(st)}</td>
      <td>${d >= TODAY && x.kind !== "race" ? `<select data-move="${i}" aria-label="Przenieś ${x.title}"><option value="">Przenieś…</option>${range(0, 6).filter((k) => k !== i && from + k >= TODAY && days[k]?.kind !== "race").map((k) => `<option value="${k}">${DAYS[k]}</option>`).join("")}</select>` : ""}</td></tr>`;
  }).join("")}</tbody></table></div>`, { actions: `<button type="button" class="btn small" id="w-prev" aria-label="Poprzedni tydzień"${w > 1 ? "" : " disabled"}>‹</button><button type="button" class="btn small" id="w-next" aria-label="Następny tydzień"${w < PLAN.length ? "" : " disabled"}>›</button>` });
  $$("[data-w]").forEach((b) => b.addEventListener("click", () => workoutDialog(+b.dataset.w)));
  $$("[data-move]").forEach((s) => s.addEventListener("change", () => { const i = +s.dataset.move, k = +s.value; byHand(fromTo(days[i], i, k), `Tydzień ${w}.${days[k] ? ` Zamiana: ${fromTo(days[k], k, i)}.` : ""}`); [days[i], days[k]] = [days[k], days[i]]; const y = scrollY; planView(); scrollTo(0, y); }));
  $("#w-prev").onclick = () => pick(w - 1);
  $("#w-next").onclick = () => pick(w + 1);
  const other = $("#other");
  if (other) other.onclick = () => {
    const limits = [...(weekLimits[w] ?? cfg.limits)];
    dialog({ title: `Tydzień ${w}: inne dni`, body: `<p class="note">Tylko ten tydzień, ułożony od nowa: treningi przeniesione w nim ręcznie wrócą na swoje miejsca. Zwykłe dni zostają.</p><div class="row" style="gap:12px;margin-top:12px">${daySelects(limits)}</div>`, cancel: "Anuluj",
      actions: [{ label: "Ułóż ten tydzień", run: () => { if (limits.filter(Boolean).length >= 3) { weekLimits[w] = limits; PLAN[w - 1] = planWeek(w, { ...cfg, limits }); byHand(`Tydzień ${w}: inne dni`, `${limits.map((m, i) => m && `${DAYS_SHORT[i]} do ${hm(m)}`).filter(Boolean).join(", ")}.`); planView(); } else dialog({ title: "Za mało dni", body: "<p>Metoda potrzebuje co najmniej trzech. Tydzień zostaje bez zmian.</p>" }); } }] });
    onDays($(".dialog"), limits, () => {});
  };
}
function pick(w) {
  selected = Math.min(w, PLAN.length);
  $$(".phases div").forEach((el, k) => el.classList.toggle("on", PHASES[k] === phaseIn(PHASES, selected)));
  loadChart();
  weekView();
}

const daySelects = (limits) => DAYS.map((d, i) => `<label class="field"><span>${d}</span><select data-day="${i}">${[...new Set([0, 30, 45, 60, 75, 90, 120, 150, 180, limits[i]])].sort((a, b) => a - b).map((m) => `<option value="${m}"${m === limits[i] ? " selected" : ""}>${m ? `do ${hm(m)}` : "wolne"}</option>`).join("")}</select></label>`).join("");
const onDays = (root, limits, fn) => $$("[data-day]", root).forEach((s) => s.addEventListener("change", () => { limits[+s.dataset.day] = +s.value; fn(); }));

function goalView() {
  $("#aim").textContent = "Zmiany obejmą plan dopiero po przeliczeniu";
  if (!draft) {
    // A copy: the plan on the other tab keeps its goal until it is rebuilt.
    const event = cfg.goal ? { ...cfg.goal } : { sport: "run", km: 21, day: dn("2027-06-06") };
    draft = { goal: cfg.goal && event, method: cfg.method, sports: cfg.sports, limits: [...cfg.limits], event };
  }
  const g = draft.event, on = draft.goal != null, option = (v, t, cur) => `<option value="${v}"${String(v) === String(cur) ? " selected" : ""}>${t}</option>`;
  $("#view").innerHTML = `
    ${card("1. Cel", `<div class="stack"><div>${segmented("kind", [["general", "Ogólna sprawność"], ["event", "Start w zawodach"]], on ? "event" : "general")}</div>
      ${on ? `<div class="row" style="gap:16px;align-items:flex-end"><label class="field"><span>Sport</span><select id="e-sport">${option("run", "Bieg", g.sport)}${option("bike", "Rower", g.sport)}</select></label>
        <label class="field"><span>Dystans</span><select id="e-km">${Object.entries(EVENTS[g.sport]).map(([k, [, t]]) => option(k, t, g.km)).join("")}</select></label>
        <label class="field"><span>Data</span><input type="date" id="e-day" value="${Number.isFinite(g.day) ? isoOf(g.day) : ""}" min="${isoOf(weekStart(NOW + 2))}" max="${isoOf(weekStart(NOW + 30))}"></label>
        <label class="field"><span>Czas docelowy (opcjonalnie)</span><input size="8" placeholder="np. 1:45:00"></label></div>
        <p class="note">Tygodnie przed startem ułożą się w fazy. To, co już wykonane, zostaje.</p>`
    : '<p class="note">Bez daty i bez końca. Kiedy zapiszesz się na zawody, dodaj start tutaj: zmienią się tylko tygodnie przed nim.</p>'}</div>`)}
    ${card("2. Sporty w planie", `${segmented("sports", [["both", "Bieg i rower"], ["run", "Tylko bieg"], ["bike", "Tylko rower"]], draft.sports)}<p class="note" style="margin-top:8px">Jeden plan na oba sporty, żeby mocny rower nie wypadł dzień przed mocnym biegiem. Inne sporty nie są planowane, ale liczą się do kondycji i zmęczenia.</p>`)}
    <div><h2 class="sub-title" style="font-size:16px;margin:0 0 12px">3. Metoda</h2><div id="methods"></div></div>
    ${card("4. Kiedy możesz trenować", `<div class="row" style="gap:16px;align-items:flex-end">${daySelects(draft.limits)}</div><p class="note" style="margin-top:12px">Najdłuższa sesja w każdym dniu. Na najdłuższy dzień trafia długi rower, na drugi długi bieg. Pojedynczy tydzień zmienisz w planie.</p>`)}
    <div class="stack"><div class="banner" id="advice" hidden><p></p></div><div class="row"><button type="button" class="btn primary" id="build">Przelicz plan</button><span class="note">Tydzień ${NOW} i wykonane treningi zostają. Zmienią się tylko tygodnie od ${NOW + 1}.</span></div></div>`;
  methodPicker($("#methods"), draft.method, (k) => { draft.method = k; const y = scrollY; goalView(); scrollTo(0, y); });
  onSegment("kind", (v) => { draft.goal = v === "event" ? draft.event : null; goalView(); });
  onSegment("sports", (v) => { draft.sports = v; check(); });
  onDays($("#view"), draft.limits, check);
  if (on) {
    $("#e-sport").onchange = (e) => { g.sport = e.target.value; g.km = g.sport === "run" ? 21 : 100; goalView(); };
    $("#e-km").onchange = (e) => { g.km = +e.target.value; };
    $("#e-day").onchange = (e) => { g.day = e.target.value ? dn(e.target.value) : NaN; check(); };
  }
  check();
  $("#build").onclick = () => confirmDialog("Przeliczyć plan?", `Od tygodnia ${NOW + 1} plan powstanie na nowo: ${goalText(draft.goal)}, ${METHODS[draft.method].name}, ${SPORTS_TEXT[draft.sports]}. Ręczne zmiany w tych tygodniach przepadną.`, "Przelicz", () => {
    cfg = { goal: draft.goal && { ...draft.goal }, method: draft.method, sports: draft.sports, limits: [...draft.limits] };
    draft = null;
    weekLimits = {};
    rebuild(cfg);
    byHand("Plan przeliczony", `${goalText(cfg.goal)}, ${METHODS[cfg.method].name}, ${SPORTS_TEXT[cfg.sports]}.`);
    selected = NOW + 1;
    toTab("plan");
    scrollTo(0, 0);
  });
}
/** What cannot be built, and what can but is not advised. */
function check() {
  const n = draft.limits.filter(Boolean).length, g = draft.goal, ahead = g ? weekOf(g.day) - NOW : null;
  const stop = n < 3 ? `${n === 1 ? "Jeden dzień" : `${n} dni`} to za mało: potrzebne są co najmniej trzy.`
    : g && !Number.isFinite(g.day) ? "Podaj datę startu."
      : g && !(ahead >= 2 && ahead <= 30) ? "Start musi być za co najmniej dwa tygodnie i najwyżej trzydzieści."
        : g && draft.sports !== "both" && draft.sports !== g.sport ? "Sport startu musi być w planie." : "";
  const slot = assign(draft.limits, draft.sports), tight = [slot.first, slot.second].some((i) => draft.limits[i] < 60);
  const hint = [tight && "Mocny trening w dniu krótszym niż godzina może dostać mniej powtórzeń i krótszą rozgrzewkę.", draft.method === "polarized" && n < 5 && `80/20 przy ${n} dniach to mniej niż jeden mocny trening w tygodniu; lepsza będzie Piramida.`,
    g && draft.method === "steady" && "Stały próg nie szykuje formy na dzień startu; przed zawodami lepsza jest Piramida.",
    g && ahead < 8 && "Do startu zostało mniej niż osiem tygodni: plan tylko utrzyma formę i doda świeżości."].filter(Boolean).join(" ");
  $("#build").disabled = !!stop;
  $("#advice").hidden = !(stop || hint);
  $("#advice p").textContent = stop || hint;
}
const show = () => (tab === "plan" ? planView : goalView)();
onSegment("tab", (v) => { tab = v; show(); });
show();
if (hash === "propozycja") $("#propozycja").scrollIntoView();
