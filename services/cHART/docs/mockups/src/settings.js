const zones = { max: ATHLETE.max, rest: ATHLETE.rest, threshold: ATHLETE.threshold, source: "garmin" };
const kinds = (rows) => `<table><tbody>${rows.map(([a, b]) => `<tr><td>${a}</td><td class="num">${b}</td></tr>`).join("")}</tbody></table>`;
const count = (src) => thousands(ACTIVITIES.filter((a) => a.sources.includes(src)).length);
const dup = ACTIVITIES.find((a) => a.maybeDuplicate);

frame(`<div class="head"><h1>Ustawienia</h1><div class="row">${MOCK_CHIP}</div></div>
  <div class="grid g2">
    ${card("Garmin", `<div class="stack"><p>Główne źródło: aktywności, sen, kroki, tętno i HRV. Pobierane co godzinę.</p>
      <dl><dt>Ostatnia synchronizacja</dt><dd id="g-last">dziś, 7:42</dd><dt>Następna</dt><dd>dziś, 8:42</dd><dt>Klucz dostępu ważny do</dt><dd>2 stycznia 2028</dd></dl>
      ${kinds([["Aktywności", count("garmin")], ["Noce ze snem i HRV", thousands(HEALTH.filter((h) => h.sleep != null).length)], ["Dni z krokami", thousands(HEALTH.filter((h) => h.steps != null).length)]])}
      <div class="row"><button type="button" class="btn primary" id="sync">Synchronizuj teraz</button><button type="button" class="btn" id="broken">Pokaż stan awarii</button><button type="button" class="btn" data-wipe="Garmin">Usuń dane…</button></div></div>`, { actions: '<span id="g-state" class="chip ok">✓ Połączono</span>' })}
    <div id="strava"></div>
  </div>
  ${card("Ostatnie synchronizacje", `<div class="scroll"><table><thead><tr><th>Kiedy</th><th>Źródło</th><th>Wynik</th><th>Co przyszło</th></tr></thead><tbody id="log">
    <tr><td>dziś, 7:42</td><td>Garmin</td><td><span class="chip ok">✓ Udana</span></td><td>1 noc, kroki z wczoraj</td></tr>
    <tr><td>wczoraj, 7:41</td><td>Garmin</td><td><span class="chip ok">✓ Udana</span></td><td>1 aktywność, 1 noc</td></tr>
    <tr><td>wczoraj, 6:41</td><td>Garmin</td><td><span class="chip warn">! Ponowiono</span></td><td>Garmin nie odpowiedział; dane przyszły godzinę później</td></tr>
    <tr><td>${fmtDay(ARCHIVE_DAY)}, 20:15</td><td>Strava, archiwum</td><td><span class="chip ok">✓ Udana</span></td><td>${count("strava")} aktywności, z tego ${thousands(ACTIVITIES.filter((a) => a.sources.length > 1).length)} połączone z Garminem, 1 do sprawdzenia</td></tr></tbody></table></div>`)}
  ${card("Do sprawdzenia: możliwe duplikaty", `<div class="row" style="justify-content:space-between"><p>${fmtDay(dup.day)}: dwa zapisy roweru pokrywają się w czasie, ale mają różną długość. Do decyzji liczą się oba.</p><a class="btn" href="activity.html#${dup.id}">Porównaj</a></div>`, { actions: '<span class="chip warn">1</span>' })}
  ${card("Strefy i progi", `<div class="grid g2"><div class="stack">
      <div class="field"><span>Skąd</span><div>${segmented("zsrc", [["garmin", "Z Garmina"], ["own", "Własne"]], "garmin")}</div></div>
      <div class="row" style="gap:16px;align-items:flex-end">${[["max", "Tętno maksymalne"], ["threshold", "Tętno progowe"], ["rest", "Tętno spoczynkowe"]].map(([k, t]) => `<label class="field"><span>${t}</span><input type="number" data-z="${k}" value="${zones[k]}" min="30" max="230" disabled></label>`).join("")}</div>
      <label class="field"><span>Obowiązują od</span><input type="date" value="2027-01-04" style="width:160px"></label>
      <p class="note">Od tętna progowego zależy obciążenie każdej aktywności. Zmiana przelicza historię od podanej daty.</p>
      <p class="note" id="z-error" role="alert" style="color:var(--danger-600)"></p>
      <button type="button" class="btn primary" id="save" disabled>Zapisz i przelicz</button>
    </div><div><table><thead><tr><th>Strefa</th><th></th><th class="num">Tętno</th></tr></thead><tbody id="ztable"></tbody></table><p class="note" style="margin-top:8px">Strefy jako procent rezerwy tętna (50, 60, 70, 80, 90%). Tempo progowe: ${clock(ATHLETE.thresholdPace)} /km, z Garmina.</p></div></div>
    <p class="sub-title" style="margin-top:20px">Historia progów</p><div class="scroll"><table><thead><tr><th>Od</th><th class="num">Maks.</th><th class="num">Próg</th><th class="num">Spoczynkowe</th><th>Skąd</th></tr></thead><tbody><tr><td>4 stycznia 2027</td><td class="num">190</td><td class="num">170</td><td class="num">50</td><td>Garmin</td></tr><tr><td>1 czerwca 2026</td><td class="num">190</td><td class="num">167</td><td class="num">52</td><td>własne</td></tr></tbody></table></div>`, { id: "zones" })}`);

