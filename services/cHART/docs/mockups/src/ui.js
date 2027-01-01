// Formatting, the page frame, dialogs and one small chart function.

const MONTHS = ["styczeń", "luty", "marzec", "kwiecień", "maj", "czerwiec", "lipiec", "sierpień", "wrzesień", "październik", "listopad", "grudzień"];
const MONTHS_OF = ["stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "września", "października", "listopada", "grudnia"];
const DAYS = ["poniedziałek", "wtorek", "środa", "czwartek", "piątek", "sobota", "niedziela"];
const DAYS_SHORT = ["pon.", "wt.", "śr.", "czw.", "pt.", "sob.", "niedz."];
const parts = (d) => { const [y, m, day] = isoOf(d).split("-").map(Number); return { y, m: m - 1, day }; };
const fmtDay = (d) => { const p = parts(d); return `${p.day} ${MONTHS_OF[p.m]}`; };
const fmtDate = (d) => `${fmtDay(d)} ${parts(d).y}`;
const fmtShort = (d) => { const p = parts(d); return `${p.day}.${String(p.m + 1).padStart(2, "0")}`; };
const num = (x, digits = 0) => x.toFixed(digits).replace("-", "−").replace(".", ",");
const signed = (x) => (Math.round(x) > 0 ? "+" : "") + num(Math.round(x));
const thousands = (x) => String(Math.round(x)).replace(/\B(?=(\d{3})+$)/g, "\u00a0");
const clock = (s) => {
  s = Math.round(s);
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), ss = String(s % 60).padStart(2, "0");
  return h ? `${h}:${String(m).padStart(2, "0")}:${ss}` : `${m}:${ss}`;
};
const hm = (min) => { min = Math.round(min); return min >= 60 ? `${Math.floor(min / 60)} h ${String(min % 60).padStart(2, "0")} min` : `${min} min`; };
const hmShort = (min) => `${Math.floor(Math.round(min) / 60)}:${String(Math.round(min) % 60).padStart(2, "0")}`;
const km = (m) => num(m / 1000, 1) + " km";
const speedText = (sport, pace) => (sport === "bike" ? num(3600 / pace, 1) + " km/h" : clock(pace) + " /km");
const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => [...root.querySelectorAll(sel)];

// ---- Pieces --------------------------------------------------------------
const sportTag = (s) => `<span class="row" style="gap:6px;flex-wrap:nowrap"><i class="dot" style="background:${SPORTS[s].color}"></i>${SPORTS[s].name}</span>`;
const statusChip = (s) => `<span class="chip ${STATUS[s].cls}">${STATUS[s].icon} ${STATUS[s].name}</span>`;
const sourceChip = (a) => a.sources.length > 1
  ? '<span class="chip both" title="Połączona z dwóch źródeł">Garmin + Strava</span>'
  : `<span class="chip">${a.sources[0] === "garmin" ? "Garmin" : "Strava"}</span>`;
const sourceMark = (a) => a.sources.length > 1
  ? '<span class="src both" title="Garmin + Strava, połączone">G+S</span>'
  : a.sources[0] === "garmin" ? '<span class="src" title="Tylko Garmin">G</span>' : '<span class="src" title="Tylko Strava">S</span>';
const RECOVERY_TEXT = { ok: "w normie", out: "poza normą", none: "brak danych" };
const recoveryChip = (state) => `<span class="chip ${state === "out" ? "warn" : state === "ok" ? "ok" : ""}">${{ ok: "✓", out: "!", none: "–" }[state]} ${RECOVERY_TEXT[state]}</span>`;
const loadText = (a) => (a.estimated ? "~" : "") + num(a.load);
const card = (title, body, { id = "", actions = "" } = {}) =>
  `<section class="card"${id ? ` id="${id}"` : ""}><header><h2>${title}</h2><div class="row actions">${actions}</div></header><div class="body">${body}</div></section>`;
const tile = (label, value, note) => `<div class="tile"><p class="label">${label}</p><p class="value">${value}</p><p class="note">${note}</p></div>`;
const segmented = (name, options, current) =>
  `<div class="seg" data-seg="${name}">${options.map(([v, t]) => `<button type="button" data-v="${v}" aria-pressed="${v === current}">${t}</button>`).join("")}</div>`;
