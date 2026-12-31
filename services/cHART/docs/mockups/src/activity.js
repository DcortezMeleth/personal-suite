const ZONE_COLORS = ["#84b9f3", "#519ced", "#2563eb", "#1e40af", "#1e3a5f"];
frame('<div id="page" class="grid" style="grid-template-columns:minmax(0,1fr)"></div>');

function render() {
  const a = activityById(location.hash.slice(1)) || ACTIVITIES[ACTIVITIES.length - 1];
  const i = ACTIVITIES.indexOf(a), prev = ACTIVITIES[i - 1], next = ACTIVITIES[i + 1], s = a.stream, p = a.plan;
  const both = a.sources.length > 1, move = a.dist > 0, hasHr = a.avgHr != null;
  const twin = a.maybeDuplicate ? activityById(a.maybeDuplicate) : ACTIVITIES.find((x) => x.maybeDuplicate === a.id);
  const recent = ACTIVITIES.slice(-40).reverse();
  if (!recent.includes(a)) recent.push(a);

  const floors = zoneFloors(ATHLETE), inZone = [0, 0, 0, 0, 0];
  let below = 0;
  if (hasHr) s.hr.forEach((hr) => { let z = -1; floors.forEach((f, k) => { if (hr >= f) z = k; }); if (z < 0) below += 15; else inZone[z] += 15; });
  const climb = Math.round((a.dist / 1000) * (4 + rnd(a.day, 41) * 6));

  $("#page").innerHTML = `
    <div class="head"><div><p class="note">${DAYS[dow(a.day)]}, ${fmtDate(a.day)}, ${a.start}</p><h1>${a.title}</h1>
      <div class="row" style="margin-top:6px">${sportTag(a.sport)}${sourceChip(a)}${statusChip(a.status)}</div></div>
      <div class="row">${MOCK_CHIP}<select id="pick" aria-label="Wybierz aktywność">${recent.map((r) => `<option value="${r.id}"${r === a ? " selected" : ""}>${fmtShort(r.day)} · ${r.title}</option>`).join("")}</select>
      <button type="button" class="btn" id="prev" aria-label="Poprzednia"${prev ? "" : " disabled"}>‹</button><button type="button" class="btn" id="next" aria-label="Następna"${next ? "" : " disabled"}>›</button></div></div>
    ${twin ? `<div class="banner"><p><b>Możliwy duplikat.</b> ${a.maybeDuplicate ? "Ten zapis" : "Osobny zapis ze Stravy"} pokrywa się w czasie z ${a.maybeDuplicate ? "zapisem z zegarka" : "tą aktywnością"}, ale różni się długością. Dopóki nie zdecydujesz, liczą się oba.</p>
      <a class="btn small" href="#${twin.id}">Pokaż drugi</a><button type="button" class="btn small" id="join">Połącz w jedną</button><button type="button" class="btn small" id="apart">To dwie różne</button></div>` : ""}
    <div class="grid g4">
      ${tile("Czas", clock(a.sec), "w ruchu")}
      ${move ? tile("Dystans", km(a.dist), a.sport === "gym" ? "" : `${climb} m w górę`) : tile("Wysiłek", "5 na 10", "wpisany ręcznie")}
      ${move ? tile(a.sport === "bike" ? "Prędkość" : "Tempo", speedText(a.sport, a.sec / (a.dist / 1000)), "średnio") : tile("Średnie tętno", hasHr ? a.avgHr : "–", "ud./min")}
      ${tile("Obciążenie", loadText(a), a.estimated ? (a.kind === "gym" ? "szacowane z wysiłku i czasu" : "szacowane: brak tętna") : "z tętna; godzina na progu = 100")}
    </div>
    <div class="grid g21">
      ${card(move ? `Tętno i ${a.sport === "bike" ? "prędkość" : "tempo"}` : "Tętno", `${hasHr ? '<p class="sub-title" style="margin-top:0">Tętno, ud./min</p><div id="hr"></div>' : '<p class="sub">Ten zapis nie ma tętna.</p>'}${move ? `<p class="sub-title">${a.sport === "bike" ? "Prędkość, km/h" : "Tempo, min/km (wyżej = szybciej)"}</p><div id="pace"></div>` : ""}`)}
      <div class="grid" style="align-content:start">
        ${card("Czas w strefach", hasHr ? `<div class="scroll"><table><tbody>${inZone.map((sec, k) => `<tr><td style="white-space:nowrap"><b>${k + 1}</b> ${ZONE_NAMES[k]}</td><td style="width:40%"><i style="display:block;height:12px;border-radius:0 4px 4px 0;background:${ZONE_COLORS[k]};width:${(100 * sec) / Math.max(...inZone, 1)}%"></i></td><td class="num">${clock(sec)}</td></tr>`).reverse().join("")}</tbody></table></div><p class="note" style="margin-top:8px">Poniżej strefy 1: ${clock(below)}. Strefy obowiązujące w dniu aktywności, <a href="settings.html#zones">zmień w ustawieniach</a>.</p>` : '<p class="sub">Bez tętna nie da się policzyć stref.</p>')}
        ${card("Plan a wykonanie", p ? `<dl><dt>Plan</dt><dd>${p.title}</dd><dt>Czas</dt><dd>${hm(a.sec / 60)} z ${hm(p.min)}</dd><dt>Obciążenie</dt><dd>${loadText(a)} z ~${num(p.load)}</dd>${p.reps ? `<dt>Powtórzenia</dt><dd>${a.workout.reps ? a.workout.reps[0] : 0} z ${p.reps[0]}</dd>` : ""}</dl><p style="margin-top:12px"><a href="plan.html#${isoOf(monday(a.day))}">Tydzień ${weekOf(a.day)} w planie</a></p>` : '<p class="sub">Ta aktywność nie należy do planu.</p>')}
      </div>
    </div>
    <div class="grid g2">
      ${move ? card("Okrążenia", '<div class="scroll" id="laps" style="max-height:420px;overflow:auto"></div>', { actions: a.workout.reps ? segmented("laps", [["seg", "Według treningu"], ["km", "Co kilometr"]], "seg") : "" }) : card("Okrążenia", '<p class="sub">Trening siłowy nie ma okrążeń.</p>')}
      ${card(both ? "Połączona z dwóch zapisów" : "Zapis źródłowy", sources(a, both, climb), { actions: both ? '<button type="button" class="btn small" id="split">Rozdziel</button>' : "" })}
    </div>
    <div class="card"><div class="body row" style="justify-content:space-between"><label class="row"><input type="checkbox" id="count" checked> Uwzględniaj w sumach i kondycji</label><span class="note" id="count-note">Odznacz, gdy zapis jest błędny, na przykład zegarek został włączony.</span></div></div>`;

  // Half-minute means: enough for an hour on a screen, and the repeats survive.
  const n = Math.floor(s.t.length / 2), at = (k) => k * 2;
  const every = Math.max(1, Math.ceil(a.sec / 60 / 8 / 5) * 5) * 2;
  const base = { n, group: "act", right: hasHr ? 56 : 12, x: (k) => `${clock(s.t[at(k)])}${move ? ` · ${num(s.dist[at(k)] / 1000, 2)} km` : ""}`, xName: "Czas", xTicks: range(0, n - 1).filter((k) => k % every === 0).map((k) => [k, `${k / 2} min`]) };
  const pair = (v) => range(0, n - 1).map((k) => (v[at(k)] + v[at(k) + 1]) / 2);
  if (hasHr) chart($("#hr"), { ...base, height: 230, noX: move, min: 85, max: 195, ticks: [100, 120, 140, 160, 180], label: "Tętno", zones: floors.map((f, k) => ({ from: f, to: floors[k + 1] || ATHLETE.max, color: ZONE_COLORS[k], name: `strefa ${k + 1}` })),
    refs: [{ value: ATHLETE.threshold, name: `próg: ${ATHLETE.threshold}` }], series: [{ type: "line", name: "Tętno", color: "#dc2626", values: pair(s.hr) }] });
  if (move) chart($("#pace"), a.sport === "bike"
    ? { ...base, height: 170, label: "Prędkość", fmt: (v) => num(v, 1), tickFmt: (v) => num(v), min: 20, max: 34, series: [{ type: "line", name: "Prędkość", color: "#2563eb", values: pair(s.pace.map((v) => 3600 / v)) }] }
    : { ...base, height: 170, label: "Tempo", invert: true, fmt: clock, min: 240, max: 430, ticks: [240, 300, 360, 420], series: [{ type: "line", name: "Tempo", color: "#2563eb", values: pair(s.pace) }] });
  if (move) { laps(a, a.workout.reps ? "seg" : "km"); onSegment("laps", (v) => laps(a, v)); }

  $("#pick").addEventListener("change", (e) => { location.hash = e.target.value; });
  $("#prev").onclick = () => { location.hash = prev.id; };
  $("#next").onclick = () => { location.hash = next.id; };
  $("#count").addEventListener("change", (e) => { $("#count-note").textContent = e.target.checked ? "Liczy się do sum i kondycji." : "Zostaje na liście, ale nie liczy się do sum i kondycji."; });
  const note = (id, title, text, label) => { const b = $(id); if (b) b.addEventListener("click", () => confirmDialog(title, text, label, () => { b.disabled = true; b.textContent = "Zapisane (makieta)"; })); };
  note("#split", "Rozdzielić zapisy?", "Powstaną dwie aktywności i obie będą liczone. Kolejne synchronizacje już ich nie połączą.", "Rozdziel");
  note("#join", "Połączyć w jedną aktywność?", "Liczby wezmę z Garmina, tytuł ze Stravy. Obciążenie policzy się raz. Można to później cofnąć.", "Połącz");
  note("#apart", "Zostawić osobno?", "Obie aktywności będą liczone, a to pytanie już nie wróci.", "Zostaw osobno");
}

