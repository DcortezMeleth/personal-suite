// "Is it paying off?" without load: METRICS §6.3 and ROADMAP 2.6.
const FIXED = [135, 145], RUNS = ACTIVITIES.filter((a) => a.sport === "run" && a.avgHr != null);
/** Pace where the pulse is in the band, after the first 12 minutes; null when too little is left. */
function pacedAt(a) {
  const s = a.stream, v = s.pace.filter((_, i) => s.t[i] > 720 && s.hr[i] >= FIXED[0] && s.hr[i] <= FIXED[1]);
  return v.length >= 40 ? mean(v) : null;
}
const EASY = RUNS.filter((a) => a.kind === "easy" || a.kind === "long").map((a) => ({ a, pace: pacedAt(a) })).filter((r) => r.pace);
/** The fastest `meters` anywhere inside a run, in seconds. */
function bestIn(a, meters) {
  const { t, dist } = a.stream;
  let best = null;
  for (let i = -1, j = 0; j < t.length; j++) {
    const from = (k) => (k < 0 ? [0, 0] : [t[k], dist[k]]);
    while (i + 1 < j && dist[j] - from(i + 1)[1] >= meters) i++;
    const [t0, d0] = from(i), d = dist[j] - d0;
    if (d >= meters) { const sec = ((t[j] - t0) * meters) / d; if (best == null || sec < best) best = sec; }
  }
  return best;
}
const DISTANCES = [[1000, "1 km"], [5000, "5 km"], [10000, "10 km"], [21097, "Półmaraton"]];
const BESTS = new Map(DISTANCES.map(([m]) => [m, RUNS.map((a) => ({ a, sec: bestIn(a, m) })).filter((r) => r.sec)]));
const median = (v) => { const s = [...v].sort((a, b) => a - b), k = s.length >> 1; return s.length % 2 ? s[k] : (s[k - 1] + s[k]) / 2; };
const monthOf = (d) => isoOf(d).slice(0, 7);
let length = 364, distance = 5000;

frame(`<div class="head"><div><h1>Postępy</h1><p class="sub">Czy trening się opłaca, niezależnie od tego, ile go było</p></div>${segmented("range", PERIODS, "364")}</div>
  <div class="grid g3" id="tiles"></div>
  ${card("Tempo przy stałym tętnie", `<div id="pace"></div><p class="note" style="margin-top:8px">Spokojne biegi, tylko odcinki przy tętnie ${FIXED[0]}–${FIXED[1]}, bez pierwszych 12 minut. Wyżej znaczy szybciej. Upał i zmęczenie przesuwają pojedyncze biegi, więc liczy się mediana miesiąca. Kliknij punkt, żeby otworzyć bieg.</p>`)}
  ${card("Najlepsze czasy na dystansie", '<div id="best"></div><p class="note" style="margin-top:8px">Najszybszy odcinek tej długości w każdym miesiącu, także wewnątrz dłuższego biegu. Kliknij punkt, żeby otworzyć bieg.</p>', { actions: segmented("dist", DISTANCES, 5000) })}
  ${card("Rekordy okresu", '<div class="rows" id="records"></div>')}
  <p class="note">Rower nie ma tu wykresu: prędkość za bardzo zależy od wiatru i górek, a miernika mocy nie ma. Szacunek VO₂max z Garmina jest na stronie <a href="health.html">Zdrowie</a>.</p>`);

