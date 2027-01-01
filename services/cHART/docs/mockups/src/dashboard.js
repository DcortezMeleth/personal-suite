const today = plannedOn(TODAY), rec = recovery(TODAY), week = weekOf(TODAY);
const weekDays = range(monday(TODAY), monday(TODAY) + 6);
const doneLoad = weekDays.flatMap(activitiesOn).reduce((s, a) => s + a.load, 0);
const yesterday = curves(TODAY - 8, TODAY - 1);
const lastOf = (v) => v[v.length - 1];
const formNow = lastOf(yesterday.fitness) - lastOf(yesterday.fatigue);
const recText = {
  rhr: (r) => `${num(r.avg)} ud./min, zwykle ${num(r.band[0])}–${num(r.band[1])}`,
  hrv: (r) => `${num(r.avg)} ms, zwykle ${num(r.band[0])}–${num(r.band[1])}`,
  sleep: (r) => `${hmShort(r.avg)} h, zwykle ${hmShort(r.band[0])}–${hmShort(r.band[1])}`,
};

frame(`
  <div class="head"><div><h1>Pulpit</h1><p class="sub">${DAYS[dow(TODAY)]}, ${fmtDate(TODAY)}</p></div><div class="row">${MOCK_CHIP}<span class="note">Garmin: zsynchronizowano o 7:42</span></div></div>
  <div class="grid g21">
    ${card("Dziś w planie", `<div class="grid g2"><div class="stack">
        <p class="value" style="margin:0">${today.title}</p>
        <div class="row">${sportTag(today.sport)}<span class="chip">${today.importance}</span><span class="chip">${hm(today.min)}</span><span class="chip">Obciążenie ~${num(today.load)}</span></div>
        <p>${today.purpose}. Wczoraj było spokojnie, jutro siła, więc jest miejsce na mocny dzień.</p>
        <div class="row"><a class="btn primary" href="plan.html#${isoOf(monday(TODAY))}">Zobacz w planie</a><button type="button" class="btn" id="details">Szczegóły</button></div>
      </div><div>${stepsList(today)}</div></div>`)}
    ${card("Regeneracja", `<div class="stack">${rec.map((r) => `<div class="row" style="justify-content:space-between"><div><b>${r.name}</b><p class="note">${r.avg == null ? "" : recText[r.key](r)}</p></div>${recoveryChip(r.state)}</div>`).join("")}
      <p class="note">Średnia z 7 dni wobec Twojej normy z ostatnich 60. Bez jednej łącznej oceny.</p></div>`)}
  </div>
  <div class="grid g4">
    ${tile("Kondycja", num(lastOf(yesterday.fitness)), `${signed(lastOf(yesterday.fitness) - yesterday.fitness[0])} od zeszłego tygodnia`)}
    ${tile("Zmęczenie", num(lastOf(yesterday.fatigue)), `${signed(lastOf(yesterday.fatigue) - yesterday.fatigue[0])} od zeszłego tygodnia`)}
    ${tile("Forma dziś rano", signed(formNow), "kondycja minus zmęczenie")}
    <div class="tile"><p class="label">Tydzień ${week} z 16 · ${phaseOf(week).name}</p><p class="value">${num(doneLoad)} <span class="note">z ${num(weekLoad(PLAN[week - 1]))} obciążenia</span></p><div class="meter" style="margin-top:6px"><i style="width:${(100 * doneLoad) / weekLoad(PLAN[week - 1])}%"></i></div></div>
  </div>
  <div class="head"><h2 style="font-size:18px">Trendy</h2>${segmented("range", [["42", "6 tygodni"], ["91", "3 miesiące"], ["182", "6 miesięcy"], ["364", "Rok"]], "182")}</div>
  ${card("Kondycja, zmęczenie, forma", '<div id="fit"></div><p class="sub-title">Forma</p><div id="form"></div>')}
  <div class="grid g2">
    ${card("Godziny w tygodniu według sportu", '<div id="volume"></div>')}
    ${card("Tempo spokojnych biegów", '<div id="pace"></div><p class="note" style="margin-top:8px">Średnie tempo w tygodniu przy tętnie około 140. Wyżej znaczy szybciej.</p>')}
    ${card("Tętno spoczynkowe", '<div id="rhr"></div>')}
    ${card("HRV w nocy", '<div id="hrv"></div>')}
    ${card("Sen", '<div id="sleep"></div>')}
    ${card("Kroki", '<div id="steps"></div>')}
  </div>
  ${card("Ostatnie aktywności", `<div class="scroll"><table><thead><tr><th>Dzień</th><th>Aktywność</th><th>Sport</th><th class="num">Czas</th><th class="num">Dystans</th><th class="num">Śr. tętno</th><th class="num">Obciążenie</th><th>Plan</th><th>Źródło</th></tr></thead><tbody>
    ${ACTIVITIES.slice(-6).reverse().map((a) => `<tr data-go="activity.html#${a.id}"><td>${DAYS_SHORT[dow(a.day)]} ${fmtShort(a.day)}</td><td><a href="activity.html#${a.id}">${a.title}</a></td><td>${sportTag(a.sport)}</td><td class="num">${clock(a.sec)}</td><td class="num">${a.dist ? km(a.dist) : "–"}</td><td class="num">${a.avgHr ?? "–"}</td><td class="num">${loadText(a)}</td><td>${statusChip(a.status)}</td><td>${sourceChip(a)}</td></tr>`).join("")}
  </tbody></table></div><p class="note" style="margin-top:12px">~ oznacza obciążenie szacowane, nie policzone z tętna.</p>`, { actions: '<a href="calendar.html">Kalendarz</a>' })}`);