const variants = {
  archive: ['<span class="chip ok">✓ Archiwum wczytane</span>', `<p>Dodatek: tytuły, opisy i treningi, których nie ma w Garminie. Archiwum pobierasz ze Stravy i wczytujesz tutaj.</p>
    <dl><dt>Ostatnie archiwum</dt><dd>${fmtDate(ARCHIVE_DAY)}</dd><dt>Aktywności w archiwum</dt><dd>${count("strava")}</dd><dt>Tylko w Stravie</dt><dd>${ACTIVITIES.filter((a) => a.sources.join() === "strava").length}</dd></dl>
    <div class="row"><button type="button" class="btn primary" id="upload">Wczytaj archiwum…</button><button type="button" class="btn" data-wipe="Strava">Usuń dane…</button></div>`],
  api: ['<span class="chip ok">✓ Połączono</span>', `<p>Dodatek: tytuły, opisy i treningi, których nie ma w Garminie. Pobierane co pół godziny.</p>
    <dl><dt>Ostatnia synchronizacja</dt><dd>dziś, 7:30</dd><dt>Zakres zgody</dt><dd>odczyt wszystkich aktywności</dd><dt>Wykorzystany limit dnia</dt><dd>16 z 1000 zapytań</dd></dl>
    <p class="note">Wymaga płatnej subskrypcji, a regulamin zabrania trzymać dane dłużej niż 7 dni i łączyć je z innymi.</p>
    <div class="row"><button type="button" class="btn">Synchronizuj teraz</button><button type="button" class="btn" data-wipe="Strava">Odłącz i usuń dane…</button></div>`],
};
function strava(v) {
  const [state, body] = variants[v];
  $("#strava").innerHTML = card("Strava", `<div class="stack"><div class="row"><span class="chip mock">Wariant do wyboru</span>${segmented("strava", [["archive", "Archiwum"], ["api", "API"]], v)}</div>${body}</div>`, { actions: state });
  onSegment("strava", strava);
  const up = $("#upload");
  if (up) up.addEventListener("click", () => dialog({ title: "Wczytaj archiwum Stravy", body: '<ol class="steps"><li><span>1</span><span>W ustawieniach konta Strava zamów eksport danych.</span></li><li><span>2</span><span>Pobierz plik ZIP z wiadomości e-mail.</span></li><li><span>3</span><span>Wskaż go tutaj. Ponowne wczytanie niczego nie podwoi.</span></li></ol>', actions: [{ label: "Wybierz plik (makieta)", run: () => {} }] }));
  wipes($("#strava"));
}
function wipes(root) {
  $$("[data-wipe]", root).forEach((b) => b.addEventListener("click", () => confirmDialog(`Usunąć dane: ${b.dataset.wipe}?`, "Znikną wszystkie zapisy z tego źródła. Aktywności połączone zostaną, jeśli ma je drugie źródło. Kondycja przeliczy się od nowa.", "Usuń", () => { b.textContent = "Usunięto (makieta)"; b.disabled = true; }, true)));
}
wipes($("main"));
strava("archive");

$("#sync").addEventListener("click", () => {
  $("#g-last").textContent = "przed chwilą";
  $("#log").insertAdjacentHTML("afterbegin", '<tr><td>przed chwilą</td><td>Garmin</td><td><span class="chip ok">✓ Udana</span></td><td>nic nowego</td></tr>');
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
onSegment("zsrc", (v) => {
  const own = v === "own";
  if (!own) { Object.assign(zones, { max: ATHLETE.max, rest: ATHLETE.rest, threshold: ATHLETE.threshold }); zoneTable(); $("#z-error").textContent = ""; }
  $$("[data-z]").forEach((el) => { el.disabled = !own; el.value = zones[el.dataset.z]; });
  $("#save").disabled = true;
});
$("#save").addEventListener("click", () => confirmDialog("Przeliczyć historię?", `Obciążenie i kondycja od wybranej daty policzą się na nowo dla progu ${zones.threshold}. Same aktywności się nie zmienią.`, "Zapisz i przelicz", () => { $("#save").disabled = true; $("#save").textContent = "Zapisane (makieta)"; }));
zoneTable();
if (location.hash === "#zones") $("#zones").scrollIntoView();