function onSegment(name, fn) {
  $$(`[data-seg="${name}"] button`).forEach((b) => b.addEventListener("click", () => {
    $$("button", b.parentNode).forEach((x) => x.setAttribute("aria-pressed", x === b));
    fn(b.dataset.v);
  }));
}

function frame(html) {
  const here = document.body.dataset.page;
  const link = (page, text) => `<li><a href="${page}.html"${page === here ? ' aria-current="page"' : ""}>${text}</a></li>`;
  // From a file there is no app to go back to.
  const back = location.protocol === "file:" ? "" : '<a href="/makiety">Wszystkie makiety</a>';
  document.body.innerHTML = `
    <nav class="nav"><span class="app">cHART</span>
      <div><h2>Trening</h2><ul>${link("today", "Dziś")}${link("dashboard", "Pulpit")}${link("calendar", "Kalendarz")}${link("activity", "Aktywności")}${link("plan", "Plan")}</ul></div>
      <div><h2>Postęp i zdrowie</h2><ul>${link("progress", "Postępy")}${link("health", "Zdrowie")}</ul></div>
      <div><h2>Aplikacja</h2><ul>${link("settings", "Ustawienia")}</ul></div>
      <ul class="foot"><li class="other" title="Poza makietą">delFIN</li><li class="other" title="Poza makietą">belFER</li></ul>
    </nav><div class="page"><p class="mockbar"><b>Makieta.</b> Wszystkie dane są zmyślone i nic się nie zapisuje. ${back}</p><main></main></div><div id="tip" role="status"></div>`;
  $("main").innerHTML = html;
}

/** Rows that lead somewhere: by mouse anywhere, by keyboard on their link. */
document.addEventListener("click", (e) => {
  const row = e.target.closest("tr[data-go]");
  if (row && !e.target.closest("a, button, select")) location.href = row.dataset.go;
});

// ---- Dialogs (never the browser's own) -----------------------------------
function dialog({ title, body, actions = [], cancel = "Zamknij" }) {
  const back = document.createElement("div"), before = document.activeElement;
  back.className = "backdrop";
  back.innerHTML = `<div class="dialog" role="dialog" aria-modal="true" aria-label="${title}"><h2>${title}</h2>${body}
    <footer><button type="button" class="btn" data-i="-1">${cancel}</button>${actions.map((a, i) => `<button type="button" class="btn ${a.cls || "primary"}" data-i="${i}">${a.label}</button>`).join("")}</footer></div>`;
  const close = () => { back.remove(); document.removeEventListener("keydown", key); if (before) before.focus(); };
  const key = (e) => {
    if (e.key === "Escape") close();
    if (e.key !== "Tab") return;
    const all = $$("button, a, select, input", back), first = all[0], last = all[all.length - 1];
    if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
    else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
  };
  back.addEventListener("mousedown", (e) => { if (e.target === back) close(); });
  $$("footer button", back).forEach((b) => b.addEventListener("click", () => {
    close();
    const a = actions[+b.dataset.i];
    if (a) a.run();
  }));
  document.addEventListener("keydown", key);
  document.body.append(back);
  $("footer button", back).focus();
}
const confirmDialog = (title, message, label, run, danger = false) =>
  dialog({ title, body: `<p style="color:var(--n-600)">${message}</p>`, cancel: "Anuluj", actions: [{ label, run, cls: danger ? "danger" : "primary" }] });

