const METHODS = {
  pyramid: { name: "Piramida", when: "Na start z datą", split: [80, 15, 5], days: "3–6 dni w tygodniu",
    idea: "Dużo spokojnego biegania, długi bieg co tydzień i jeden lub dwa mocniejsze dni, głównie na progu. Kolejne fazy prowadzą do startu.",
    plus: "Wybacza opuszczone treningi: większość tygodnia można przesunąć albo pominąć.", minus: "Przy krótkich startach i dużym stażu inne metody mogą dać więcej." },
  steady: { name: "Stały próg", when: "Między startami, bez daty", split: [75, 25, 0], days: "4–6 dni w tygodniu",
    idea: "Ten sam tydzień w kółko: dwa lub trzy treningi tuż pod progiem, reszta spokojnie. Bez faz.",
    plus: "Najprostszy do utrzymania; nie trzeba wybierać celu.", minus: "Nie szykuje formy na konkretny dzień. Popularny, ale słabo zbadany." },
  base: { name: "Spokojna baza", when: "Po przerwie lub chorobie", split: [100, 0, 0], days: "3–5 dni w tygodniu",
    idea: "Tylko spokojne biegi pod górną granicą tętna. Raz w miesiącu porównanie tempa przy tym samym tętnie.",
    plus: "Najmniejsze ryzyko przy powrocie.", minus: "Po kilku tygodniach brakuje mocniejszego bodźca." },
};
let method = "pyramid", tab = "plan", asked = true;
let selected = weekOf(TODAY);
const wanted = /^#(\d{4}-\d{2}-\d{2})$/.exec(location.hash);
if (wanted) { const w = weekOf(dn(wanted[1])); if (w >= 1 && w <= 16) selected = w; }
if (location.hash === "#method") tab = "method";
// Next week as the app proposes it after the two bad days: no growth.
const softWeek = planWeek(11, RECIPE[9][0] / RECIPE[10][0]);
const normalWeek = PLAN[10];

frame(`<div class="head"><div><h1>Plan</h1><p class="sub">Półmaraton, ${fmtDate(RACE_DAY)}</p></div><div class="row">${MOCK_CHIP}${segmented("tab", [["plan", "Plan"], ["method", "Cel i metoda"]], tab)}</div></div><div id="view" class="grid" style="grid-template-columns:minmax(0,1fr)"></div>`);

const weekStart = (w) => PLAN_START + 7 * (w - 1);
const doneIn = (w) => range(weekStart(w), weekStart(w) + 6).flatMap(activitiesOn).reduce((s, a) => s + a.load, 0);

