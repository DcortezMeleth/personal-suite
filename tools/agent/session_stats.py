#!/usr/bin/env python3
"""What one worker session took, from its `claude -p --output-format
stream-json` log (docs/decisions/0002).

    session_stats.py <logfile>

Prints one tab-separated line:

    minutes  turns  usd  limited  resets_at  five_hour_pts  seven_day_pts

- usd: the session's tokens at API prices, as Claude Code reports them. On a
  subscription login nothing is billed per token.
- limited: 1 if the subscription's usage limit cut the session short.
- resets_at: when that limit lifts (epoch seconds), 0 if not limited.
- five_hour_pts / seven_day_pts: percentage points of each usage window the
  session used, from the CLI's rate_limit_event (sampled, so approximate).
"""

import json
import re
import sys

LIMIT_TEXT = re.compile(r"usage limit|hit your limit|limit reached", re.I)


def main() -> None:
    result, limits, limited = {}, [], False
    for line in open(sys.argv[1], errors="replace"):
        try:
            event = json.loads(line)
        except ValueError:
            limited = limited or bool(LIMIT_TEXT.search(line))  # plain stderr from the CLI
            continue
        if event.get("type") == "result":
            result = event
        elif event.get("type") == "rate_limit_event":
            limits.append(event.get("rate_limit_info", {}))

    rejected = [info for info in limits if info.get("status") == "rejected"]
    if rejected:
        limited = True
    if result.get("is_error") and LIMIT_TEXT.search(str(result.get("result", ""))):
        limited = True

    def used(window: str) -> int:
        seen = [info.get("unifiedWindows", {}).get(window, {}).get("utilization") for info in limits]
        seen = [u for u in seen if u is not None]
        return max(0, round((seen[-1] - seen[0]) * 100)) if seen else 0

    resets_at = max([info.get("resetsAt", 0) for info in rejected] or [0])
    print("\t".join(map(str, [
        result.get("duration_ms", 0) // 60000,
        result.get("num_turns", 0),
        f'{result.get("total_cost_usd", 0):.2f}',
        int(limited),
        resets_at,
        used("five_hour"),
        used("seven_day"),
    ])))


if __name__ == "__main__":
    main()
