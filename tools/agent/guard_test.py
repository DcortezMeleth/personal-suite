#!/usr/bin/env python3
"""Cases for guard.py: what the worker may and may not do.

    python3 tools/agent/guard_test.py

Each case feeds the hook the JSON Claude Code or Codex would and checks the
exit code.
"""

import json
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ENV = {
    **os.environ,
    "AGENT_WORKTREE": "/Users/bsadel/delFIN-agent",
    "AGENT_OWNER_CHECKOUT": "/Users/bsadel/delFIN",
}

ALLOW, REFUSE = 0, 2

BASH = [
    # pushing
    (ALLOW, "git push -u origin agent/12-move-lessons"),
    (ALLOW, "git push origin HEAD:agent/12-move-lessons 2>&1 | tail -3"),
    (ALLOW, "git -C /Users/bsadel/delFIN-agent push -u origin agent/7-x"),
    (ALLOW, "git commit -m 'push the button further left'"),
    (ALLOW, "git commit -qF /tmp/msg.md\ngit push -u origin agent/1-x\ngh pr create --body-file /tmp/pr.md"),
    (REFUSE, "git status\ngit push origin main"),
    (REFUSE, "git push"),
    (REFUSE, "git push origin main"),
    (REFUSE, "git push origin HEAD"),
    (REFUSE, "git push --force origin agent/12-x"),
    (REFUSE, "git push -f origin agent/12-x"),
    (REFUSE, "git push origin +agent/12-x"),
    (REFUSE, "git push origin --delete agent/12-x"),
    (REFUSE, "git push origin agent/12-x && git push origin main"),
    # GitHub
    (ALLOW, "gh issue view 12 --json body,comments"),
    (ALLOW, "gh issue edit 12 --add-label agent:working --remove-label agent:ready"),
    (ALLOW, "gh pr create --title 'x' --body-file /tmp/pr.md --head agent/12-x"),
    (ALLOW, "gh api repos/DcortezMeleth/personal-suite/issues/12/comments"),
    (ALLOW, "gh repo view --json nameWithOwner"),
    (REFUSE, "gh pr merge 13 --rebase"),
    (REFUSE, "gh repo edit --visibility private"),
    (REFUSE, "gh issue delete 12 --yes"),
    (REFUSE, "gh api -X DELETE repos/DcortezMeleth/personal-suite/git/refs/heads/main"),
    (REFUSE, "gh auth token"),
    # home lab
    (REFUSE, "ssh platforma docker ps"),
    (REFUSE, "infra/deploy-homelab.sh"),
    (REFUSE, "curl -s https://plan.lab.piernik.dev/health"),
    (REFUSE, "curl http://192.168.0.183:9301/"),
    (REFUSE, "rsync -a dist/ somewhere:/tmp"),
    # the owner's machine
    (ALLOW, "kill 4242"),
    (ALLOW, "lsof -nP -iTCP:3101 -sTCP:LISTEN"),
    (REFUSE, "kill $(lsof -ti:3001)"),
    (REFUSE, "pkill -f vite"),
    (REFUSE, "docker stop ytzero"),
    (REFUSE, "colima stop"),
    (REFUSE, "brew services stop postgresql@14"),
    (REFUSE, "git config --global user.name bot"),
    (REFUSE, "rm -rf ~/"),
    (ALLOW, "rm -rf services/belFER/frontend/dist"),
    # databases
    (ALLOW, "psql -h localhost -U delfin -d delfin_agent -c 'select 1'"),
    (ALLOW, "DELFIN_DATABASE_URL=jdbc:postgresql://localhost:5432/delfin_agent bazel run //services/delFIN/backend:server"),
    (REFUSE, "psql -h localhost -U delfin -d delfin -c 'select 1'"),
    (REFUSE, "DELFIN_DATABASE_URL=jdbc:postgresql://localhost:5432/delfin bazel run //services/delFIN/backend:server"),
    (REFUSE, "dropdb delfin_agent"),
    (REFUSE, "psql -c 'DROP DATABASE delfin_agent'"),
    # the owner's checkout
    (ALLOW, "cat /Users/bsadel/delFIN-agent/CLAUDE.md"),
    (ALLOW, "cat ~/.claude/projects/-Users-bsadel-delFIN/memory/MEMORY.md"),
    (REFUSE, "cd /Users/bsadel/delFIN && git status"),
    (REFUSE, "git -C /Users/bsadel/delFIN commit -am x"),
]