function laps(a, mode) {
  const s = a.stream, out = [], hasHr = a.avgHr != null, size = a.sport === "bike" ? 5000 : 1000;
  let from = 0, d0 = 0;
  const cut = (to, name) => { const hr = s.hr.slice(from, to), d = s.dist[to - 1] - d0, sec = (to - from) * 15; out.push({ name, sec, d, hr: mean(hr), max: Math.max(...hr) }); from = to; d0 = s.dist[to - 1]; };
  s.t.forEach((_, k) => {
    const end = k === s.t.length - 1;
    if (mode === "seg" ? end || s.seg[k + 1] !== s.seg[k] : end || s.dist[k] - d0 >= size) cut(k + 1, mode === "seg" ? a.workout.segs[s.seg[k]].label : `${out.length + 1}`);
  });
  const work = (l) => /^(Próg|Tempo|Interwał) /.test(l.name);
  $("#laps").innerHTML = `<table><thead><tr><th>${mode === "seg" ? "Odcinek" : "Nr"}</th><th class="num">Czas</th><th class="num">Dystans</th><th class="num">${a.sport === "bike" ? "Prędkość" : "Tempo"}</th><th class="num">Śr. tętno</th><th class="num">Maks.</th></tr></thead><tbody>${
    out.map((l) => `<tr><td>${work(l) ? `<b>${l.name}</b>` : l.name}</td><td class="num">${clock(l.sec)}</td><td class="num">${num(l.d / 1000, 2)} km</td><td class="num">${speedText(a.sport, l.sec / (l.d / 1000))}</td><td class="num">${hasHr ? num(l.hr) : "–"}</td><td class="num">${hasHr ? l.max : "–"}</td></tr>`).join("")}</tbody></table>`;
}

