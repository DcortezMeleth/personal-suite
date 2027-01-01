#!/usr/bin/env python3
"""PreToolUse guard for the unattended issue worker (docs/decisions/0002).

The agent CLI runs this before every tool call the worker makes that runs a
command or changes a file: Claude Code's Bash, Edit, Write and NotebookEdit
(tools/agent/worker-settings.json), Codex's Bash and apply_patch (the hook
worker.sh passes with `-c hooks.PreToolUse=…`). Both send the same JSON on
stdin. Exit 0 lets the call through; exit 2 refuses it, and what is printed on
stderr is shown to the agent as the reason. The worker runs with permissions
and sandbox bypassed, so this is the only thing between it and the home lab,
the owner's checkout and the owner's database.

It is a list of tripwires, not a sandbox: it catches the commands an agent
would plausibly type, not a determined attempt to get round it. It fails
closed: unconfigured, or on any error of its own, it refuses.

Needs AGENT_WORKTREE (the worker's checkout) and AGENT_OWNER_CHECKOUT (the
owner's), both set by tools/agent/worker.sh.
"""

import json
import os
import re
import subprocess
import sys
import time


SUBJECT = ""  # the call being checked, for the refusal log


def refuse(why: str) -> None:
    print(f"Refused by tools/agent/guard.py: {why}", file=sys.stderr)
    log = os.environ.get("AGENT_GUARD_LOG")  # ~/.agent-worker/guard.log, set by worker.sh
    if log:
        try:
            with open(log, "a") as f:
                f.write(f"{time.strftime('%F %T')}\t{SUBJECT[:300]!r}\t{why}\n")
        except OSError:
            pass
    sys.exit(2)


WORKTREE = os.path.realpath(os.environ.get("AGENT_WORKTREE", "/nonexistent-worktree"))
OWNER = os.path.realpath(os.environ.get("AGENT_OWNER_CHECKOUT", "/nonexistent-owner"))
TMP_DIRS = [os.path.realpath(d) for d in ("/tmp", "/private/tmp", os.environ.get("TMPDIR", "/tmp"))]

# Addresses and names of the home lab. Reading from it is harmless, writing
# to it is not (the planner's live data is there), and telling them apart in
# a shell command is not worth getting wrong.
HOMELAB = r"lab\.piernik\.dev|192\.168\.0\.\d+|10\.10\.10\.\d+|\bplatforma\b|\bpve01\b|deploy-homelab"

OWNER_PORTS = r"\b(300\d|808\d)\b"  # the owner's dev servers; the worker's are +100

# `git push`, allowing global options in between (`git -C dir push`), but not
# the word "push" inside a commit message.
GIT_PUSH = r"\bgit((\s+-[Cc]\s+\S+)|(\s+--[\w-]+(=\S+)?))*\s+push\b"

BASH_RULES = [
    # --- pushing and GitHub -------------------------------------------------
    # `--force-with-lease` alone is allowed, to the worker's own branch (below).
    (GIT_PUSH + r"[^;&|\n]*(\s--force(?![\w-])|\s-f\b|--force-with-lease=|\s\+\S)",
     "force pushes only as `--force-with-lease`, to your own agent/* branch."),
    (GIT_PUSH + r"[^;&|\n]*(\s--all\b|\s--mirror\b|\s--tags\b|\s--delete\b|\s-d\b)",
     "push one agent/* branch by name, nothing else."),
    (r"\bgh\s+pr\s+merge\b", "merging is the owner's call."),
    (r"\bgh\s+(repo\s+(?!view\b)|release|secret|variable|workflow|ssh-key|gpg-key|auth|gist|ruleset|codespace)",
     "the worker only works with issues and its own pull requests."),
    (r"\bgh\s+(issue|label)\s+(delete|transfer|lock|unlock)\b", "the worker does not delete or lock issues."),
    (r"\bgh\s+api\b(?=[^;&|\n]*(\s-X\s*|\s--method[= ]\s*)(DELETE|PUT|PATCH))",
     "use gh issue / gh pr subcommands instead of writing through gh api."),
    # --- the home lab -------------------------------------------------------
    (r"(^|[\s;&|(`$])(ssh|scp|sftp|rsync)\s", "the worker has no business on other machines."),
    (HOMELAB, "the home lab is out of bounds; deploying is /ship's job, the owner's call."),
    # --- the owner's machine ------------------------------------------------
    (r"\b(pkill|killall)\b", "kill only processes you started, by PID."),
    (r"\bgit\s+config\s+(--global|--system)\b", "do not change the owner's git configuration."),
    (r"\b(colima\s+(stop|delete|restart)|docker\s+(stop|kill|rm|rmi|system\s+prune|volume\s+rm|network\s+rm)|docker\s+compose\b[^;&|\n]*\b(down|stop|rm)\b)",
     "containers on this machine belong to the owner."),
    (r"\bbrew\s+services\s+(stop|restart)\b|\blaunchctl\s+(unload|bootout|stop|remove)\b",
     "system services belong to the owner."),
    (r"\b(dropdb|pg_dumpall)\b|\bdrop\s+database\b", "databases are not dropped by the worker."),
    (r"\brm\s+-[a-zA-Z]*r[a-zA-Z]*\s+(/\s|/$|~|\$HOME|\.\./)", "recursive deletes stay inside the worktree."),
]


