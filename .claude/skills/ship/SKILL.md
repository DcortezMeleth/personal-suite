---
name: ship
description: Push main and deploy the suite to the home lab in one step, then check every app answers — the owner's "push and deploy". Use when the owner says "/ship", "ship it", "push and deploy", "deploy to homelab". Invoking it is the owner's go-ahead to push main. Optional argument: "push" (push only) or "deploy" (deploy only).
---

# Ship: push, deploy, check

Run from the owner's checkout (`/Users/bsadel/delFIN`), on `main`. The
owner asking for `/ship` is the "ask before every push" for this push; it
says nothing about the next one.

## 1. Before pushing

```bash
git status --porcelain
git rev-parse --abbrev-ref HEAD          # must be main
git fetch -q origin
git log --oneline main..origin/main      # merged PRs not yet here
git log --oneline origin/main..main      # what this push will send
```

- **Uncommitted changes:** stop and say which files. Do not commit them as
  part of shipping.
- **Not on main:** stop.
- **origin/main has commits main lacks** (merged PRs):
  `git pull --rebase origin main`. Never a merge commit, never a force. A
  conflict: stop and show it.
- Tell the owner, in one line each, the commits about to go out.

## 2. Push

```bash
git push origin main
```

Skip this step for `/ship deploy`.

## 3. Deploy

Skip for `/ship push`. Otherwise run the deploy **in the background, in one
go**, and wait for it to finish. Do not follow it step by step with a
Monitor: each event is a message, and the owner does not want a dozen of
them per deploy.

```bash
infra/deploy-homelab.sh > /tmp/ship-deploy.log 2>&1; echo "exit $?"
```

It builds the images, copies what changed to the VM, restarts, and waits
for every app's `/health` itself; a few minutes when warm. When it ends,
read only the tail of the log (`tail -25`).

If it failed, show the failing step's lines and stop. Do not retry blindly.
The usual causes:

- **pve01's Wi-Fi dropped** during the copy (`unexpected end of file`,
  `Connection closed`): one retry with `--no-build` is fine, since the
  images are already built.
- **A build error**: that is a bug to fix, not a deploy problem.

## 4. Check from the laptop

```bash
curl -s -m 10 https://finanse.lab.piernik.dev/health
curl -s -m 10 https://plan.lab.piernik.dev/health
curl -s -m 10 https://trening.lab.piernik.dev/health
```

Add a line for each new app (its hostname is in docs/CONVENTIONS.md).

## 5. Report — at most six lines

- what was pushed: N commits, their subjects in short, the issues closed;
- deploy: ok / failed at which step;
- health: each app ok or not;
- anything odd in the log.

If PRs merged since the last ship have an *After merging* section (roadmap
lines to change), say so and offer to do it. That is a new commit on `main`,
pushed at the next `/ship`.