/** Round times for an axis: whole fives of seconds, or minutes. */
function timeTicks(v) {
  const lo = Math.min(...v), hi = Math.max(...v), step = [5, 10, 15, 30, 60, 120, 300, 600].find((s) => (hi - lo) / s <= 4) || 1200;
  return range(Math.floor(lo / step), Math.ceil(hi / step)).map((k) => k * step);
}
const timeAxis = (v) => { const ticks = timeTicks(v); return { ticks, min: ticks[0], max: ticks.at(-1) }; };
const few = (host, text) => { host.innerHTML = `<p class="sub" style="padding:24px 0">${text}</p>`; $("[data-table]", host.closest(".card"))?.remove(); host.closest(".card").classList.remove("as-table"); };
function draw() {
  const days = range(TODAY - length + 1, TODAY), at = (d) => d - days[0], inside = (r) => r.a.day >= days[0];
  const base = { n: days.length, x: (i) => fmtDate(days[i]), xTicks: dayTicks(days), invert: true, fmt: clock, height: 240 };
  const open = (rows) => (i) => { const near = [...rows].sort((p, q) => Math.abs(at(p.a.day) - i) - Math.abs(at(q.a.day) - i))[0]; if (near && Math.abs(at(near.a.day) - i) <= Math.max(1, days.length / 60)) location.href = `activity.html#${near.a.id}`; };
  const spread = (rows, value) => { const v = Array(days.length).fill(null); rows.forEach((r) => { v[at(r.a.day)] = value(r); }); return v; };
  const easyRuns = EASY.filter(inside), months = [...new Set(easyRuns.map((r) => monthOf(r.a.day)))].map((m) => ({ m, v: median(easyRuns.filter((r) => monthOf(r.a.day) === m).map((r) => r.pace)) }));
  const medians = new Map(months.map(({ m, v }) => [m, v]));
  if (easyRuns.length < 4) few($("#pace"), "Za mało spokojnych biegów w tym okresie, żeby coś powiedzieć.");
  else chart($("#pace"), { ...base, label: "Tempo przy stałym tętnie", ...timeAxis(easyRuns.map((r) => r.pace)), onPick: open(easyRuns), series: [
    { type: "dots", name: "Bieg (/km)", color: "#84b9f3", values: spread(easyRuns, (r) => r.pace) },
    { type: "line", name: "Mediana miesiąca (/km)", color: "#1e40af", values: days.map((d) => medians.get(monthOf(d)) ?? null), dotEnd: true }] });

  const name = DISTANCES.find(([m]) => m === distance)[1], tries = BESTS.get(distance).filter(inside);
  const monthly = [...new Set(tries.map((r) => monthOf(r.a.day)))].map((m) => tries.filter((r) => monthOf(r.a.day) === m).reduce((p, q) => (q.sec < p.sec ? q : p)));
  if (monthly.length < 2) few($("#best"), `${name}: za mało tak długich biegów w tym okresie. Wybierz dłuższy okres albo krótszy dystans.`);
  else chart($("#best"), { ...base, label: `Najlepsze czasy, ${name}`, ...timeAxis(monthly.map((r) => r.sec)), onPick: open(monthly), series: [{ type: "dots", name: `Najlepszy w miesiącu, ${name}`, color: "#2563eb", values: spread(monthly, (r) => r.sec) }] });

  const record = (m) => { const v = BESTS.get(m).filter(inside); return v.length ? v.reduce((p, q) => (q.sec < p.sec ? q : p)) : null; };
  $("#records").innerHTML = `<table><thead><tr><th>Dystans</th><th class="num">Czas</th><th class="num">Tempo</th><th>Dzień</th><th>Bieg</th></tr></thead><tbody>${DISTANCES.map(([m, t]) => { const r = record(m); return r ? `<tr data-go="activity.html#${r.a.id}"><td><b>${t}</b></td><td class="num">${clock(r.sec)}</td><td class="num">${clock(r.sec / (m / 1000))} /km</td><td>${fmtDate(r.a.day)}</td><td><a href="activity.html#${r.a.id}">${r.a.title}</a></td></tr>` : `<tr><td><b>${t}</b></td><td class="muted" colspan="4">brak tak długiego biegu</td></tr>`; }).join("")}</tbody></table>`;
  const gain = months.length > 1 ? months[0].v - months.at(-1).v : null, five = record(5000);
  const month = (m) => `${MONTHS[+m.slice(5) - 1]} ${m.slice(0, 4)}`;
  $("#tiles").innerHTML = tile(`Tempo przy tętnie ${FIXED[0]}–${FIXED[1]}`, months.length ? `${clock(months.at(-1).v)} /km` : "–", "mediana tego miesiąca")
    + tile("Zmiana w okresie", gain == null ? "–" : `${num(Math.abs(gain))} s/km ${gain >= 0 ? "szybciej" : "wolniej"}`, gain == null ? "za mało miesięcy" : `przy tym samym tętnie, ${month(months[0].m)} → ${month(months.at(-1).m)}`)
    + tile("Najlepsze 5 km", five ? clock(five.sec) : "–", five ? fmtDate(five.a.day) : "brak w tym okresie");
}
draw();
onSegment("range", (v) => { length = +v; draw(); });
onSegment("dist", (v) => { distance = +v; draw(); });