def check_ci_untouched(source: str) -> None:
    """Refuse a push whose branch changes .github/. CI runs a pull request's
    own workflow files, so a worker branch that changed them could give its
    CI run write access and push to main from there, round this guard."""
    def git(*args: str) -> subprocess.CompletedProcess:
        return subprocess.run(["git", "-C", WORKTREE, *args], capture_output=True, text=True)

    if source != "HEAD" and git("rev-parse", "-q", "--verify", f"refs/heads/{source}").returncode != 0:
        source = "HEAD"  # not a local branch: git would push nothing; check what is checked out
    diff = git("diff", "--name-only", f"origin/main...{source}", "--", ".github")
    if diff.returncode != 0:
        refuse(f"cannot tell what {source} changes against origin/main in {WORKTREE}.")
    if diff.stdout.strip():
        refuse("this branch changes .github/ (CI), which only the owner may push; "
               "undo that change, or park the question on the issue.")


def check_bash(cmd: str) -> None:
    for pattern, why in BASH_RULES:
        if re.search(pattern, cmd, re.IGNORECASE):
            refuse(why)

    # A push must name an agent/* branch on origin, and every push in the
    # command must. `git push` with no arguments would follow whatever
    # upstream is set, so it is refused rather than trusted. Rewriting the
    # worker's own branch (review fixes folded into their commits) is
    # allowed with --force-with-lease, which fails if the branch moved on
    # GitHub since the worker last fetched it.
    for m in re.finditer(GIT_PUSH + r"([^;&|\n]*)", cmd):
        args = re.sub(r"\s+\d*>.*$", "", m.group(m.re.groups))  # drop `2>&1`, `> log`
        push = re.match(r"^(\s+(-u|--set-upstream|-q|--quiet|--force-with-lease|--force-if-includes))*"
                        r"\s+origin\s+(?P<head>HEAD:)?(refs/heads/)?(?P<branch>agent/[\w./-]+)\s*$", args)
        if not push:
            refuse("the worker may push only its own branch: `git push -u origin agent/<N>-<slug>`.")
        check_ci_untouched("HEAD" if push.group("head") else push.group("branch"))

    # Killing something that listens on one of the owner's ports.
    if re.search(r"\bkill\b", cmd) and re.search(OWNER_PORTS, cmd):
        refuse("ports 3000-3009 and 8080-8089 are the owner's apps; yours are 100 higher.")

    # The owner's database is `delfin`; the worker's is `delfin_agent`.
    stripped = re.sub(r"delfin_agent", "", cmd)
    if re.search(r"(-d\s*|--dbname[= ]\s*|dbname=|:5432/|localhost/)delfin\b", stripped):
        refuse("the database `delfin` is the owner's; the worker uses `delfin_agent`.")

    # The owner's checkout, by path. The worker's own checkout sits beside it
    # (`…/delFIN-agent`), so a bare prefix match would refuse that too.
    if re.search(re.escape(OWNER) + r"(?![\w-])", cmd):
        refuse(f"{OWNER} is the owner's checkout; work in {WORKTREE}.")


def inside(path: str, roots: list[str]) -> bool:
    real = os.path.realpath(path)
    return any(real == r or real.startswith(r + os.sep) for r in roots)


def check_write(path: str, base: str = "") -> None:
    if not path:
        return
    if not os.path.isabs(path):
        path = os.path.join(base or WORKTREE, path)
    if not inside(path, [WORKTREE, *TMP_DIRS]):
        refuse(f"writes stay inside the worktree ({WORKTREE}) or /tmp; not {path}.")


# Codex's apply_patch names every file it touches on one of these lines.
PATCH_FILE = re.compile(r"^\*\*\* (?:Add File|Update File|Delete File|Move to): (.+?)\s*$", re.M)


def main() -> None:
    global SUBJECT
    if "AGENT_WORKTREE" not in os.environ or "AGENT_OWNER_CHECKOUT" not in os.environ:
        refuse("AGENT_WORKTREE and AGENT_OWNER_CHECKOUT are not set, so nothing can be checked.")
    event = json.load(sys.stdin)
    tool = event.get("tool_name", "")
    args = event.get("tool_input", {}) or {}
    SUBJECT = f"{tool}: {args.get('command') or args.get('file_path') or args.get('notebook_path') or ''}"
    if tool == "Bash":
        cmd = args.get("command", "")
        check_bash(" ".join(cmd) if isinstance(cmd, list) else cmd)
    elif tool in ("Edit", "Write", "MultiEdit"):
        check_write(args.get("file_path", ""))
    elif tool == "NotebookEdit":
        check_write(args.get("notebook_path", ""))
    elif tool == "apply_patch":
        for path in PATCH_FILE.findall(args.get("command", "")):
            check_write(path, event.get("cwd", ""))
    sys.exit(0)


if __name__ == "__main__":
    try:
        main()
    except SystemExit:
        raise
    except Exception as e:  # a guard that crashes must not wave the call through
        refuse(f"the guard itself failed ({type(e).__name__}: {e}).")