const stepsList = (w) => {
  // Repeats are folded: "5 × (3 min + 2 min)" says it better than ten rows.
  const li = (t, what, target) => `<li><span>${t}</span><span>${what}</span><span>${target}</span></li>`;
  if (!w.reps) return `<ol class="steps">${w.segs.map((s) => li(`${s.min} min`, s.label, s.target)).join("")}</ol>`;
  const [n, m] = w.reps, s = w.segs, rest = s[2];
  return `<ol class="steps">${li(`${s[0].min} min`, s[0].label, s[0].target)}${li(`${n} × ${m} min`, w.kind === "intervals" ? "Mocno" : "Równo i pod kontrolą", s[1].target)}${
    li(`${rest.min} min`, rest.label, rest.target)}${li(`${s[s.length - 1].min} min`, "Schłodzenie", s[s.length - 1].target)}</ol>`;
};
function workoutDialog(d) {
  const w = plannedOn(d), st = statusOf(d);
  dialog({
    title: w.title,
    body: `<div class="stack"><p class="sub">${DAYS[dow(d)]}, ${fmtDate(d)} · ${phaseText(weekOf(d)).toLowerCase()}</p>
      <div class="row">${statusChip(st)}<span class="chip">${w.importance}</span><span class="chip">Obciążenie ~${num(w.load)}</span><span class="chip">${hm(w.min)}</span></div>
      <p><b>Po co:</b> ${w.purpose.toLowerCase()}.</p>${stepsList(w)}</div>`,
    actions: document.body.dataset.page === "plan" ? [] : [{ label: "Otwórz w planie", run: () => { location.href = `plan.html#${isoOf(monday(d))}`; } }],
  });
}

// ---- Charts --------------------------------------------------------------
const GROUPS = {};
function niceTicks(lo, hi, n = 4) {
  const raw = (hi - lo) / n, p = 10 ** Math.floor(Math.log10(raw));
  const step = [1, 2, 2.5, 5, 10].map((m) => m * p).find((s) => s >= raw);
  const out = [];
  for (let v = Math.ceil(lo / step) * step; v <= hi + step * 1e-6; v += step) out.push(v);
  return out;
}
/**
 * One chart on one axis, drawn into `host`. A column per index 0..n-1.
 * `right` widens the right margin, where the names of `zones` go.
 *   series: { type: line|dots|bar|ghost|band, name, color, values | lo+hi, dash, area }
 * Bars stack; "ghost" is a wide pale bar behind them (what was planned).
 * Charts naming the same `group` share their crosshair.
 */