/** Every source record, field by field; the shaded cell is the one in use. */
function sources(a, both, climb) {
  const id = String(10000000 + Math.floor(rnd(a.day, 61) * 89999999));
  const dist = a.dist ? km(a.dist) : "–", hr = a.avgHr ? `${a.avgHr} / ${a.maxHr}` : "–";
  const garmin = { title: a.garminTitle, start: a.start, time: clock(a.sec), dist, up: a.dist ? `${climb} m` : "–", hr, file: "FIT, oryginał", id: `G-${id}`, when: `${fmtDay(a.day)}, po treningu` };
  const strava = { title: a.title, start: a.start, time: clock(a.sec - (both ? 14 : 0)), dist: a.dist ? km(a.dist - (both ? 100 : 0)) : "–", up: a.dist ? `${climb + (both ? 7 : 0)} m` : "–", hr, file: both ? "FIT, ten sam" : "GPX", id: `S-${id.split("").reverse().join("")}`, when: `${fmtDay(ARCHIVE_DAY)}, z archiwum` };
  const rows = [["title", "Tytuł", "strava"], ["start", "Początek", "garmin"], ["time", "Czas", "garmin"], ["dist", "Dystans", "garmin"], ["up", "W górę", "garmin"], ["hr", "Tętno śr. / maks.", "garmin"], ["file", "Plik", "garmin"], ["id", "Identyfikator", null], ["when", "Pobrano", null]];
  const table = (cols) => `<div class="scroll"><table><thead><tr><th>Pole</th>${cols.map(([n]) => `<th>${n}</th>`).join("")}</tr></thead><tbody>${rows.map(([k, label, win]) => `<tr><td class="sub">${label}</td>${cols.map(([, rec, key]) => `<td class="${both && win === key ? "win" : ""}">${rec[k]}</td>`).join("")}</tr>`).join("")}</tbody></table></div>`;
  if (both) return `${table([["Garmin", garmin, "garmin"], ["Strava", strava, "strava"]])}<p class="note" style="margin-top:12px">Niebieskie pola trafiły do aktywności: liczby z Garmina, tytuł ze Stravy. Połączone, bo oba zapisy pochodzą z tego samego pliku zegarka.</p>`;
  return table([a.sources[0] === "garmin" ? ["Garmin", garmin, "garmin"] : ["Strava", strava, "strava"]]) + (a.day > ARCHIVE_DAY ? `<p class="note" style="margin-top:12px">Archiwum Stravy sięga ${fmtDay(ARCHIVE_DAY)}; tytuł stamtąd dojdzie z następnym.</p>` : "");
}
addEventListener("hashchange", () => { render(); scrollTo(0, 0); });
render();
