# 0007 — The assistant is rules behind an interface

**Status:** Proposed 2027-01-01. The direction was set by the owner the same
day (Q19 and issue #29): a form and rules first, behind an interface.

## Context

The owner wants to say what today allows and get the session that uses it best
(UC-26). A language model could take the sentence and answer directly. But its
advice could not be tested or explained rule by rule, and it would need the
plan, the load and the recovery data. That is health data, which goes to no
outside model (Q19), and Strava's policy forbids giving its data to any AI
application ([0006](0006-strava-by-api-archive-for-old-history.md)).

Understanding a sentence and choosing a training session are different problems.
Only the first needs a language model.

## Decision

**The assistant has two parts. An `Interpreter` turns what the owner says into
a fixed request; an `Advisor` turns the request and what cHART knows into a
proposal.**

- **The advisor is rules**, in a fixed order, as a pure function. It stays rules
  whatever the interpreter becomes.
- **The first interpreter is a form.**
- **Language models come later, only as interpreters, and stay local.** One
  fills in the form, which the owner confirms. It gets the owner's words and
  the allowed values, never activities, load, recovery or the plan.
- **Codex counts as an outside model**, because its input leaves the home lab.
  Using it needs a new answer to Q19 and an entry here.

The rules, the types and the examples are in [ASSISTANT.md](../ASSISTANT.md).

## Consequences

- It works without a model, a graphics card or a network; only the weather
  comes from outside, and it may be missing.
- Every proposal can be explained by the rules that fired, and every example is
  a test.
- It answers only what the rules foresee. "I have a race on Sunday and a stiff
  calf" needs a field in the form or a new rule.
- The rules hold many limits chosen by judgement, and need adjusting to the
  owner.

*Considered:* a model that proposes the session itself (no tests, no stable
reasons, needs health data); a score per candidate session (flexible, but
weights explain nothing); Garmin's daily suggestion (not in the official API,
and blind to the plan).

**To reverse:** write another `Advisor`. The request, the form and the page
stay.