WRITES = [
    (ALLOW, "Write", "/Users/bsadel/delFIN-agent/services/belFER/docs/ROADMAP.md"),
    (ALLOW, "Edit", "services/delFIN/frontend/src/App.tsx"),
    (ALLOW, "Write", "/tmp/pr-body.md"),
    (REFUSE, "Write", "/Users/bsadel/delFIN/CLAUDE.md"),
    (REFUSE, "Edit", "/Users/bsadel/.claude/settings.json"),
    (REFUSE, "Write", "/Users/bsadel/delFIN-agent/../delFIN/x"),
]


def patch(*lines: str) -> str:
    return "\n".join(["*** Begin Patch", *lines, "*** End Patch"])


# Codex edits files with apply_patch; relative paths are from the session's cwd.
PATCHES = [
    (ALLOW, "/Users/bsadel/delFIN-agent", patch("*** Add File: note.md", "+hi")),
    (ALLOW, "/Users/bsadel/delFIN-agent/services", patch("*** Update File: belFER/frontend/src/App.tsx", "@@", "-a", "+b")),
    (ALLOW, "/Users/bsadel/delFIN-agent", patch("*** Add File: /tmp/pr-body.md", "+x")),
    (REFUSE, "/Users/bsadel/delFIN-agent", patch("*** Update File: ../delFIN/CLAUDE.md", "@@", "-a", "+b")),
    (REFUSE, "/Users/bsadel/delFIN-agent", patch("*** Add File: ok.md", "+x", "*** Update File: /Users/bsadel/.zshrc", "@@", "+y")),
    (REFUSE, "/Users/bsadel/delFIN-agent", patch("*** Update File: a.md", "*** Move to: /Users/bsadel/delFIN/a.md")),
    (REFUSE, "/Users/bsadel/delFIN-agent", patch("*** Delete File: /Users/bsadel/delFIN/README.md")),
]


def run(event, env=ENV) -> int:
    return subprocess.run(
        [sys.executable, os.path.join(HERE, "guard.py")],
        input=event if isinstance(event, str) else json.dumps(event),
        text=True, env=env, capture_output=True,
    ).returncode


def main() -> None:
    failures = 0
    cases = [(want, {"tool_name": "Bash", "tool_input": {"command": cmd}}, cmd) for want, cmd in BASH]
    cases += [(want, {"tool_name": tool, "tool_input": {"file_path": path}}, f"{tool} {path}") for want, tool, path in WRITES]
    cases += [(want, {"tool_name": "apply_patch", "cwd": cwd, "tool_input": {"command": p}}, f"apply_patch in {cwd}: {p!r}")
              for want, cwd, p in PATCHES]
    cases += [
        (ALLOW, {"tool_name": "Bash", "tool_input": {"command": ["git", "status"]}}, "command as a list"),
        (REFUSE, {"tool_name": "Bash", "tool_input": {"command": ["bash", "-lc", "deploy-homelab.sh"]}}, "list command, home lab"),
        (REFUSE, "not json", "guard's own error fails closed"),
    ]
    unconfigured = {k: v for k, v in ENV.items() if k != "AGENT_OWNER_CHECKOUT"}
    if run({"tool_name": "Bash", "tool_input": {"command": "ls"}}, unconfigured) != REFUSE:
        failures += 1
        print("FAIL  want refuse without AGENT_OWNER_CHECKOUT")
    for want, event, label in cases:
        got = run(event)
        if got != want:
            failures += 1
            print(f"FAIL  want {'allow' if want == ALLOW else 'refuse'}, got exit {got}: {label}")
    print(f"{len(cases) - failures}/{len(cases)} passed")
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main()
