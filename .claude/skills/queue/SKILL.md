---
name: queue
description: Plan work for the unattended issue worker — turn what the owner and you agreed into GitHub issues it can finish alone (goal, done-when, decisions already made, scope), asking the expensive questions first, all at once — and triage what comes back (parked questions, proposed follow-ups, PRs to review, failures). Use when the owner says "/queue", "queue it", "make issues for this", "put it on the worker's list", "what did the worker do?", or "what's waiting for me?".
---

# Planning for the worker

The flow is in docs/decisions/0002: you write issues, the worker
(`tools/agent/worker.sh`, procedure `work-issue`) takes `agent:ready` ones
one at a time and hands each back as a PR; the owner merges and runs
`/ship`.

The night goes well or badly here. An issue the worker can finish alone
says what "done" is and has its expensive decisions already made. Anything
the worker has to stop and ask about is a night lost on that issue.

**The repository is public.** Issue bodies and comments contain no people's
names, no money amounts or counterparties, no screenshots of real data.
Class codes, subject names and diagrams are fine.

## Queue new work

1. **Gather.** From the conversation, the app's `ROADMAP.md` /
   `OPEN_ITEMS.md`, and the code. Check what is already queued:
   `gh issue list --state open --json number,title,labels`.
2. **Slice.** One issue is one PR: a few hours of work, reviewable in one
   sitting. Keep issues independent where you can. When one must wait for
   another's PR to be merged, it gets a line `Depends on #N` (create them in
   order so the numbers exist).
3. **Ask the expensive questions now, all at once.** For each issue, find
   the decisions that are expensive to undo or cannot be undone — the list
   in docs/decisions/0002, *When the worker stops to ask* — and put them
   to the owner as **one numbered list in chat**, grouped by issue, each
   with your recommendation. (The owner answers numbered lists in bulk and
   dislikes forms.) Do not ask about cheap choices: the worker makes those
   and records them.
4. **Draft** each issue in the shape of `.github/ISSUE_TEMPLATE/agent-task.md`:
   Goal · Context · Done when · Decisions already made · Left to the worker ·
   Out of scope · `Depends on #N`. *Done when* must be checkable by the
   worker itself: a test, a behaviour on a page, a build.
5. **Show the owner** a compact list before anything goes public: title,
   labels, one-line goal, dependencies. Create when they say so.
6. **Create**, body written to a file first:

   ```bash
   gh issue create --title "<title>" --body-file /tmp/issue-<slug>.md \
     --label agent:ready --label app:<appNAME>          # add priority:high to jump the queue
   ```

   Leave `agent:ready` off an issue the owner wants to look at first.
7. **Report** the issues with their links. If the worker is not running, say
   how to start it: `tools/agent/worker.sh` in an Orca terminal (`--once` for
   a single issue), Mac on power with the lid open.

## Triage what came back

```bash
gh issue list --state open --label agent:needs-decision --json number,title,url
gh issue list --state open --label agent:review        --json number,title,url
gh issue list --state open --label agent:failed        --json number,title,url
gh issue list --state open --label agent:proposed      --json number,title,url
gh pr list --state open --json number,title,headRefName,url
```

- **needs-decision**: show each parked question with the worker's options
  and recommendation. Take the owner's answers, post them as a comment
  starting "Owner's answer:", then
  `gh issue edit <N> --add-label agent:ready --remove-label agent:needs-decision`.
  The next session continues on the same branch.
- **review**: for each open PR, summarise in a few lines what changed, the
  decisions it made and what it did not do, so the owner can review the
  ones that matter first. Merging stays with the owner (on GitHub, or ask).
  After a merge, make the changes its *After merging* section lists
  (roadmap / OPEN_ITEMS status lines) on `main` and commit them.
- **failed**: say why, from the worker's comment, and propose a fix: a
  sharper *Done when*, a split, a decision the issue was missing. Re-label
  `agent:ready` only once the issue says something new.
- **proposed**: list them; the owner picks. Edit them into shape, then
  `agent:ready`, or close them.
