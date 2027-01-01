# cHART

The suite's fitness app (slot 2): activities, sleep, steps and heart rate in
one place, and help with planning training. One user, the owner. The interface
is in Polish; code and docs are in English.

So far it is a skeleton: the suite's layout with mostly empty pages, `/health`,
and `GET /api/status`, a placeholder that reads the one row of `app_state`. It
knows the weather: today's and tomorrow's from Open-Meteo (`GET /api/weather`),
on the dashboard, for the town chosen in Settings (`/api/settings/town`).

**Health data is private.** No real heart rates, sleep times, weights, routes
or places in commits, tests, issues, pull requests or screenshots; tests and
mockups use invented data. API secrets and tokens live in `infra/.env`.

Requirements, roadmap and decisions get files of their own here, as
docs/CONVENTIONS.md ("Docs") lays out. How to run it: the `run-app` skill.
