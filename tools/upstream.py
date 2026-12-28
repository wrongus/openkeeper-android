"""Helps the workflows to follow OpenKeeper.

upstream.py find          prints the commit in use and OpenKeeper's newest one
upstream.py set COMMIT    puts a commit into upstream.properties
upstream.py message COMMIT  prints a commit message for that, with OpenKeeper's changes
upstream.py notes         prints the notes of a release
upstream.py version RUN   prints the version of the build with that number
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

FILE = Path(__file__).resolve().parent.parent / "upstream.properties"


def prop(name):
    return re.search(rf"^{name}=(\S+)$", FILE.read_text(), re.M).group(1)


def version(run):
    text = (FILE.parent / "version.properties").read_text()
    base, first = (re.search(rf"^{name}=([\d.]+)$", text, re.M).group(1) for name in ("version", "first"))
    return f"{base}.{max(0, run - int(first))}"


def git(*args):
    return subprocess.run(["git", *args], check=True, capture_output=True, text=True).stdout


def clean(title):
    """GitHub would link numbers and names to this repository's issues and to people."""
    title = re.sub(r"\s*\(#\d+\)$", "", title)
    return re.sub(r"[@#](?=\w)", "", title)[:200]


def titles(old, new):
    with tempfile.TemporaryDirectory() as folder:
        git("clone", "-q", "--bare", "--filter=tree:0", prop("repository"), folder)
        return [clean(t) for t in git("-C", folder, "log", "--format=%s", f"{old}..{new}").splitlines()]


def main(command, *args):
    if command == "version":
        print(version(int(args[0])))
        return
    if args and not re.fullmatch(r"[0-9a-f]{40}", args[0]):
        sys.exit(f"Not a commit: {args[0]}")
    if command == "find":
        newest = git("ls-remote", prop("repository"), "HEAD").split()[0]
        print(f"old={prop('commit')}\nnew={newest}")
    elif command == "set":
        FILE.write_text(re.sub(r"^commit=.*$", f"commit={args[0]}", FILE.read_text(), flags=re.M))
    elif command == "message":
        changes = titles(prop("commit"), args[0])
        print(f"Update OpenKeeper to {args[0][:8]}\n")
        for title in changes[:50]:
            print(f"- {title}")
        if len(changes) > 50:
            print(f"- and {len(changes) - 50} more")
    elif command == "notes":
        print("Open this page on your phone and tap the .apk file below to install.\n")
        print(git("log", "-1", "--format=%B").strip())
        print(f"\nOpenKeeper source: {prop('commit')}")  # The app looks for this line
    else:
        sys.exit(__doc__)


main(*sys.argv[1:])
