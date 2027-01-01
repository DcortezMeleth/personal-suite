const zoneSets = { run: { ...ATHLETE }, bike: { ...ON_BIKE } };
let zoneSport = "run", zones = zoneSets.run;
const kinds = (rows) => `<table><tbody>${rows.map(([a, b]) => `<tr><td>${a}</td><td class="num">${b}</td></tr>`).join("")}</tbody></table>`;
const count = (src) => thousands(ACTIVITIES.filter((a) => a.sources.includes(src)).length);
const fromArchive = ACTIVITIES.filter((a) => a.sources.includes("strava") && a.day <= ARCHIVE_DAY);
const dup = ACTIVITIES.find((a) => a.maybeDuplicate);

frame(`<div class="head"><h1>Ustawienia</h1></div>
  <div><h2 class="sub-title" style="font-size:16px;margin:0 0 12px">Metoda planowania</h2><div id="methods"></div><p id="method-note" role="status"></p></div>
  <div class="grid g2">
    ${card("Garmin", `<div class="stack"><p>Główne źródło: aktywności, sen, kroki, tętno, stres, Body Battery i VO₂max. Pobierane co godzinę.</p>
      <dl><dt>Ostatnia synchronizacja</dt><dd id="g-last">dziś, 7:42</dd><dt>Następna</dt><dd>dziś, 8:42</dd><dt>Klucz dostępu ważny do</dt><dd>2 stycznia 2028</dd></dl>
      ${kinds([["Aktywności", count("garmin")], ["Noce ze snem", thousands(HEALTH.filter((h) => h.sleep != null).length)], ["Dni z krokami", thousands(HEALTH.filter((h) => h.steps != null).length)]])}
      <div class="row"><button type="button" class="btn primary" id="sync">Synchronizuj teraz</button><button type="button" class="btn" id="broken">Pokaż stan awarii</button><button type="button" class="btn" data-wipe="Garmin">Usuń dane…</button></div></div>`, { actions: '<span id="g-state" class="chip ok">✓ Połączono</span>' })}
    ${card("Strava", `<div class="stack"><div class="banner" style="display:block"><p><b>Czeka na odpowiedź właściciela (Q22).</b> Regulamin API zabrania trzymać dane dłużej niż 7 dni i łączyć je z innymi, a aplikacja robi jedno i drugie. Poniżej stan po odpowiedzi „tak”; przy „nie” zostaje samo archiwum.</p></div>
      <p>Dodatek: tytuły, opisy i treningi, których nie ma w Garminie.</p>
      <p class="sub-title">Nowe aktywności: API <span class="chip mock">po zgodzie</span></p>
      <dl><dt>Ostatnia synchronizacja</dt><dd>dziś, 7:30</dd><dt>Następna</dt><dd>dziś, 8:30</dd><dt>Zakres zgody</dt><dd>odczyt aktywności</dd></dl>
      <p class="sub-title">Stara historia: archiwum</p>
      <dl><dt>Wczytane</dt><dd>${fmtDate(ARCHIVE_DAY)}</dd><dt>Aktywności w archiwum</dt><dd>${thousands(fromArchive.length)}</dd></dl>
      <div class="row"><button type="button" class="btn primary" id="strava-sync">Synchronizuj teraz</button><button type="button" class="btn" id="upload">Wczytaj archiwum…</button><button type="button" class="btn" data-wipe="Strava">Odłącz i usuń dane…</button></div></div>`, { actions: '<span class="chip warn">czeka na Q22</span>' })}
  </div>
  ${card("Ostatnie synchronizacje", `<div class="rows"><table><thead><tr><th>Kiedy</th><th>Źródło</th><th>Wynik</th><th>Co przyszło</th></tr></thead><tbody id="log">
    <tr><td>dziś, 7:42</td><td>Garmin</td><td><span class="chip ok">✓ Udana</span></td><td>1 noc, kroki z wczoraj</td></tr>
    <tr><td>wczoraj, 8:30</td><td>Strava, API</td><td><span class="chip ok">✓ Udana</span></td><td>tytuł 1 aktywności, połączonej z Garminem</td></tr>
    <tr><td>wczoraj, 7:41</td><td>Garmin</td><td><span class="chip ok">✓ Udana</span></td><td>1 aktywność, 1 noc</td></tr>
    <tr><td>wczoraj, 6:41</td><td>Garmin</td><td><span class="chip warn">! Ponowiono</span></td><td>Garmin nie odpowiedział; dane przyszły godzinę później</td></tr>
    <tr><td>${fmtDay(ARCHIVE_DAY)}, 20:15</td><td>Strava, archiwum</td><td><span class="chip ok">✓ Udana</span></td><td>${thousands(fromArchive.length)} aktywności, z tego ${thousands(fromArchive.filter((a) => a.sources.length > 1).length)} połączone z Garminem</td></tr></tbody></table></div>`)}
  ${card("Do sprawdzenia: możliwe duplikaty", `<div class="row" style="justify-content:space-between"><p>${fmtDay(dup.day)}: dwa zapisy roweru pokrywają się w czasie, ale mają różną długość. Do decyzji liczą się oba.</p><a class="btn" href="activity.html#${dup.id}">Porównaj</a></div>`, { actions: '<span class="chip warn">1</span>' })}
  ${card("Strefy i progi", `<div class="grid g2"><div class="stack">
      <div class="field"><span>Sport</span><div>${segmented("zsport", [["run", "Bieg"], ["bike", "Rower"]], "run")}</div></div>
      <div class="field"><span>Skąd</span><div>${segmented("zsrc", [["garmin", "Z Garmina"], ["own", "Własne"]], "garmin")}</div></div>
      <div class="row" style="gap:16px;align-items:flex-end">${[["max", "Tętno maksymalne"], ["threshold", "Tętno progowe"], ["rest", "Tętno spoczynkowe"]].map(([k, t]) => `<label class="field"><span>${t}</span><input type="number" data-z="${k}" value="${zones[k]}" min="30" max="230" disabled></label>`).join("")}</div>
      <label class="field"><span>Obowiązują od</span><input type="date" value="2027-01-04" style="width:160px"></label>
      <p class="note">Od tętna progowego zależy obciążenie każdej aktywności. Na rowerze bywa niższe niż w biegu, więc każdy sport ma własne. Pozostałe sporty liczą się jak bieg. Zmiana przelicza historię od podanej daty.</p>
      <p class="note" id="z-error" role="alert" style="color:var(--danger-600)"></p>
      <button type="button" class="btn primary" id="save" disabled>Zapisz i przelicz</button>
    </div><div><table><thead><tr><th>Strefa</th><th></th><th class="num">Tętno</th></tr></thead><tbody id="ztable"></tbody></table><p class="note" style="margin-top:8px">Strefy jako procent rezerwy tętna (50, 60, 70, 80, 90%). Tempo progowe w biegu: ${clock(ATHLETE.thresholdPace)} /km, z Garmina. Na rowerze nie ma miernika mocy, więc są tylko cele z tętna.</p></div></div>
    <p class="sub-title" style="margin-top:20px">Historia progów</p><div class="scroll"><table><thead><tr><th>Od</th><th>Sport</th><th class="num">Maks.</th><th class="num">Próg</th><th class="num">Spoczynkowe</th><th>Skąd</th></tr></thead><tbody><tr><td>4 stycznia 2027</td><td>Bieg</td><td class="num">190</td><td class="num">170</td><td class="num">50</td><td>Garmin</td></tr><tr><td>4 stycznia 2027</td><td>Rower</td><td class="num">184</td><td class="num">162</td><td class="num">50</td><td>Garmin</td></tr><tr><td>1 czerwca 2026</td><td>Bieg</td><td class="num">190</td><td class="num">167</td><td class="num">52</td><td>własne</td></tr></tbody></table></div>`, { id: "zones" })}`);