function chart(host, o) {
  const fmt = o.fmt || ((v) => num(v)), n = o.n;
  const bars = o.series.filter((s) => s.type === "bar"), ghosts = o.series.filter((s) => s.type === "ghost");
  const all = [];
  for (let i = 0; i < n; i++) if (bars.length) all.push(bars.reduce((t, s) => t + (s.values[i] || 0), 0));
  o.series.forEach((s) => { if (s.type === "band") all.push(...s.lo, ...s.hi); else if (s.type !== "bar") all.push(...s.values); });
  (o.refs || []).forEach((r) => all.push(r.value));
  const known = all.filter((v) => v != null);
  let lo = o.min != null ? o.min : bars.length || ghosts.length ? 0 : Math.min(...known), hi = o.max != null ? o.max : Math.max(...known);
  if (o.min == null && lo !== 0) lo -= (hi - lo) * 0.08;
  if (o.max == null) hi += (hi - lo) * 0.08;
  const ticks = o.ticks || niceTicks(lo, hi, o.height < 130 ? 2 : 4);
  const legend = o.series.filter((s) => s.name && !s.quiet);

  host.innerHTML = `${legend.length > 1 ? `<div class="legend">${legend.map((s) => `<span><i class="${s.type === "line" ? "" : s.type === "dots" ? "box round" : "box"}" style="background:${s.dash ? `repeating-linear-gradient(90deg,${s.color} 0 4px,transparent 4px 7px)` : s.color}"></i>${s.name}</span>`).join("")}</div>` : ""}
    <div class="plot" tabindex="0" role="img" aria-label="${o.label}. Strzałki w lewo i w prawo odczytują wartości."></div><div class="tbl"></div>`;
  const plot = $(".plot", host), tip = $("#tip");
  const cell = (s, i) => (s.type === "band" ? (s.lo[i] == null ? null : `${fmt(s.lo[i])}–${fmt(s.hi[i])}`) : s.values[i] == null ? null : (s.fmt || fmt)(s.values[i]));
  const named = o.series.filter((s) => s.name);

  // The same numbers as a table, one button per card.
  const every = Math.max(1, Math.ceil(n / 400));
  let rows = "";
  for (let i = 0; i < n; i += every) rows += `<tr><td>${o.x(i)}</td>${named.map((s) => `<td class="num">${cell(s, i) ?? "–"}</td>`).join("")}</tr>`;
  $(".tbl", host).innerHTML = `<table><thead><tr><th>${o.xName || "Dzień"}</th>${named.map((s) => `<th class="num">${s.name}</th>`).join("")}</tr></thead><tbody>${rows}</tbody></table>`;
  const box = host.closest(".card"), actions = box && $(".actions", box);
  if (actions && !$("[data-table]", actions)) {
    actions.insertAdjacentHTML("beforeend", '<button type="button" class="btn small" data-table aria-pressed="false">Tabela</button>');
    const b = $("[data-table]", actions);
    b.addEventListener("click", () => { const on = box.classList.toggle("as-table"); b.textContent = on ? "Wykres" : "Tabela"; b.setAttribute("aria-pressed", on); });
  }

  const L = 44, R = o.right || 12, T = o.top || 10, B = o.noX ? 8 : 24, H = o.height;
  let bw = 1, current = null;
  const y = (v) => { const k = (v - lo) / (hi - lo); return o.invert ? T + k * (H - T - B) : H - B - k * (H - T - B); };
  const x = (i) => L + (i + 0.5) * bw;
  function draw() {
    const W = plot.clientWidth;
    if (!W) return;
    bw = (W - L - R) / n;
    let s = "";
    (o.zones || []).forEach((z) => {
      const a = y(Math.min(hi, z.to)), b = y(Math.max(lo, z.from));
      if (b - a > 1) s += `<rect x="${L}" y="${a}" width="${W - L - R}" height="${b - a}" fill="${z.color}" opacity=".1"/>${b - a > 12 ? `<text x="${W - R + 6}" y="${(a + b) / 2 + 4}">${z.name}</text>` : ""}`;
    });
    ticks.forEach((t) => { s += `<line x1="${L}" x2="${W - R}" y1="${y(t)}" y2="${y(t)}" stroke="${t === 0 ? "#94a3b8" : "#e2e8f0"}"/><text x="${L - 6}" y="${y(t) + 4}" text-anchor="end">${(o.tickFmt || fmt)(t)}</text>`; });
    if (!o.noX) {
      let last = -99;
      o.xTicks.forEach(([i, t]) => { const px = x(i); if (px - last < 46) return; last = px; s += `<text x="${px}" y="${H - 6}" text-anchor="${px > W - R - 20 ? "end" : "middle"}">${t}</text>`; });
    }
    if (o.selected != null) s += `<rect x="${L + o.selected * bw}" y="${T}" width="${bw}" height="${H - T - B}" fill="#dbeafe" opacity=".6"/>`;
    const column = (cx, w, top, bottom, r, color) => { const h = bottom - top; r = Math.min(r, w / 2, h); return h <= 0 ? "" : `<path fill="${color}" d="M${cx - w / 2} ${bottom}v${-(h - r)}q0 ${-r} ${r} ${-r}h${w - 2 * r}q${r} 0 ${r} ${r}v${h - r}z"/>`; };
    ghosts.forEach((g) => g.values.forEach((v, i) => { if (v) s += column(x(i), Math.min(24, bw * 0.8), y(v), y(0), 4, g.color); }));
    const w = Math.max(1, Math.min(ghosts.length ? 12 : 24, bw * (ghosts.length ? 0.4 : 0.7), bw > 5 ? bw - 2 : bw * 0.8));
    for (let i = 0; i < n && bars.length; i++) {
      const col = bars.filter((b) => b.values[i]);
      let base = 0;
      col.forEach((b, k) => { const top = base + b.values[i]; s += column(x(i), w, y(top), y(base) - (k ? 2 : 0), k === col.length - 1 ? 4 : 0, b.color); base = top; });
    }
    o.series.forEach((q) => {
      if (q.type === "band") {
        let up = "", down = "";
        q.lo.forEach((v, i) => { if (v == null) return; up += `${up ? "L" : "M"}${x(i)} ${y(q.hi[i])}`; down = `L${x(i)} ${y(v)}` + down; });
        if (up) s += `<path d="${up}${down}Z" fill="${q.color}"/>`;
      } else if (q.type === "dots") {
        q.values.forEach((v, i) => { if (v != null) s += `<circle cx="${x(i)}" cy="${y(v)}" r="4" fill="${q.color}" stroke="#fff" stroke-width="1.5"/>`; });
      } else if (q.type === "line") {
        let d = "", pen = false, end = null;
        q.values.forEach((v, i) => { if (v == null) { pen = false; return; } d += `${pen ? "L" : "M"}${x(i).toFixed(1)} ${y(v).toFixed(1)}`; pen = true; end = i; });
        if (end == null) return;
        s += `<path d="${d}" fill="none" stroke="${q.color}" stroke-width="2" stroke-linejoin="round" stroke-linecap="${q.dash ? "butt" : "round"}"${q.dash ? ' stroke-dasharray="5 4"' : ""}/>`;
        if (q.dotEnd) s += `<circle cx="${x(end)}" cy="${y(q.values[end])}" r="4" fill="${q.color}" stroke="#fff" stroke-width="2"/>`;
      }
    });
    (o.refs || []).forEach((r) => { s += `<line x1="${L}" x2="${W - R}" y1="${y(r.value)}" y2="${y(r.value)}" stroke="#64748b" stroke-width="1.5" stroke-dasharray="6 4"/><text class="ref" x="${L + 6}" y="${y(r.value) - 5}">${r.name}</text>`; });
    (o.marks || []).forEach((m) => { const right = x(m.i) > W - 110; s += `<line x1="${x(m.i)}" x2="${x(m.i)}" y1="${T}" y2="${H - B}" stroke="#334155"/><text class="ref" x="${x(m.i) + (right ? -5 : 5)}" y="${T + 9}" text-anchor="${right ? "end" : "start"}">${m.name}</text>`; });
    plot.innerHTML = `<svg height="${H}" viewBox="0 0 ${W} ${H}" preserveAspectRatio="none">${s}<g class="cur"></g></svg>`;
    if (o.onPick) plot.style.cursor = "pointer";
  }
  function cursor(i) {
    const g = $(".cur", plot);
    if (!g) return;
    g.innerHTML = i == null ? "" : `<line x1="${x(i)}" x2="${x(i)}" y1="${T}" y2="${H - B}" stroke="#94a3b8"/>${o.series.filter((s) => (s.type === "line" || s.type === "dots") && s.values[i] != null).map((s) => `<circle cx="${x(i)}" cy="${y(s.values[i])}" r="4" fill="${s.color}" stroke="#fff" stroke-width="2"/>`).join("")}`;
  }
  const peers = o.group ? (GROUPS[o.group] = GROUPS[o.group] || []) : [];
  const me = { host, cursor, named, cell };
  if (o.group) { for (let k = peers.length - 1; k >= 0; k--) if (!peers[k].host.isConnected || peers[k].host === host) peers.splice(k, 1); peers.push(me); }
  function show(i, px, py) {
    current = i;
    const shown = o.group ? peers : [me];
    shown.forEach((p) => p.cursor(i));
    if (i == null) { tip.style.display = "none"; return; }
    const lines = shown.flatMap((p) => p.named.map((s) => [s, p.cell(s, i)])).filter(([, v]) => v != null);
    tip.innerHTML = `<strong>${o.x(i)}</strong>${lines.map(([s, v]) => `<div><i class="dot" style="background:${s.color}"></i>${s.name}<b>${v}</b></div>`).join("") || "<div>brak danych</div>"}`;
    tip.style.display = "block";
    const W = tip.offsetWidth;
    tip.style.left = `${px + 16 + W > innerWidth ? px - W - 16 : px + 16}px`;
    tip.style.top = `${Math.max(8, Math.min(py - 20, innerHeight - tip.offsetHeight - 8))}px`;
  }
  const at = (e) => Math.max(0, Math.min(n - 1, Math.floor((e.clientX - plot.getBoundingClientRect().left - L) / bw)));
  plot.addEventListener("pointermove", (e) => show(at(e), e.clientX, e.clientY));
  plot.addEventListener("pointerleave", () => show(null));
  plot.addEventListener("blur", () => show(null));
  plot.addEventListener("click", (e) => { if (o.onPick) o.onPick(at(e)); });
  plot.addEventListener("keydown", (e) => {
    const step = { ArrowLeft: -1, ArrowRight: 1 }[e.key];
    if (e.key === "Enter" && o.onPick && current != null) return o.onPick(current);
    if (!step) return;
    e.preventDefault();
    const i = Math.max(0, Math.min(n - 1, current == null ? n - 1 : current + step * Math.max(1, Math.round(n / 120))));
    const r = plot.getBoundingClientRect();
    show(i, r.left + x(i), r.top + 40);
  });
  new ResizeObserver(draw).observe(plot);
  draw();
}
/** Month starts for short ranges; every other or third month for long ones. */
function dayTicks(days) {
  if (days.length <= 62) return days.map((d, i) => [i, fmtShort(d)]).filter(([i]) => dow(days[i]) === 0);
  return days.map((d, i) => [i, d]).filter(([, d]) => parts(d).day === 1).map(([i, d]) => [i, `${MONTHS[parts(d).m].slice(0, 3)}${parts(d).m === 0 ? " " + parts(d).y : ""}`]);
}

