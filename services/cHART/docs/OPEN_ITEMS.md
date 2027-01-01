# cHART — open items

**Everything still open, in one place.** Started 2026-12-31. When an item is
settled, strike it through with the date and the answer, and leave it for a
while before deleting it.

Requirements are in [REQUIREMENTS.md](REQUIREMENTS.md), phases in
[ROADMAP.md](ROADMAP.md).

---

## Where things stand

Nothing is built beyond the skeleton (issue #4). Until a question is
answered, work goes on with its **recommended** answer.

**To answer:** reply with numbers, for example "recommended, except 2C, 10B".
Q1–Q12 keep the numbers from issue #5's comment, so they are not in order
here. **Two recommendations differ from the defaults there, Q5 and Q6**,
because of what Garmin and Strava now offer and allow.

> **This repository is public.** Answer with the kind of thing ("a half
> marathon in spring"), not with health details, exact dates or places. Those
> are entered in the app.

---

## 1. Questions that block the next steps

**Q5. How do we get data from Garmin?** *(blocks phase 1)*
Garmin now has an official API for one's own data (REQUIREMENTS §5.1).
- **A. The official personal API**, with file import as a fallback. Meant for
  this use; read-only; a key to renew at least once a year.
- B. The unofficial API. It can also send workouts to the watch, but logs in
  with the owner's password, broke this year, and is a grey area.
- C. Files only. Depends on nobody, and is manual for ever.

**Recommended: A.** Changed from the default (the unofficial API), which
assumed that nothing official existed.

**Q6. What do we do with Strava?** *(blocks phase 4)*
Its API now needs a paid subscription, and its terms, as written, forbid
keeping data over seven days, analysing it and combining it with other data
(REQUIREMENTS §5.2).
- **A. No API. Import the account archive by hand**, once or now and then,
  for old workouts and titles that exist only on Strava. New activities come
  from Garmin.
- B. Use the API as first planned. New titles arrive by themselves; costs the
  subscription, and storing and merging would go against the terms as
  written. The owner's account carries that risk.
- C. Leave Strava out. Least work; anything only on Strava is missing.

**Recommended: A.** Changed from the default (create an API application).
*Is there anything on Strava that is not in Garmin?* If not, C is enough.

~~**Q1. Name and address?**~~ **Settled 2027-01-01 by the owner:** the app is
cHART (*chart*, a greyhound; HART, grit), at `trening.lab.piernik.dev`.

**Q10. Interface language?** *(blocks step 0.3)*
- **A. Polish**, like belFER.
- B. English, like delFIN.

**Recommended: A**, the default. The skeleton in PR #12 was built in English,
so A means a small change right after it; B means none.

**Q7. How much history?** *(blocks step 1.6)*
- **A. All activities; one year of daily health data.**
- B. Everything of both. Slower first import, longer trends.
- C. From a chosen date.

**Recommended: A.** More health data can be fetched later. How far back
Garmin's API reaches is not published; if it falls short, Garmin's account
export should fill the gap.

## 2. Questions about training

**Q2. Which sports count, and which is primary?**
- **A. Running primary, cycling second, others logged.** Plans are for
  running.
- B. Cycling primary. Better with a power meter; other planning methods.
- C. Several equal, as for triathlon. The plan model must balance sports from
  the start.

**Recommended: A.** Every sport with heart rate adds to load in any case.

**Q3. What is the goal?** *(blocks phase 5)*
- A. A race. Which distance, and roughly when?
- B. General fitness, no date.
- **C. Both:** a target race, and general fitness between races.

**Recommended: C.**

**Q4. Which devices?** *(blocks step 2.4)*
Which Garmin watch, is there a chest strap, a cycling power meter, a scale
that reports to Garmin?
- **A. A recent watch with HRV, wrist heart rate, no power meter.**
- B. The same with a chest strap: heart-rate load on intervals becomes more
  trustworthy.
- C. With a power meter: cycling load can use power.

**Recommended: assume A**, and correct it with the real list.

**Q8. Which source wins in a merged activity?**
- **A. Garmin for numbers; Strava for title and description** where it has
  its own.
- B. Garmin for everything.

**Recommended: A.** It matters only if Strava is imported (Q6).

**Q9. How are plans made?** *(blocks phase 5)*
- **A. Generated from a chosen method, adjustable by hand.**
- B. Templates filled in by hand.
- C. Only the next week suggested, from recent load.

**Recommended: A**, built so that planning by hand works first (step 5.2).
Sending workouts to the watch stays for later: the official API cannot.

**Q13. Which number first on the dashboard?** *(new)*
- **A. The fitness / fatigue / form chart.**
- B. Hours and distance per week. Simpler, and says nothing about tiredness.
- C. Today: the workout and whether you are rested.

**Recommended: A**, with C as a strip above it once there is a plan.

**Q14. How does the app know when you can train?** *(new, blocks step 5.1)*
- **A. Entered in the app:** days of the week and the longest session on
  each, changeable for a single week.
- B. Only a number of sessions a week; the app picks the days.

**Recommended: A.** No need to answer with the days here.

**Q15. Where do heart-rate zones come from?** *(new, blocks step 2.3)*
- **A. Garmin's zones, which can be overridden in Settings.**
- B. Always entered by hand, from a lab or field test.

**Recommended: A.** If you have had a test done, say so (not the values):
measured thresholds are better than the watch's.

**Q18. What happens when a workout is missed?** *(new)*
- **A. The app proposes a change and waits for a yes.**
- B. The plan adapts by itself.
- C. Nothing; adjust by hand.

**Recommended: A.**

## 3. Questions about scope and privacy

**Q11. Other data?**
- **A. Weight if Garmin has it; no nutrition.**
- B. Neither.
- C. Both. Garmin's API does offer food logs, if they are kept there.

**Recommended: A.**

**Q12. Where can it be reached?**
- **A. Home network only**, asking the sources for new data on a schedule.
- B. From the internet. Would need a login and exposing the home lab.

**Recommended: A.** Garmin's personal API can only be asked, so B would not
bring data sooner.

**Q16. Will you use it on a phone?** *(new)*
- **A. Desktop first; today and the calendar readable on a phone.**
- B. Desktop only, like belFER.
- C. Phone first. Changes the mockups (issue #8).

**Recommended: A.** With Q12 A it works on the phone only at home.

**Q17. Routes and maps?** *(new)*
- **A. Keep the original files, which contain the route; show no map.**
- B. Show maps from an outside tile server, which then learns the places.
- C. Remove positions on import. Most private; cannot be undone without
  importing again.

**Recommended: A.**

**Q19. May health data go to an outside AI model?** *(new)*
For example, to comment on a week or explain a plan.
- **A. No.** Plans and comments come from rules the app can explain.
- B. Yes, when asked, showing what would be sent. Never data from Strava's
  API, whose terms forbid it.

**Recommended: A.** B can be added later; data once sent cannot be taken
back.

---

## 4. For the owner to do

1. **Create the Garmin key**, once Q5 is answered A and step 1.1 is ready: in
   [Garmin Connect](https://connect.garmin.com/app/settings/personalApiToken),
   valid for a year. It is shown once; put it in `infra/.env`, not in an
   issue. Read the terms shown there first: they were not read for this
   document.
2. **Request the Strava archive**, if Q6 is answered A
   ([how](https://support.strava.com/en-us/articles/15401919-exporting-your-data-and-bulk-export)).
   Keep it out of the repository.

## 5. To check while building

1. How far back Garmin's personal API reaches, and its rate limits. Neither
   is published. Step 1.1.
2. Whether its activity files are complete.
   [One report](https://the5krunner.com/2026/10/22/garmin-personal-api/) says
   Garmin removes some undocumented fields from files delivered through its
   API; not confirmed for personal keys. Step 2.1.
3. What the Strava archive contains: original files, and titles in which
   form. Step 4.1.
