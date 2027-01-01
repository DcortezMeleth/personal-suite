// The address keeps the view: #month=2027-03 or #week=2027-03-08.
const MIN_DAY = dn("2025-12-01");
let view = "month", anchor = TODAY, chosen = TODAY;
function readHash() {
  const m = /^#(month|week)=(\d{4}-\d{2})(-\d{2})?$/.exec(location.hash);
  view = m ? m[1] : "month";
  const d = m ? dn(m[2] + (m[3] || "-01")) : TODAY;
  anchor = d >= MIN_DAY && d <= planEnd() ? d : TODAY;
}
frame(`<div class="head"><h1>Kalendarz</h1><div class="row">${segmented("view", [["month", "Miesiąc"], ["week", "Tydzień"]], "month")}</div></div>
  <section class="card"><header><div class="row"><button type="button" class="btn" id="prev" aria-label="Wcześniej">‹</button><button type="button" class="btn" id="now">Dziś</button><button type="button" class="btn" id="next" aria-label="Później">›</button>
    <b id="title" style="font-size:16px;margin-left:8px"></b></div><div class="row" id="sum"></div></header><div class="scroll" id="grid"></div></section>
  <div class="card"><div class="body row" style="gap:8px 20px;font-size:12px" id="key"></div></div>`);

const recoveryMarks = (d) => recovery(d).map((r) => `<span class="mark ${r.state}" title="${r.name}: ${RECOVERY_TEXT[r.state]}">${{ rhr: "T", sleep: "S" }[r.key]}</span>`).join("");
const doneItem = (a) => `<a class="item" style="--c:${SPORTS[a.sport].color}" href="activity.html#${a.id}" title="${a.title}: ${STATUS[a.status].name.toLowerCase()}"><b>${a.title}</b><small>${hmShort(a.sec / 60)}${a.maybeDuplicate ? ' <span title="Możliwy duplikat">⚠ duplikat?</span>' : ` <span>${STATUS[a.status].icon}</span>`}${sourceMark(a)}</small></a>`;
const planItem = (d) => { const w = plannedOn(d), st = statusOf(d); return `<button type="button" class="item plan ${st}" style="--c:${SPORTS[w.sport].color}" data-plan="${d}"><b>${w.title}</b><small>${hmShort(w.min)} <span>${STATUS[st].icon} ${st === "planned" ? "plan" : STATUS[st].name.toLowerCase()}</span></small></button>`; };
/** In the month one entry a day is enough: what was done, or what was meant to be. */
const monthItems = (d) => activitiesOn(d).map(doneItem).join("") + (["planned", "missed"].includes(statusOf(d)) ? planItem(d) : "");
function totals(from, to) {
  const days = range(from, to), acts = days.flatMap(activitiesOn);
  return { hours: acts.reduce((s, a) => s + a.sec / 60, 0), load: acts.reduce((s, a) => s + a.load, 0), plan: days.reduce((s, d) => s + (plannedOn(d)?.load || 0), 0) };
}
const meter = (t) => (t.plan ? `<div class="meter" style="margin:4px 0"><i style="width:${Math.min(100, (100 * t.load) / t.plan)}%"></i></div>` : "");

