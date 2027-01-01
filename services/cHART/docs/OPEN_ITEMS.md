# cHART — open items

**Everything still open, in one place.** Started 2026-12-31. When an item is
settled, strike it through with the date and the answer, and leave it for a
while before deleting it.

Requirements are in [REQUIREMENTS.md](REQUIREMENTS.md), phases in
[ROADMAP.md](ROADMAP.md).

---

## Where things stand

Nothing is built beyond the skeleton (issue #4). The owner answered Q1–Q19 on
2027-01-01 (issue #14). Q20–Q24 are open. Until a question is answered, work
goes on with its **recommended** answer; only Q22 has none and waits for the
owner.

**To answer:** reply with numbers, for example "recommended, 21B, 22A".

> **This repository is public.** Answer with the kind of thing ("a half
> marathon in spring"), not with health details, exact dates or places. Those
> are entered in the app.

---

## 1. Open questions

**Q20. Merge duplicates automatically, or always ask?** *(blocks step 4.2)*
- **A. Merge when the match is certain, suggest otherwise**
  ([ARCHITECTURE §4.2](ARCHITECTURE.md#42-matching), rules 3 and 4).
- B. Always ask. Safe, and tedious for a first import of hundreds.

**Recommended: A.** Every merge can be undone.

**Q21. Original files in the database or in a folder?** *(blocks step 2.1)*
- **A. Database.** Backed up already; the dump grows by about 100 MB a year.
- B. A folder on the home lab. Smaller dumps; needs a volume and its own
  backup.

**Recommended: A.** Moving out later is one script.

**Q22. Strava's terms: use the API knowing what they say?** *(blocks step
4.4)*
The answer to Q6 is the API. Its terms, as written, forbid keeping data for
more than seven days and combining it with other data, and cHART would do both
([decisions/0006](decisions/0006-strava-by-api-archive-for-old-history.md)).
- A. Yes. Strava may end the access; Garmin and the archive remain.
- B. No. Strava comes from the archive alone, and new titles arrive only with
  the next one.

**No recommendation: the risk is the owner's.** Without an answer, 4.4 is not
built. Steps 4.1–4.3 are the same either way.

**Q23. What does Pyramid do when there is no event?** *(blocks step 5.4)*
It is the default method (Q9) and general fitness is the usual goal (Q3), but
its phases are counted back from a race.
- **A. Four-week cycles without an end**, three building and one lighter, up to
  a ceiling and then holding. Signing up for an event rebuilds the weeks ahead
  into phases ([PLANNING §5.2](research/PLANNING.md#52-the-rules-of-pyramid)).
- B. Without an event the app suggests Steady threshold, which was made for
  that.

**Recommended: A.** The default then works for the usual goal.

**Q24. One plan for running and cycling, or one for each?** *(blocks step
5.2)*
- **A. One plan.** Each workout has its sport, each week a target per sport,
  and hard days of both are spaced together.
- B. Two plans side by side. Simpler to generate; nothing stops a hard ride
  the day before a hard run.

**Recommended: A.**

Smaller questions, each with a default that work follows, are in
[PLANNING §7](research/PLANNING.md#7-for-the-owner) (P3, P4) and
[METRICS §10](research/METRICS.md#10-for-the-owner) (M1–M3).

---

## 2. Settled by the owner on 2027-01-01

~~**Q1. Name and address?**~~ **Settled 2027-01-01:** the app is cHART
(*chart*, a greyhound; HART, grit), at `chart.lab.piernik.dev`.

~~**Q2. Which sports count, and which is primary?**~~ **Settled 2027-01-01:**
every activity is recorded and counts towards overall fitness. **Plans for
running and cycling**, both from the start. Other sports are only recorded and
counted.

~~**Q3. What is the goal?**~~ **Settled 2027-01-01:** mainly general fitness,
and training towards an event when the owner signs up for one.

~~**Q4. Which devices?**~~ **Settled 2027-01-01:** a Garmin **fenix 6** (wrist
heart rate, sleep stages, stress, Body Battery, pulse oximeter; no HRV status)
and an **HRM-Pro** chest strap. No power meter. Weight is typed into the app,
plus Garmin's value where there is one.

~~**Q5. How do we get data from Garmin?**~~ **Settled 2027-01-01:** A, the
official Personal API.

~~**Q6. What do we do with Strava?**~~ **Settled 2027-01-01:** B, its **API**;
the owner already pays for Strava. The terms remain a risk to confirm (Q22).
The archive fills the old history.

~~**Q7. How much history?**~~ **Settled 2027-01-01:** B, everything, activities
and daily health data.

~~**Q8. Which source wins in a merged activity?**~~ **Settled 2027-01-01:** A,
Garmin for numbers, Strava for title and description.

~~**Q9. How are plans made?**~~ **Settled 2027-01-01:** generated
automatically, adjustable by hand, **from a popular method the owner picks in
Settings**: at least 80/20 (polarized), a threshold-heavy method, and Pyramid
as the default.

~~**Q10. Interface language?**~~ **Settled 2027-01-01:** A, Polish.

~~**Q11. Other data?**~~ **Settled 2027-01-01:** weight now; no nutrition.

~~**Q12. Where can it be reached?**~~ **Settled 2027-01-01:** A, home network
only.

~~**Q13. Which number first on the dashboard?**~~ **Settled 2027-01-01:** A,
the fitness / fatigue / form chart, with today as a strip above it once there
is a plan.

~~**Q14. How does the app know when you can train?**~~ **Settled 2027-01-01:**
A, days and the longest session on each, entered in the app and changeable for
a single week.

~~**Q15. Where do heart-rate zones come from?**~~ **Settled 2027-01-01:** A,
Garmin's, which can be overridden in Settings.

~~**Q16. Will you use it on a phone?**~~ **Settled 2027-01-01:** desktop first.
**Today, the assistant and the calendar work well on a phone.** With Q12, only
at home.

~~**Q17. Routes and maps?**~~ **Settled 2027-01-01:** A, keep the original
files, which contain the route; show no map.

~~**Q18. What happens when a workout is missed?**~~ **Settled 2027-01-01:** A,
the app proposes a change and waits for a yes.

~~**Q19. May health data go to an outside AI model?**~~ **Settled 2027-01-01:**
no outside model for now. The "what now?" assistant sits behind an interface,
so a local small language model or Codex can be added later.

**Added by the owner on 2027-01-01: the "what now?" assistant** (UC-26). The
owner says what today allows and gets the session that uses it best. It starts
as a form and rules, with the weather from Open-Meteo. The design, with what to
react to, is in [ASSISTANT.md](ASSISTANT.md#7-how-sure-this-is).

---

## 3. For the owner to do

1. **Create the Garmin key**, once step 1.1 is ready: in
   [Garmin Connect](https://connect.garmin.com/app/settings/personalApiToken),
   valid for a year. It is shown once; put it in `infra/.env`, not in an
   issue. Read the terms shown there first: they were not read for this
   document.
2. **Request Garmin's account export** early. It
   [can take up to 30 days](https://takeoutday.org/guides/how-to-export-garmin-connect-data)
   and fills in old years if the API stops at about one (step 1.6).
3. **Request the Strava archive** before step 4.1
   ([how](https://support.strava.com/en-us/articles/15401919-exporting-your-data-and-bulk-export)).
4. **Answer Q22** before step 4.4. Only after a yes, create a Strava API
   application.

Keep both exports out of the repository.

## 4. To check while building

Listed once, with the step each belongs to, in
[ARCHITECTURE §10](ARCHITECTURE.md#10-to-check-with-real-data).