$("#upload").addEventListener("click", () => dialog({ title: "Wczytaj archiwum Stravy", body: '<ol class="steps"><li><span>1</span><span>W ustawieniach konta Strava zamów eksport danych.</span></li><li><span>2</span><span>Pobierz plik ZIP z wiadomości e-mail.</span></li><li><span>3</span><span>Wskaż go tutaj. Ponowne wczytanie niczego nie podwoi.</span></li></ol>', actions: [{ label: "Wybierz plik (makieta)", run: () => {} }] }));
const synced = (source) => $("#log").insertAdjacentHTML("afterbegin", `<tr><td>przed chwilą</td><td>${source}</td><td><span class="chip ok">✓ Udana</span></td><td>nic nowego</td></tr>`);
$("#strava-sync").addEventListener("click", () => synced("Strava, API"));
function methods(current) {
  methodPicker($("#methods"), current, (k) => {
    methods(k);
    $("#method-note").innerHTML = k === DEFAULT_PLAN.method ? "" : `Wybrana: ${METHODS[k].name}. <a href="plan.html#metoda=${k}">Zobacz plan tą metodą</a> (makieta nie zapamiętuje wyboru).`;
  });
}
methods(DEFAULT_PLAN.method);
function wipes(root) {
  $$("[data-wipe]", root).forEach((b) => b.addEventListener("click", () => confirmDialog(`Usunąć dane: ${b.dataset.wipe}?`, "Znikną wszystkie zapisy z tego źródła. Aktywności połączone zostaną, jeśli ma je drugie źródło. Kondycja przeliczy się od nowa.", "Usuń", () => { b.textContent = "Usunięto (makieta)"; b.disabled = true; }, true)));
}
wipes($("main"));

