const today = plannedOn(TODAY), rec = recovery(TODAY), night = healthOn(TODAY), before = healthOn(TODAY - 1);
const weekDays = range(monday(TODAY), monday(TODAY) + 6);
const doneLoad = weekDays.flatMap(activitiesOn).reduce((s, a) => s + a.load, 0), planLoad = weekLoad(PLAN[NOW - 1]);
const lately = curves(TODAY - 8, TODAY - 1), lastOf = (v) => v[v.length - 1];
const formNow = lastOf(lately.fitness) - lastOf(lately.fatigue);
const recText = {
  rhr: (r) => `${num(r.avg)} ud./min, zwykle ${num(r.band[0])}–${num(r.band[1])}`,
  sleep: (r) => `${hmShort(r.avg)} h, zwykle ${hmShort(r.band[0])}–${hmShort(r.band[1])}`,
};
const figure = (label, value, note) => `<div><p class="label">${label}</p><p class="value">${value}</p><p class="note">${note}</p></div>`;
const since = (v) => `${signed(lastOf(v) - v[0])} od zeszłego tygodnia`;

frame(`
  <div class="head"><div><h1>Pulpit</h1><p class="sub">${DAYS[dow(TODAY)]}, ${fmtDate(TODAY)}</p></div><span class="note">Garmin: zsynchronizowano o 7:42</span></div>
  <section class="card today-strip" aria-label="Dziś">
    <div><p class="label">Dziś w planie</p><p class="value">${today.title}</p>
      <div class="row" style="margin-top:4px">${sportTag(today.sport)}<span class="chip">${hm(today.min)}</span><span class="chip">${today.segs[0].target}</span></div>
      <p style="margin-top:8px">Wtorkowy próg przepadł. <a href="plan.html#propozycja">Jest propozycja, żeby zrobić go dziś</a>.</p>
      <div class="row" style="margin-top:8px"><button type="button" class="btn small" id="details">Szczegóły</button></div></div>
    <div><p class="label">Regeneracja</p>${rec.map((r) => `<div class="row" style="justify-content:space-between;margin-top:8px"><div><b>${r.name}</b><p class="note">${r.avg == null ? "" : recText[r.key](r)}</p></div>${recoveryChip(r.state)}</div>`).join("")}
      <p class="note" style="margin-top:8px">Według Garmina: Body Battery rano ${night.battery}, stres wczoraj ${before.stress}. <a href="health.html">Zdrowie</a></p></div>
    <div><p class="label">Ten tydzień</p><p class="value">${num(doneLoad)} <span class="note">z ${num(planLoad)} obciążenia</span></p>
      <div class="meter" style="margin:6px 0"><i style="width:${(100 * doneLoad) / planLoad}%"></i></div>
      <p class="note">${phaseText(NOW)}. Cel: ogólna sprawność. <a href="plan.html">Plan</a></p></div>
  </section>
  ${card("Kondycja, zmęczenie, forma", `<div class="numbers">
      ${figure("Kondycja", num(lastOf(lately.fitness)), since(lately.fitness))}
      ${figure("Zmęczenie", num(lastOf(lately.fatigue)), since(lately.fatigue))}
      ${figure("Forma dziś rano", signed(formNow), "kondycja minus zmęczenie")}</div>
    <div id="fit"></div><p class="sub-title">Forma</p><div id="form"></div>
    <p class="note" style="margin-top:8px">Kondycja mówi, ile trenujesz, a nie jak szybko biegasz; to drugie pokazują <a href="progress.html">Postępy</a>. Kliknij dzień, żeby zobaczyć jego aktywności w kalendarzu.</p>`, { actions: segmented("range", PERIODS, "182") })}
  ${card("Godziny w tygodniu według sportu", '<div id="volume"></div>')}
  ${card("Ostatnie aktywności", `<div class="rows"><table><thead><tr><th>Dzień</th><th>Aktywność</th><th>Sport</th><th class="num">Czas</th><th class="num">Dystans</th><th class="num">Śr. tętno</th><th class="num">Obciążenie</th><th>Plan</th><th>Źródło</th></tr></thead><tbody>
    ${ACTIVITIES.slice(-6).reverse().map((a) => `<tr data-go="activity.html#${a.id}"><td>${DAYS_SHORT[dow(a.day)]} ${fmtShort(a.day)}</td><td><a href="activity.html#${a.id}">${a.title}</a></td><td>${sportTag(a.sport)}</td><td class="num">${clock(a.sec)}</td><td class="num">${a.dist ? km(a.dist) : ""}</td><td class="num" data-l="Tętno">${a.avgHr ?? "–"}</td><td class="num" data-l="Obciążenie">${loadText(a)}</td><td>${statusChip(a.status)}</td><td>${sourceChip(a)}</td></tr>`).join("")}
  </tbody></table></div><p class="note" style="margin-top:12px">~ oznacza obciążenie szacowane, nie policzone z tętna.</p>`, { actions: '<a href="calendar.html">Kalendarz</a>' })}`);

$("#details").addEventListener("click", () => workoutDialog(TODAY));

function trends(length) {
  const days = range(TODAY - length + 1, TODAY);
  const base = { n: days.length, x: (i) => fmtDate(days[i]), xTicks: dayTicks(days), group: "fit", onPick: (i) => { location.href = `calendar.html#week=${isoOf(monday(days[i]))}`; } };
  // Today has a morning's form already, but no load yet.
  const c = curves(days[0], TODAY - 1);
  c.form.push(formNow);
  const start = days.indexOf(PLAN_START), marks = start > 0 ? [{ i: start, name: "początek planu" }] : [];
  chart($("#fit"), { ...base, height: 250, min: 0, noX: true, marks, label: "Kondycja i zmęczenie", series: [
    { type: "line", name: "Kondycja (42 dni)", color: "#2563eb", values: c.fitness, dotEnd: true },
    { type: "line", name: "Zmęczenie (7 dni)", color: "#d97706", values: c.fatigue, dotEnd: true }] });
  chart($("#form"), { ...base, height: 120, label: "Forma", fmt: signed, series: [{ type: "line", name: "Forma", color: "#334155", values: c.form, dotEnd: true }], ticks: [-20, 0, 20], min: -26, max: 26 });
  const { weeks, base: weekly } = weeksOf(days);
  const hours = (m, sport) => range(m, m + 6).flatMap(activitiesOn).filter((a) => a.sport === sport).reduce((t, a) => t + a.sec / 3600, 0);
  chart($("#volume"), { ...weekly, label: "Godziny w tygodniu według sportu", fmt: (v) => num(v, 1) + " h", tickFmt: (v) => num(v, v % 1 ? 1 : 0) + " h",
    series: Object.entries(SPORTS).map(([k, s]) => ({ type: "bar", name: s.name, color: s.color, values: weeks.map((m) => hours(m, k)) })) });
}
trends(182);
onSegment("range", (v) => trends(+v));