function planView() {
  const now = weekOf(TODAY), end = curves(RACE_DAY, RACE_DAY);
  $("#view").innerHTML = `
    <div class="grid g4">
      ${tile("Do startu", `${RACE_DAY - TODAY} dni`, `${DAYS[dow(RACE_DAY)]}, ${fmtDay(RACE_DAY)}`)}
      ${tile("Cel", "1:45:00", "4:58 /km, realny przy obecnym progu")}
      ${tile("Teraz", `Tydzień ${now} z 16`, `${phaseOf(now).name}. ${phaseOf(now).about}`)}
      ${tile("Metoda", METHODS[method].name, '<a href="#method" id="change">Zmień cel lub metodę</a>')}
    </div>
    ${asked ? `<div class="banner"><p><b>Propozycja po zeszłym tygodniu.</b> Interwały były skrócone, a rower wypadł. Tydzień 11 mógłby zostać na poziomie tygodnia 10: obciążenie ${num(weekLoad(softWeek))} zamiast ${num(weekLoad(normalWeek))}, krócej na spokojnie, mocne dni bez zmian.</p><button type="button" class="btn small primary" id="yes">Przyjmij</button><button type="button" class="btn small" id="no">Zostaw plan</button></div>` : ""}
    ${card("Obciążenie tygodni", `<div class="phases">${PHASES.map((p) => `<div class="${phaseOf(selected) === p ? "on" : ""}" style="flex:${p.to - p.from + 1} 1 0;min-width:0" title="${p.name}: ${p.about}">${p.name}</div>`).join("")}</div><div id="load"></div><p class="note" style="margin-top:8px">Wybierz tydzień, żeby zobaczyć jego treningi. Co czwarty tydzień jest lżejszy.</p>`)}
    <div id="week"></div>
    ${card("Dokąd prowadzi plan", `<div id="future"></div><p class="sub-title">Forma</p><div id="form"></div><p class="note" style="margin-top:8px">Linia przerywana: jeśli plan zostanie wykonany. Rano w dniu startu: kondycja około ${num(end.fitness[0] - (race().load - end.fitness[0]) / 41)}, forma ${signed(end.form[0])}. Spadek kondycji przed startem jest zamierzony.</p>`)}`;
  $("#change").addEventListener("click", (e) => { e.preventDefault(); $('[data-seg="tab"] [data-v="method"]').click(); });
  const answer = (ok) => { asked = false; PLAN[10] = ok ? softWeek : normalWeek; if (ok) selected = 11; planView(); };
  if (asked) { $("#yes").onclick = () => answer(true); $("#no").onclick = () => answer(false); }
  loadChart(); weekView();

  const days = range(PLAN_START, RACE_DAY), t = days.indexOf(TODAY), c = curves(PLAN_START, RACE_DAY);
  const past = (v) => v.map((x, i) => (i < t ? x : null)), next = (v) => v.map((x, i) => (i >= t - 1 ? x : null));
  const base = { n: days.length, group: "future", x: (i) => fmtDate(days[i]), xTicks: days.map((d, i) => [i, fmtShort(d)]).filter(([i]) => i % 14 === 0) };
  const marks = [{ i: t, name: "dziś" }, { i: days.length - 1, name: "start" }];
  const duo = (name, color, v) => [{ type: "line", name, color, values: past(v) }, { type: "line", name: `${name}, prognoza`, color, dash: true, values: next(v) }];
  chart($("#future"), { ...base, height: 230, top: 18, noX: true, min: 0, marks, label: "Kondycja i zmęczenie do startu", series: [...duo("Kondycja", "#2563eb", c.fitness), ...duo("Zmęczenie", "#d97706", c.fatigue)] });
  chart($("#form"), { ...base, height: 120, fmt: signed, min: -30, max: 30, ticks: [-20, 0, 20], label: "Forma do startu", series: duo("Forma", "#334155", c.form).map((s) => ({ ...s, quiet: true })) });
}
function loadChart() {
  chart($("#load"), { n: 16, height: 200, xName: "Tydzień", x: (i) => `Tydzień ${i + 1}, od ${fmtDay(weekStart(i + 1))}`, xTicks: range(0, 15).map((i) => [i, `${i + 1}`]), label: "Obciążenie zaplanowane i wykonane", selected: selected - 1,
    series: [{ type: "ghost", name: "Plan", color: "#cbd5e1", values: PLAN.map(weekLoad) }, { type: "bar", name: "Wykonane", color: "#2563eb", values: range(1, 16).map((w) => (weekStart(w) < TODAY ? doneIn(w) : null)) }],
    onPick: (i) => { selected = i + 1; $$(".phases div").forEach((el, k) => el.classList.toggle("on", PHASES[k] === phaseOf(selected))); loadChart(); weekView(); } });
}
/** What the app would say about a week after a workout is moved by hand. */
function warnings(w) {
  const days = PLAN[w - 1], out = [];
  days.forEach((x, i) => {
    const y = days[i + 1];
    if (x && y && (x.hard || x.kind === "long") && (y.hard || y.kind === "long") && y.kind !== "race") out.push(`${x.title} i ${y.title.toLowerCase()} wypadają dzień po dniu (${DAYS_SHORT[i]}, ${DAYS_SHORT[i + 1]}).`);
  });
  return out;
}
function weekView() {
  const w = selected, days = PLAN[w - 1], from = weekStart(w), warn = warnings(w);
  $("#week").innerHTML = card(`Tydzień ${w} · ${phaseOf(w).name} · ${fmtDay(from)} – ${fmtDay(from + 6)}`, `
    ${warn.length ? `<div class="banner" style="margin-bottom:16px"><p><b>Uwaga:</b> ${warn.join(" ")} Możesz tak zostawić.</p></div>` : ""}
    <div class="scroll"><table><thead><tr><th>Dzień</th><th>Trening</th><th>Po co</th><th>Waga</th><th class="num">Czas</th><th class="num">Obciążenie</th><th>Stan</th><th>Przenieś na</th></tr></thead><tbody>${days.map((x, i) => {
    const d = from + i;
    if (!x) return `<tr><td>${DAYS_SHORT[i]} ${fmtShort(d)}</td><td class="muted" colspan="7">odpoczynek</td></tr>`;
    const st = statusOf(d), a = activitiesOn(d).find((q) => q.plan);
    return `<tr class="${d === TODAY ? "on" : ""}"><td>${DAYS_SHORT[i]} ${fmtShort(d)}${d === TODAY ? " <b>dziś</b>" : ""}</td><td><button type="button" class="btn small" data-w="${d}">${x.title}</button></td><td>${x.purpose}</td><td>${x.importance}</td><td class="num">${a ? `${hmShort(a.sec / 60)} z ` : ""}${hmShort(x.min)}</td><td class="num">${a ? `${num(a.load)} z ` : ""}${num(x.load)}</td><td>${a ? `<a href="activity.html#${a.id}">${statusChip(st)}</a>` : statusChip(st)}</td>
      <td>${d >= TODAY && x.kind !== "race" ? `<select data-move="${i}" aria-label="Przenieś ${x.title}"><option value="">–</option>${range(0, 6).filter((k) => k !== i && from + k >= TODAY && days[k]?.kind !== "race").map((k) => `<option value="${k}">${DAYS[k]}</option>`).join("")}</select>` : ""}</td></tr>`;
  }).join("")}</tbody></table></div>`, { actions: `<span class="note">Plan ${num(weekLoad(days))}${from < TODAY ? `, wykonano ${num(doneIn(w))}` : ""}</span><button type="button" class="btn small" id="w-prev" aria-label="Poprzedni tydzień"${w > 1 ? "" : " disabled"}>‹</button><button type="button" class="btn small" id="w-next" aria-label="Następny tydzień"${w < 16 ? "" : " disabled"}>›</button>` });
  $$("[data-w]").forEach((b) => b.addEventListener("click", () => workoutDialog(+b.dataset.w)));
  $$("[data-move]").forEach((s) => s.addEventListener("change", () => { const i = +s.dataset.move, k = +s.value; [days[i], days[k]] = [days[k], days[i]]; weekView(); }));
  $("#w-prev").onclick = () => pick(w - 1);
  $("#w-next").onclick = () => pick(w + 1);
}
function pick(w) { selected = w; $$(".phases div").forEach((el, k) => el.classList.toggle("on", PHASES[k] === phaseOf(w))); loadChart(); weekView(); }