$("#sync").addEventListener("click", () => {
  $("#g-last").textContent = "przed chwilą";
  synced("Garmin");
});
let failed = false;
$("#broken").addEventListener("click", (e) => {
  failed = !failed;
  e.target.textContent = failed ? "Pokaż stan zwykły" : "Pokaż stan awarii";
  $("#g-state").className = `chip ${failed ? "bad" : "ok"}`;
  $("#g-state").textContent = failed ? "✕ Klucz wygasł" : "✓ Połączono";
  $("#g-last").textContent = failed ? "wczoraj, 7:41" : "dziś, 7:42";
  $("#fail")?.remove();
  if (failed) $("main .head").insertAdjacentHTML("afterend", '<div class="banner" id="fail"><p><b>Garmin nie przyjmuje klucza od dziś, 7:42.</b> Utwórz nowy w Garmin Connect i wpisz go w konfiguracji serwera. Dotychczasowe dane zostają, a brakujące dni pobiorą się po naprawie.</p></div>');
});

function zoneTable() {
  const f = zoneFloors(zones);
  $("#ztable").innerHTML = f.map((v, i) => `<tr><td><b>${i + 1}</b> ${ZONE_NAMES[i]}</td><td>${zones.threshold >= v && (i === 4 || zones.threshold < f[i + 1]) ? `<span class="chip">próg: ${zones.threshold}</span>` : ""}</td><td class="num">${v}–${i < 4 ? f[i + 1] - 1 : zones.max}</td></tr>`).reverse().join("");
}
$$("[data-z]").forEach((el) => el.addEventListener("input", () => {
  const next = { ...zones, [el.dataset.z]: +el.value }, ok = next.rest >= 30 && next.rest < next.threshold && next.threshold < next.max && next.max <= 230;
  // Kept even when wrong, so that fixing one field sees the others.
  zones[el.dataset.z] = +el.value;
  $("#z-error").textContent = ok ? "" : "Kolejność musi być: spoczynkowe < progowe < maksymalne (30–230).";
  $("#save").disabled = !ok;
  if (ok) zoneTable();
}));
let zoneSource = "garmin";
function zoneForm() {
  zones = zoneSets[zoneSport];
  if (zoneSource === "garmin") Object.assign(zones, athlete(zoneSport));
  $$("[data-z]").forEach((el) => { el.disabled = zoneSource === "garmin"; el.value = zones[el.dataset.z]; });
  $("#z-error").textContent = "";
  $("#save").disabled = true;
  $("#save").textContent = "Zapisz i przelicz";
  zoneTable();
}
onSegment("zsrc", (v) => { zoneSource = v; zoneForm(); });
onSegment("zsport", (v) => { zoneSport = v; zoneForm(); });
$("#save").addEventListener("click", () => confirmDialog("Przeliczyć historię?", `Obciążenie i kondycja od wybranej daty policzą się na nowo dla progu ${zones.threshold} (${SPORTS[zoneSport].name.toLowerCase()}). Same aktywności się nie zmienią.`, "Zapisz i przelicz", () => { $("#save").disabled = true; $("#save").textContent = "Zapisane (makieta)"; }));
zoneTable();
if (location.hash === "#zones") $("#zones").scrollIntoView();
