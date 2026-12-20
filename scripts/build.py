#!/usr/bin/env python3
"""Builds the Neembuu Uploader website into an output folder.

Reads the releases of the main repository from the GitHub API and fills them
into src/index.html; every other file in src/ is copied as it is.

Usage: python3 scripts/build.py OUTPUT_DIR
Environment: GITHUB_TOKEN (optional, avoids the API's anonymous rate limit),
             REPOSITORY (default Neembuu-Uploader/neembuu-uploader).
"""

import html
import json
import os
import re
import shutil
import sys
import urllib.request
from datetime import datetime
from pathlib import Path
from string import Template

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src"
REPOSITORY = os.environ.get("REPOSITORY", "Neembuu-Uploader/neembuu-uploader")
OLDER_RELEASES = 4


def github(path):
    request = urllib.request.Request(
        f"https://api.github.com/{path}",
        # The html+json media type adds body_html: the release notes as
        # HTML that GitHub has already rendered and sanitized.
        headers={
            "Accept": "application/vnd.github.html+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "neembuu-uploader-website",
        },
    )
    token = os.environ.get("GITHUB_TOKEN")
    if token:
        request.add_header("Authorization", f"Bearer {token}")
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.load(response)


def platform(asset_name):
    name = asset_name.lower()
    if name.endswith(".exe"):
        return "Windows installer"
    if "windows" in name or "win32" in name or "win64" in name:
        return "Windows"
    if "linux" in name:
        return "Linux"
    if "mac" in name or "osx" in name or name.endswith(".dmg"):
        return "macOS"
    return "Any system with Java"


def size(num_bytes):
    return f"{num_bytes / 1_000_000:.1f} MB"


def date(iso):
    return datetime.fromisoformat(iso.replace("Z", "+00:00")).strftime("%-d %B %Y")


def notes(release):
    body = release.get("body_html") or ""
    # Older notes start with a "==== Changes in v 3.5.0 ====" line, which
    # repeats the heading the page already shows.
    body = re.sub(r"^\s*<p>=+[^<]*=+</p>\s*", "", body)
    return body or "<p>No release notes.</p>"


def downloads(release):
    items = []
    for asset in release["assets"]:
        extension = asset["name"].rsplit(".", 1)[-1] if "." in asset["name"] else ""
        items.append(
            '<li><a class="download" href="{url}">'
            '<span class="platform">{platform}</span>'
            '<span class="meta">{name} · {size}</span></a></li>'.format(
                url=html.escape(asset["browser_download_url"]),
                platform=html.escape(platform(asset["name"])),
                name=html.escape(asset["name"] if not extension else f".{extension}"),
                size=size(asset["size"]),
            )
        )
    if not items:
        items.append(
            f'<li><a class="download" href="{html.escape(release["html_url"])}">'
            '<span class="platform">See the release on GitHub</span></a></li>'
        )
    # The installer first, then the rest in a stable order.
    items.sort(key=lambda item: ("Windows installer" not in item, item))
    return "\n".join(items)


def history(releases):
    sections = []
    for release in releases:
        sections.append(
            '<details>\n<summary><span class="version">{name}</span>'
            '<time datetime="{iso}">{date}</time></summary>\n'
            '<div class="notes">{notes}</div>\n'
            '<p><a href="{url}">Downloads for {tag}</a></p>\n</details>'.format(
                name=html.escape(release["name"] or release["tag_name"]),
                iso=release["published_at"],
                date=date(release["published_at"]),
                notes=notes(release),
                url=html.escape(release["html_url"]),
                tag=html.escape(release["tag_name"]),
            )
        )
    return "\n".join(sections)


def main(out):
    repo = github(f"repos/{REPOSITORY}")
    releases = [
        r for r in github(f"repos/{REPOSITORY}/releases?per_page=30")
        if not r["draft"] and not r["prerelease"] and r["published_at"]
    ]
    releases.sort(key=lambda r: r["published_at"], reverse=True)
    if not releases:
        sys.exit(f"{REPOSITORY} has no published release to show.")
    latest, older = releases[0], releases[1 : 1 + OLDER_RELEASES]

    values = {
        "repo_url": html.escape(repo["html_url"]),
        "releases_url": html.escape(repo["html_url"] + "/releases"),
        "issues_url": html.escape(repo["html_url"] + "/issues"),
        "version": html.escape(latest["tag_name"]),
        "release_name": html.escape(latest["name"] or latest["tag_name"]),
        "release_url": html.escape(latest["html_url"]),
        "release_iso": latest["published_at"],
        "release_date": date(latest["published_at"]),
        "downloads": downloads(latest),
        "notes": notes(latest),
        "history": history(older),
        "history_hidden": "" if older else "hidden",
        "year": str(datetime.now().year),
    }
    page = Template((SRC / "index.html").read_text(encoding="utf-8")).substitute(values)

    if out.exists():
        shutil.rmtree(out)
    shutil.copytree(SRC, out)
    (out / "index.html").write_text(page, encoding="utf-8")
    # Serve the files as they are: no Jekyll processing on GitHub Pages.
    (out / ".nojekyll").touch()
    print(f"Built {out} for {latest['tag_name']} ({len(older)} older releases)")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(Path(sys.argv[1]).resolve())