const DAY_LIMITS = [0, 60, 60, 60, 45, 90, 150];
function methodView() {
  const shade = ["#84b9f3", "#2563eb", "#1e3a5f"], names = ["spokojnie", "umiarkowanie", "mocno"];
  $("#view").innerHTML = `
    ${card("1. Cel", `<div class="row" style="gap:16px;align-items:flex-end">
      <label class="field"><span>Rodzaj</span><select id="goal"><option>Start w zawodach</option><option>Ogólna sprawność</option></select></label>
      <span class="row race" style="gap:16px"><label class="field"><span>Dystans</span><select><option>5 km</option><option>10 km</option><option selected>Półmaraton</option><option>Maraton</option></select></label>
      <label class="field"><span>Data</span><input type="date" value="${isoOf(RACE_DAY)}"></label><label class="field"><span>Czas docelowy (opcjonalnie)</span><input value="1:45:00" size="8"></label></span></div>`)}
    <div><h2 class="sub-title" style="font-size:16px;margin:0 0 12px">2. Metoda</h2><div class="grid g3">${Object.entries(METHODS).map(([k, m]) => `<section class="tile method ${k === method ? "on" : ""}">
      <div class="row" style="justify-content:space-between"><h3 style="font-size:16px">${m.name}</h3>${k === method ? '<span class="chip both">✓ Wybrana</span>' : k === "pyramid" ? '<span class="chip">Polecana na start</span>' : ""}</div>
      <p class="note">${m.when} · ${m.days}</p><p>${m.idea}</p>
      <div><div class="split" role="img" aria-label="${m.split.map((v, i) => `${names[i]} ${v}%`).join(", ")}">${m.split.map((v, i) => (v ? `<i style="flex:${v};background:${shade[i]}${i ? "" : ";color:#0f172a"}" title="${names[i]} ${v}%">${v >= 15 ? v + "%" : ""}</i>` : "")).join("")}</div>
      <p class="legend" style="margin:6px 0 0">${m.split.map((v, i) => (v ? `<span><i class="box" style="background:${shade[i]}"></i>${names[i]}${v < 15 ? ` ${v}%` : ""}</span>` : "")).join("")}</p></div>
      <p><b>Za:</b> ${m.plus}</p><p><b>Przeciw:</b> ${m.minus}</p>${k === method ? "" : `<button type="button" class="btn" data-m="${k}">Wybierz</button>`}</section>`).join("")}</div>
      <p class="note" style="margin-top:8px">Podział czasu na intensywności jest przybliżony.</p></div>
    ${card("3. Kiedy możesz trenować", `<div class="row" style="gap:16px;align-items:flex-end">${DAYS.map((d, i) => `<label class="field"><span>${d}</span><select data-day="${i}">${[0, 30, 45, 60, 90, 120, 150, 180].map((m) => `<option value="${m}"${m === DAY_LIMITS[i] ? " selected" : ""}>${m ? `do ${hm(m)}` : "wolne"}</option>`).join("")}</select></label>`).join("")}</div><p class="note" id="days" style="margin-top:12px"></p>`)}
    <div class="row"><button type="button" class="btn primary" id="build">Przelicz plan</button><span class="note" id="built">Wykonane treningi zostają. Zmienią się tylko tygodnie od następnego.</span></div>`;
  const count = () => { const n = DAY_LIMITS.filter(Boolean).length; $("#days").textContent = n < 3 ? `${n} dni to za mało na tę metodę: potrzebne są co najmniej trzy.` : `Dni z treningiem: ${n}. Długi bieg trafi na najdłuższy z nich. Pojedynczy tydzień można zmienić osobno.`; $("#build").disabled = n < 3; };
  $$("[data-day]").forEach((s) => s.addEventListener("change", () => { DAY_LIMITS[+s.dataset.day] = +s.value; count(); }));
  count();
  $("#goal").addEventListener("change", (e) => { $(".race").style.display = e.target.selectedIndex ? "none" : ""; });
  $$("[data-m]").forEach((b) => b.addEventListener("click", () => confirmDialog(`Zmienić metodę na: ${METHODS[b.dataset.m].name}?`, "Tydzień 10 zostaje bez zmian. Od tygodnia 11 plan powstanie na nowo, a historia i kondycja się nie zmienią.", "Zmień metodę", () => { method = b.dataset.m; methodView(); $("#built").textContent = "Metoda zmieniona. W makiecie treningi na wykresie pozostają te same."; })));
  $("#build").addEventListener("click", () => confirmDialog("Przeliczyć plan?", `Tygodnie 11–16 powstaną na nowo: ${METHODS[method].name}, dni i limity jak wyżej. Start od średniego obciążenia z ostatnich czterech tygodni: ${num(mean([6, 7, 8, 9].map(doneIn)))}.`, "Przelicz", () => { $("#built").textContent = "Przeliczono (makieta: treningi pozostają te same)."; }));
}
const show = () => (tab === "plan" ? planView : methodView)();
onSegment("tab", (v) => { tab = v; show(); });
show();
