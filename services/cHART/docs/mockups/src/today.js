// Issue #29 replaces this placeholder.
frame(`<div class="head"><div><h1>Dziś</h1><p class="sub">${DAYS[dow(TODAY)]}, ${fmtDate(TODAY)}</p></div></div>
  ${card("Jeszcze nienarysowane", `<div class="stack"><p>Tu będzie dzisiejszy trening, pogoda i pytanie „co teraz?”: podajesz czas, teren i samopoczucie, a aplikacja proponuje trening.</p>
    <p class="note">Tę stronę rysuje osobne zadanie (#29). Na razie dzisiejszy dzień jest na pulpicie.</p>
    <a class="btn primary" href="dashboard.html">Pulpit</a></div>`)}`);
