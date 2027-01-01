// Each value over time against the owner's own usual range (METRICS §5, §6.1).
const VITALS = [
  { key: "sleep", name: "Sen", unit: "h", fmt: (v) => hmShort(v), tick: (v) => `${num(v / 60, v % 60 ? 1 : 0)} h`, step: 30, bad: "low", from: "Długość jest wiarygodna. Fazy snu zegarek rozpoznaje słabo, więc ich tu nie ma." },
  { key: "rhr", name: "Tętno spoczynkowe", unit: "ud./min", fmt: (v) => num(v), bad: "high", from: "Nagły wzrost bywa od choroby, upału, alkoholu albo zmęczenia; liczba nie mówi, od czego." },
  { key: "steps", name: "Kroki", unit: "na dobę", fmt: thousands, from: "Dzień bez zegarka jest przerwą, a nie zerem." },
  { key: "stress", name: "Stres", unit: "na 100", fmt: (v) => num(v), garmin: true, bad: "high", from: "Średnia dnia. Garmin nie podaje, jak ją liczy, więc nie wchodzi do naszych liczb." },
  { key: "battery", name: "Body Battery", unit: "na 100", fmt: (v) => num(v), garmin: true, bad: "low", from: "Najwyższa wartość rano. Tak jak stres: tylko pokazywana." },
  { key: "vo2", name: "VO₂max", unit: "ml/kg/min", fmt: (v) => num(v), garmin: true, raw: true, from: "Szacunek z biegów, potrafi mylić się o kilka jednostek. Liczy się kierunek. Na rowerze wymaga miernika mocy." },
];
const last = (v) => (v.key === "steps" ? TODAY - 1 : TODAY);
const now = (v) => (v.raw ? healthOn(TODAY)[v.key] : average7(v.key, last(v)));
function verdict(v) {
  const avg = now(v), band = usual(v.key, last(v));
  if (avg == null || !band) return '<span class="chip">– za mało danych</span>';
  const r = [band[0], band[1]].map((x) => +x.toFixed(1)), side = avg < r[0] ? "low" : avg > r[1] ? "high" : null;
  if (!side) return '<span class="chip ok">✓ jak zwykle</span>';
  return `<span class="chip ${v.bad === side ? "warn" : ""}">${side === "low" ? "↓ niżej" : "↑ wyżej"} niż zwykle</span>`;
}
const beds = lastDays("bed", TODAY, 30), bedMean = mean(beds), bedSpread = Math.sqrt(mean(beds.map((b) => (b - bedMean) ** 2)));
const bedClock = (b) => hmShort((Math.round(b) + 1440) % 1440);

frame(`<div class="head"><div><h1>Zdrowie</h1><p class="sub">Średnia z 7 dni wobec Twojej normy z ostatnich 60</p></div>${segmented("range", PERIODS, "182")}</div>
  <div class="grid g3">${VITALS.map((v) => tile(v.name + (v.garmin ? " · Garmin" : ""), `${v.fmt(now(v))} <span class="note">${v.unit}</span>`, verdict(v))).join("")}</div>
  <div class="grid g2">${VITALS.map((v) => card(v.name, `<div id="${v.key}"></div><p class="note" style="margin-top:8px">${v.key === "sleep" ? `Zasypiasz zwykle około ${bedClock(bedMean)}, z wahaniem ${num(bedSpread)} min (30 dni). ` : ""}${v.from}</p>`, { actions: v.garmin ? '<span class="chip">według Garmina</span>' : "" })).join("")}</div>
  <p class="note">Norma to środek Twoich własnych wyników, nie tabela dla ogółu. To nie jest porada medyczna. HRV dojdzie tutaj, jeśli Garmin je poda dla tego zegarka.</p>`);

function draw(length) {
  const days = range(TODAY - length + 1, TODAY), daily = length <= 91;
  for (const v of VITALS) {
    const bands = days.map((d) => usual(v.key, d));
    const series = [{ type: "band", name: "Twoja norma", color: "#dbeafe", lo: bands.map((b) => b?.[0] ?? null), hi: bands.map((b) => b?.[1] ?? null) }];
    // Single days are only readable over a short period.
    if (daily && !v.raw) series.push({ type: "dots", name: "Dzień", color: "#94a3b8", values: days.map((d) => healthOn(d)[v.key]) });
    series.push({ type: "line", name: v.raw ? "Szacunek" : "Średnia 7 dni", color: "#2563eb", dotEnd: true, values: days.map((d) => (healthOn(d)[v.key] == null ? null : v.raw ? healthOn(d)[v.key] : average7(v.key, d))) });
    const all = series.flatMap((s) => (s.type === "band" ? [...s.lo, ...s.hi] : s.values)).filter((x) => x != null), lo = Math.min(...all), hi = Math.max(...all);
    const hours = range(Math.floor(lo / 60), Math.ceil(hi / 60)).map((h) => h * 60);
    chart($(`#${v.key}`), { n: days.length, x: (i) => fmtDate(days[i]), xTicks: dayTicks(days), height: 200, label: v.name, fmt: v.fmt, tickFmt: v.tick,
      ...(v.key === "sleep" ? { ticks: hours, min: hours[0], max: hours.at(-1) } : v.raw ? { ticks: range(Math.floor(lo) - 1, Math.ceil(hi) + 1), min: Math.floor(lo) - 1, max: Math.ceil(hi) + 1 } : {}), series });
  }
}
draw(182);
onSegment("range", (v) => draw(+v));