function month() {
  const p = parts(anchor), first = dn(`${p.y}-${String(p.m + 1).padStart(2, "0")}-01`);
  const last = dn(isoOf(first + 32).slice(0, 7) + "-01") - 1;
  $("#title").textContent = `${MONTHS[p.m]} ${p.y}`;
  let html = DAYS_SHORT.map((d) => `<div class="dow label">${d}</div>`).join("") + '<div class="dow label">Tydzień</div>';
  for (let m = monday(first); m <= last; m += 7) {
    for (const d of range(m, m + 6)) {
      const h = d <= TODAY ? healthOn(d) : null;
      html += `<div class="day${d < first || d > last ? " other" : ""}${d === TODAY ? " today" : ""}"><div class="strip"><span class="nr">${parts(d).day}</span>${h ? `<span title="Sen">${h.sleep == null ? "–" : hmShort(h.sleep)}</span>${recoveryMarks(d)}` : ""}</div>${monthItems(d)}</div>`;
    }
    const t = totals(m, m + 6), w = weekOf(m);
    html += `<div class="note">${inPlan(w) ? `<b>${phaseText(w)}</b><br>` : ""}${m <= TODAY ? `${hmShort(t.hours)} h<br>` : ""}${m <= TODAY ? num(t.load) : "–"}${t.plan ? ` z ${num(t.plan)}` : ""} obc.${meter(t)}<a href="#week=${isoOf(m)}">Pokaż tydzień</a></div>`;
  }
  if (chosen < first || chosen > last) chosen = TODAY >= first && TODAY <= last ? TODAY : first;
  $("#grid").innerHTML = `<div class="wide-only"><div class="month">${html}</div></div><div class="phone-only" id="mini"></div>`;
  mini(first, last);
  const t = totals(first, Math.min(last, TODAY));
  $("#sum").innerHTML = first <= TODAY ? `<span class="note">Wykonano: ${hm(t.hours)}, obciążenie ${num(t.load)}</span>` : "";
}
/** A month that fits a phone: one mark per workout, and the chosen day below. */
function mini(first, last) {
  const pip = (sport, st) => `<span class="pip${["planned", "missed"].includes(st) ? " open" : ""}" style="--c:${SPORTS[sport].color}">${STATUS[st].icon}</span>`;
  const cell = (d) => {
    const st = statusOf(d), acts = activitiesOn(d), name = [...acts.map((a) => a.title), ...(["planned", "missed"].includes(st) ? [`${plannedOn(d).title}: ${STATUS[st].name.toLowerCase()}`] : [])].join(", ");
    return `<button type="button" data-day="${d}" class="${d < first || d > last ? "other" : ""}${d === TODAY ? " today" : ""}" aria-pressed="${d === chosen}" aria-label="${fmtDay(d)}: ${name || "nic"}"><span class="nr">${parts(d).day}</span><span class="pips">${acts.map((a) => pip(a.sport, a.status)).join("")}${["planned", "missed"].includes(st) ? pip(plannedOn(d).sport, st) : ""}</span></button>`;
  };
  const h = chosen <= TODAY ? healthOn(chosen) : null, m = monday(chosen), t = totals(m, m + 6);
  $("#mini").innerHTML = `<div class="mini">${["pn", "wt", "śr", "cz", "pt", "sb", "nd"].map((d) => `<div class="dow label">${d}</div>`).join("")}${range(monday(first), monday(last) + 6).map(cell).join("")}</div>
    <div class="body stack" style="padding:12px;border-top:1px solid var(--n-200)"><p><b>${DAYS[dow(chosen)]}, ${fmtDay(chosen)}</b>${chosen === TODAY ? " · dziś" : ""}</p>
      ${h ? `<div class="row"><span>Sen ${h.sleep == null ? "–" : `${hmShort(h.sleep)} h`}</span><span>Tętno sp. ${h.rhr ?? "–"}</span>${recoveryMarks(chosen)}</div>` : ""}
      ${monthItems(chosen) || `<p class="note">${inPlan(weekOf(chosen)) ? "Odpoczynek." : "Nic."}</p>`}
      <p class="note">${inPlan(weekOf(chosen)) ? `${phaseText(weekOf(chosen))} · ` : ""}obciążenie tygodnia ${m <= TODAY ? num(t.load) : "–"}${t.plan ? ` z ${num(t.plan)}` : ""} · <a href="#week=${isoOf(m)}">Pokaż tydzień</a></p></div>`;
  $$("[data-day]", $("#mini")).forEach((b) => b.addEventListener("click", () => { chosen = +b.dataset.day; mini(first, last); $(`#mini [data-day="${chosen}"]`).focus(); }));
  planButtons($("#mini"));
}
const planButtons = (root) => $$("[data-plan]", root).forEach((b) => b.addEventListener("click", () => workoutDialog(+b.dataset.plan)));
function week() {
  const m = monday(anchor), w = weekOf(m), t = totals(m, m + 6);
  $("#title").textContent = `${fmtDay(m)} – ${fmtDate(m + 6)}`;
  $("#grid").innerHTML = `<div class="week">${range(m, m + 6).map((d) => {
    const h = d <= TODAY ? healthOn(d) : null, p = plannedOn(d), acts = activitiesOn(d), a = acts.find((x) => x.plan);
    const fact = (k, v) => `<p class="facts">${k}<b>${v ?? "–"}</b></p>`;
    return `<div class="${d === TODAY ? "today" : ""}"><p><b>${DAYS[dow(d)]}</b> <span class="note">${fmtShort(d)}</span></p>
      <p class="label">Noc i dzień</p>${h ? `${fact("Sen", h.sleep && hmShort(h.sleep) + " h")}${fact("Tętno sp.", h.rhr)}${fact("Kroki", h.steps && thousands(h.steps))}<div class="row" style="gap:4px;margin-top:4px">${recoveryMarks(d)}</div>` : '<p class="note">–</p>'}
      <p class="label">Plan</p>${p ? planItem(d) : `<p class="note">${inPlan(w) ? "odpoczynek" : "bez planu"}</p>`}
      <p class="label">Wykonanie</p>${acts.map(doneItem).join("") || `<p class="note">${d < TODAY ? "nic" : "–"}</p>`}
      ${a ? `<p class="note" style="margin-top:6px">Czas ${signed(a.sec / 60 - p.min)} min, obciążenie ${signed(a.load - p.load)} wobec planu</p>` : ""}</div>`;
  }).join("")}</div>`;
  $("#sum").innerHTML = `${inPlan(w) ? `<span class="chip both">${phaseText(w)}</span>` : ""}<span class="note">${m <= TODAY ? `Wykonano ${hm(t.hours)}, obciążenie ${num(t.load)}` : "Obciążenie"}${t.plan ? `${m <= TODAY ? " z" : ":"} ${num(t.plan)} planowanego` : ""}</span>`;
}
function render() {
  readHash();
  $$('[data-seg="view"] button').forEach((b) => b.setAttribute("aria-pressed", b.dataset.v === view));
  (view === "month" ? month : week)();
  const to = (step) => (view === "week" ? monday(anchor) + 7 * step : dn(isoOf(dn(isoOf(anchor).slice(0, 7) + "-01") + (step > 0 ? 32 : -1)).slice(0, 7) + "-01"));
  const inside = (d) => d + 31 > MIN_DAY && d >= MIN_DAY - 6 && d <= planEnd();
  $("#prev").disabled = !inside(to(-1)) || to(-1) < MIN_DAY;
  $("#next").disabled = !inside(to(1));
  $("#prev").onclick = () => go(view, to(-1));
  $("#next").onclick = () => go(view, to(1));
  planButtons($(view === "week" ? "#grid" : "#grid .wide-only"));
}
function go(v, d) { location.hash = v === "week" ? `week=${isoOf(monday(d))}` : `month=${isoOf(d).slice(0, 7)}`; }
$("#now").addEventListener("click", () => go(view, TODAY));
// From this month to its current week, not to its first.
onSegment("view", (v) => go(v, v === "week" && getComputedStyle($("#mini")).display !== "none" ? chosen : isoOf(anchor).slice(0, 7) === isoOf(TODAY).slice(0, 7) ? TODAY : anchor));
$("#key").innerHTML = `${Object.keys(SPORTS).map(sportTag).join("")}
  <span><span class="src">G</span> Garmin</span><span><span class="src">S</span> Strava</span><span><span class="src both">G+S</span> połączone z obu</span>
  ${["done", "partial", "replaced", "missed", "extra", "planned"].map((s) => `<span>${STATUS[s].icon} ${STATUS[s].name.toLowerCase()}</span>`).join("")}
  <span class="row" style="gap:4px"><span class="mark">T</span>tętno spoczynkowe <span class="mark">S</span>sen: w normie</span>
  <span class="row" style="gap:4px"><span class="mark out">S</span>poza normą</span><span class="row" style="gap:4px"><span class="mark none">S</span>brak danych</span><span>7:12 przy dacie: długość snu</span>`;
addEventListener("hashchange", render);
render();
