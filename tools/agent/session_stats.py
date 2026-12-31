#!/usr/bin/env python3
"""What one worker session took, from its log (docs/decisions/0002): either
`claude -p --output-format stream-json` or `codex exec --json`.

    session_stats.py <logfile>

Prints one tab-separated line:

    turns  usd  limited  resets_at  five_hour_pts  seven_day_pts

- turns: Claude Code's turn count; for Codex, the commands and edits it ran.
- usd: the session's tokens at API prices, as Claude Code reports them; "-"
  for Codex, which does not report one. On a subscription login nothing is
  billed per token.
- limited: 1 if the subscription's usage limit cut the session short.
- resets_at: when that limit lifts (epoch seconds), 0 if not limited or unknown.
- five_hour_pts / seven_day_pts: percentage points of each usage window the
  session used. Claude Code reports the windows in its log; Codex keeps them
  in its own session file (~/.codex/sessions), found by the thread id.
"""

import glob
import json
import os
import re
import sys

LIMIT_TEXT = re.compile(r"usage limit|hit your limit|limit reached", re.I)


def read(path: str):
    """The log's JSON events, and whether a plain-text line spoke of the limit."""
    events, limited = [], False
    for line in open(path, errors="replace"):
        try:
            events.append(json.loads(line))
        except ValueError:
            limited = limited or bool(LIMIT_TEXT.search(line))  # plain stderr from the CLI
    return [e for e in events if isinstance(e, dict)], limited


def points(seen: list) -> int:
    seen = [u for u in seen if u is not None]
    return max(0, round(seen[-1] - seen[0])) if seen else 0


def claude(events: list, limited: bool) -> list:
    result = next((e for e in reversed(events) if e.get("type") == "result"), {})
    limits = [e.get("rate_limit_info", {}) for e in events if e.get("type") == "rate_limit_event"]
    rejected = [info for info in limits if info.get("status") == "rejected"]
    limited = limited or bool(rejected) or bool(
        result.get("is_error") and LIMIT_TEXT.search(str(result.get("result", ""))))

    def used(window: str) -> int:  # utilization is a fraction
        seen = [info.get("unifiedWindows", {}).get(window, {}).get("utilization") for info in limits]
        return points([u * 100 for u in seen if u is not None])

    return [
        result.get("num_turns", 0),
        f'{result.get("total_cost_usd", 0):.2f}',
        int(limited),
        max([info.get("resetsAt", 0) for info in rejected] or [0]),
        used("five_hour"),
        used("seven_day"),
    ]


def codex_session_file(thread_id: str) -> str:
    home = os.environ.get("CODEX_HOME", os.path.expanduser("~/.codex"))
    found = glob.glob(os.path.join(home, "sessions", "**", f"rollout-*{thread_id}.jsonl"), recursive=True)
    return found[0] if found else ""


def codex(events: list, limited: bool) -> list:
    turns = sum(1 for e in events if e.get("type") == "item.completed"
                and e.get("item", {}).get("type") in ("command_execution", "file_change", "mcp_tool_call"))
    for e in events:
        if e.get("type") in ("error", "turn.failed"):
            limited = limited or bool(LIMIT_TEXT.search(json.dumps(e)))

    windows = []  # rate_limits snapshots, oldest first
    thread = next((e.get("thread_id") for e in events if e.get("type") == "thread.started"), "")
    session = codex_session_file(thread) if thread else ""
    if session:
        for line in open(session, errors="replace"):
            try:
                payload = json.loads(line).get("payload") or {}
            except ValueError:
                continue
            if isinstance(payload, dict) and payload.get("type") == "token_count" and payload.get("rate_limits"):
                windows.append(payload["rate_limits"])

    last = windows[-1] if windows else {}
    resets_at = 0
    if last.get("rate_limit_reached_type"):
        limited = True
    if limited:  # the window that is full is the one to wait for
        full = [w for w in (last.get("primary"), last.get("secondary"))
                if w and (w.get("used_percent") or 0) >= 100]
        resets_at = max([w.get("resets_at") or 0 for w in full] or [0])

    def used(window: str) -> int:  # used_percent is already in percent
        return points([(w.get(window) or {}).get("used_percent") for w in windows])

    return [turns, "-", int(limited), resets_at, used("primary"), used("secondary")]


def main() -> None:
    events, limited = read(sys.argv[1])
    is_codex = any(e.get("type") == "thread.started" for e in events)
    print("\t".join(map(str, (codex if is_codex else claude)(events, limited))))


if __name__ == "__main__":
    main()