// ---- Shared by several pages ---------------------------------------------
const PERIODS = [["42", "6 tygodni"], ["91", "3 miesiące"], ["182", "6 miesięcy"], ["364", "Rok"]];
const INTENSITY = [["#84b9f3", "spokojnie"], ["#2563eb", "umiarkowanie"], ["#1e3a5f", "mocno"]];
/** The methods side by side. `onPick` runs once the change is confirmed. */
function methodPicker(host, current, onPick) {
  host.innerHTML = `<div class="grid g3">${Object.entries(METHODS).map(([k, m]) => `<section class="tile method ${k === current ? "on" : ""}">
      <div class="row" style="justify-content:space-between"><h3 style="font-size:16px">${m.name}</h3>${k === current ? '<span class="chip both">✓ Wybrana</span>' : k === "pyramid" ? '<span class="chip">Domyślna</span>' : ""}</div>
      <p class="note">${m.when} · ${m.days}</p><p>${m.idea}</p>
      <div><div class="split" role="img" aria-label="${m.split.map((v, i) => `${INTENSITY[i][1]} ${v}%`).join(", ")}">${m.split.map((v, i) => (v ? `<i style="flex:${v};background:${INTENSITY[i][0]}${i ? "" : ";color:#0f172a"}" title="${INTENSITY[i][1]} ${v}%">${v >= 15 ? v + "%" : ""}</i>` : "")).join("")}</div>
      <p class="legend" style="margin:6px 0 0">${m.split.map((v, i) => (v ? `<span><i class="box" style="background:${INTENSITY[i][0]}"></i>${INTENSITY[i][1]}${v < 15 ? ` ${v}%` : ""}</span>` : "")).join("")}</p></div>
      <p><b>Za:</b> ${m.plus}</p><p><b>Przeciw:</b> ${m.minus}</p>${k === current ? "" : `<button type="button" class="btn" data-m="${k}">Wybierz</button>`}</section>`).join("")}</div>
    <p class="note" style="margin-top:8px">Podział na intensywności jest przybliżony: w 80/20 liczą się treningi, w pozostałych czas.</p>`;
  $$("[data-m]", host).forEach((b) => b.addEventListener("click", () => confirmDialog(`Zmienić metodę na: ${METHODS[b.dataset.m].name}?`,
    `Tydzień ${NOW} zostaje bez zmian. Od tygodnia ${NOW + 1} plan powstanie na nowo, a historia i kondycja się nie zmienią.`, "Zmień metodę", () => onPick(b.dataset.m))));
}
/** Whole weeks inside the period, the current one included. */
function weeksOf(days) {
  const weeks = [];
  for (let m = monday(days[0] + 6); m <= TODAY; m += 7) weeks.push(m);
  return { weeks, base: { n: weeks.length, xName: "Tydzień od", x: (i) => `${fmtDay(weeks[i])}${weeks[i] === monday(TODAY) ? " (trwa)" : ""}`,
    xTicks: weeks.map((m, i) => [i, fmtShort(m)]).filter(([i]) => i % Math.ceil(weeks.length / 7) === 0), height: 210 } };
}
