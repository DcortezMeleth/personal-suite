#!/usr/bin/env python3
"""Choose the next issue for the worker (docs/decisions/0002).

    gh issue list --label agent:ready --json number,title,author,labels,body \\
      | pick.py <owner-login> <open-issue-numbers, comma-separated>

Prints `<number>\\t<branch>\\t<title>` for the issue to take, or nothing.

Only the owner's issues are taken: the repository is public, and an issue
anyone else opened is text, not work. An issue with a line `Depends on #N`
waits while #N is open. `priority:high` goes first, then the oldest.
"""

import json
import re
import sys
import unicodedata


def slug(title: str) -> str:
    ascii_title = unicodedata.normalize("NFKD", title.replace("ł", "l").replace("Ł", "L"))
    ascii_title = ascii_title.encode("ascii", "ignore").decode().lower()
    words = re.sub(r"[^a-z0-9]+", "-", ascii_title).strip("-")
    if len(words) > 40:  # cut at a word boundary, not mid-word
        words = words[:41].rsplit("-", 1)[0]
    return words or "issue"


def main() -> None:
    owner = sys.argv[1]
    open_numbers = {int(n) for n in sys.argv[2].split(",") if n}
    issues = json.load(sys.stdin)

    ready = []
    for issue in issues:
        if issue["author"]["login"] != owner:
            continue
        deps = {int(n) for n in re.findall(r"(?im)^\s*depends on\s+#(\d+)", issue.get("body") or "")}
        if deps & open_numbers:
            continue
        labels = {label["name"] for label in issue["labels"]}
        ready.append((0 if "priority:high" in labels else 1, issue["number"], issue))

    if not ready:
        return
    _, number, issue = min(ready)
    print(f"{number}\tagent/{number}-{slug(issue['title'])}\t{issue['title']}")


if __name__ == "__main__":
    main()