$("#details").addEventListener("click", () => workoutDialog(TODAY));

function trends(length) {
  const days = range(TODAY - length + 1, TODAY), n = days.length, x = (i) => fmtDate(days[i]);
  const base = { n, x, xTicks: dayTicks(days) };
  // Today has a morning's form already, but no load yet.
  const c = curves(days[0], TODAY - 1);
  c.form.push(formNow);
  const start = days.indexOf(PLAN_START), marks = start > 0 ? [{ i: start, name: "początek planu" }] : [];
  chart($("#fit"), { ...base, height: 230, group: "fit", min: 0, noX: true, marks, label: "Kondycja i zmęczenie", series: [
    { type: "line", name: "Kondycja (42 dni)", color: "#2563eb", values: c.fitness, dotEnd: true },
    { type: "line", name: "Zmęczenie (7 dni)", color: "#d97706", values: c.fatigue, dotEnd: true }] });
  chart($("#form"), { ...base, height: 120, group: "fit", label: "Forma", fmt: signed, series: [{ type: "line", name: "Forma", color: "#334155", values: c.form, dotEnd: true }], ticks: [-20, 0, 20], min: -26, max: 26 });

  // Whole weeks only, except the current one.
  const weeks = [];
  for (let m = monday(days[0] + 6); m <= TODAY; m += 7) weeks.push(m);
  const inWeek = (m, f) => range(m, m + 6).flatMap(activitiesOn).filter(f);
  const wTicks = weeks.map((m, i) => [i, fmtShort(m)]).filter(([i]) => i % Math.ceil(weeks.length / 7) === 0);
  const wBase = { n: weeks.length, xName: "Tydzień od", x: (i) => `${fmtDay(weeks[i])}${weeks[i] === monday(TODAY) ? " (trwa)" : ""}`, xTicks: wTicks, height: 210 };
  chart($("#volume"), { ...wBase, label: "Godziny w tygodniu według sportu", fmt: (v) => num(v, 1) + " h", tickFmt: (v) => num(v) + " h",
    series: Object.entries(SPORTS).map(([k, s]) => ({ type: "bar", name: s.name, color: s.color, values: weeks.map((m) => inWeek(m, (a) => a.sport === k).reduce((t, a) => t + a.sec / 3600, 0)) })) });
  chart($("#pace"), { ...wBase, label: "Tempo spokojnych biegów", invert: true, fmt: (v) => clock(v), series: [{ type: "line", name: "Tempo /km", color: "#2563eb", dotEnd: true,
    values: weeks.map((m) => { const r = inWeek(m, (a) => a.kind === "easy" || a.kind === "long"); return r.length ? r.reduce((t, a) => t + a.sec, 0) / (r.reduce((t, a) => t + a.dist, 0) / 1000) : null; }) }] });

  const vital = (id, key, name, label) => chart($(id), { ...base, height: 190, label, series: [
    { type: "band", name: "Twoja norma", color: "#dbeafe", lo: days.map((d) => usual(key, d)?.[0] ?? null), hi: days.map((d) => usual(key, d)?.[1] ?? null) },
    { type: "line", name, color: "#2563eb", values: days.map((d) => (healthOn(d)[key] == null ? null : average7(key, d))), dotEnd: true }] });
  vital("#rhr", "rhr", "Średnia 7 dni (ud./min)", "Tętno spoczynkowe");
  vital("#hrv", "hrv", "Średnia 7 dni (ms)", "HRV");

  // Nights and steps by day while a bar is wide enough to see, then by week.
  const daily = length <= 91;
  const habit = (id, key, label, fmt, tickFmt, ref, ticks) => chart($(id), { ...(daily ? base : wBase), height: 190, label, fmt, tickFmt, ticks, refs: [ref],
    series: [{ type: "bar", name: daily ? label : `${label}, średnio na dobę`, color: "#2563eb", values: daily ? days.map((d) => healthOn(d)[key]) : weeks.map((m) => { const v = range(m, m + 6).map(healthOn).filter((h) => h && h[key] != null).map((h) => h[key]); return v.length ? mean(v) : null; }) }] });
  const avg = (key) => mean(lastDays(key, TODAY - 1, 60));
  habit("#sleep", "sleep", "Sen", (v) => `${hmShort(v)} h`, (v) => `${v / 60} h`, { value: avg("sleep"), name: `średnio z 60 dni: ${hmShort(avg("sleep"))} h` }, [0, 180, 360, 540]);
  habit("#steps", "steps", "Kroki", thousands, thousands, { value: avg("steps"), name: `średnio z 60 dni: ${thousands(avg("steps"))}` });
}
trends(182);
onSegment("range", (v) => trends(+v));
