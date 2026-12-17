# 0007 — Remote workers pull seeds into the race

**Status:** Accepted (2026-12-17). Proposed 2026-12-14.
**Builds on** [0006](0006-spend-cores-on-seeds-not-on-one-search.md) and
[0004](0004-generate-with-fet-verify-with-our-own-rules.md).

## Context

belFER is moving to the home lab: VM 101 "platforma" on pve01, a mini PC with
four Intel N150 cores, of which three go to FET searches
(`infra/docker-compose.homelab.yml`). That is the machine the planner will use
from now on. The laptop it was developed on has eight fast cores and produced
R13's complete week in 220 seconds with four searches; the N150 is expected to
be noticeably slower, by an amount not yet measured.

The obvious idea is to let the laptop help when it is around: run FET there
too and have the server use it. Four facts shape how.

**The server cannot see the laptop.** The VM sits behind pve01's NAT on
10.10.10.0/24, with no route for discovery traffic from the home network into
it; pve01's avahi answers only on its Wi-Fi side. The laptop's address comes
from DHCP and changes. Anything that starts with "the server finds the worker"
needs discovery, a stable address, an open port on the laptop and a firewall
prompt, before it does any work.

**The laptop comes and goes.** It sleeps, sometimes mid-search — R13 lost
seventy minutes of wall clock to a laptop that went to sleep on battery. A
worker can disappear at any moment without saying so.

**Generation is already a race.** Since 0006 a run is several searches on
different seeds, and the first complete, sound week wins. A search on another
machine is just another entrant. Nothing has to choose *where* a run happens.

**Whatever comes back is checked anyway.** Since 0004 every week FET returns
is verified by `PlanCheck` against our own rules, whoever produced it. A
remote result needs no trust that a local one does not already lack.

## Decision

**Remote workers pull work; the server never calls them.** A worker is a small
program on any machine that can reach the server's API — the laptop today. It
asks the server whether a run is open, claims a seed, runs FET locally, reports
progress, and posts the result. Only outbound connections from the worker, so
no discovery, no listening port and no fixed address.

**Remote seeds join the run; they never replace local ones.** The server
starts its own searches exactly as now. A worker that claims work adds
searches on seeds the server hands out, so no two entrants roll the same dice.
The first complete, verified week from anywhere wins and every other search is
told to stop. If no worker is present, or one vanishes, the run is the run it
would have been without it.

**The server stays the only authority.** It owns the run, the seeds, the
verdict and the saved plan. A worker's result goes through `PlanCheck` like
any other and is rejected if it fails.

The protocol, sketched — to be settled when built:

| Call | Meaning |
|---|---|
| `GET /api/workers/work` | "Anything for me?" Returns the open run's `.fet` input, a seed and a claim id, or nothing. Long-polled, so an idle worker costs one request a minute or so. |
| `POST …/claims/{id}/progress` | The high-water mark from FET's `max_placed_activities.txt`, as 0006 reads it locally. Doubles as the heartbeat. |
| `POST …/claims/{id}/result` | FET's output directory, or its diagnosis if it stopped. |
| response to either | "stop" when the race is over; the worker then stops FET the way 0006 does (ask, SIGTERM, wait for it to write). |

## Consequences

**Engine version is part of the claim.** A worker states its FET version and
the server refuses a mismatch. Two engines in one race would make a result
irreproducible, and RUNLOG treats the engine as part of every result.

**A silent worker is a lost entrant, not a failed run.** No progress for a
couple of minutes and its claim is dropped. The local searches carry on.

**The laptop has to stay awake while it holds a claim** (`caffeinate -i` on
macOS for the duration), and the worker has to delete the `.fet` file and
FET's output when done — they carry staff names (REVIEW F10).

**The API gains its first caller that is not the browser.** belFER has no
login (REVIEW A13), so anyone on the home network could post a result. That
cannot plant a bad week — `PlanCheck` would reject it — but it could waste a
race, so workers carry a shared token from the start.

**A run's record must say who produced the winner.** RUNLOG compares runs, and
a week found on the laptop's cores says nothing about how fast the home lab
is.

**Measured, and needed.** On 2026-12-16 the home lab's three searches found
the week in about five minutes. The same evening ZRZU was marked optional,
putting four or five first-or-last lessons in each fourth-year class, and a
run had not finished after an hour.

## As built (2026-12-17)

What the sketch above left open, settled:

- **One claim, several seeds.** A worker says how many searches it will run
  (`searches`, 6 on the laptop) and the claim hands it that many fresh seeds
  at once, so the worker races them locally and reports for all of them in
  one heartbeat. Seeds are drawn at random for every claim; two entrants
  sharing dice is as likely as FET's own seeding colliding.
- **The calls.** All under `/api/workers`, all carrying
  `Authorization: Bearer <token>`:

  | Call | Answer |
  |---|---|
  | `GET /work?worker=&searches=&fet=` | 200 with `{claimId, activities, seeds, fet}` (the `.fet` file itself), or 204 after about 25 s with nothing open. 409 when the worker's FET version is not the server's. |
  | `POST /claims/{id}/progress` `{placed}` | `{stop}`. Every 5 s; a claim silent for 2 minutes is no longer shown. |
  | `POST /claims/{id}/result` `{seed, millis, timetable}` | `{accepted, stop}`. `timetable` is FET's `*_activities.xml`, read back and checked by `PlanCheck` exactly as a local search's is. A seed the claim was not given is refused. |

  A claim of a run that has ended is answered `stop` — which is also what
  an unknown claim gets, so a worker restarted mid-run simply stops.
- **The token** is `BELFER_WORKER_TOKEN` on the server, created at random
  on the home lab by the deploy like the Postgres password, and kept on the
  laptop in `~/.belfer/worker-token`. Without it set, the calls answer 404:
  helping is off.
- **The FET version** is what `fet-cl --version` says on each side.
- **Who found the week** is kept with the plan (`plan.made_on`: "serwer", or
  the worker's name), shown in the plan's history, and the generation screen
  lists who is searching while it runs.
- **Started by hand**, for now: `services/belFER/worker/run-worker.sh` starts
  colima if it is stopped and runs the worker in the terminal until Ctrl-C.
  It holds `caffeinate -i` only while it holds a claim.

## Alternatives considered

**Server pushes to a discovered worker.** The worker advertises itself over
mDNS and exposes a REST endpoint; the server calls it. Rejected for the reasons
in Context: discovery does not reach the VM's network, and the laptop's
address, sleep and firewall all become the server's problem.

**Either-or scheduling.** Send the whole run to the laptop when it is present,
run locally when not. Simpler to explain, but it throws away the home lab's
own searches whenever the laptop helps, needs a rule for "present", and has to
recover a run whose only worker fell asleep. Joining the race needs none of
that.
