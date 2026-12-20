# neembuu-uploader.github.io

The website of [Neembuu Uploader](https://github.com/Neembuu-Uploader/neembuu-uploader),
served at <https://neembuu-uploader.github.io/>.

## How it updates

The page lists the latest release of the main repository, with its downloads and
release notes. [`scripts/build.py`](scripts/build.py) reads them from the GitHub
API at build time and fills them into [`src/index.html`](src/index.html).

The [Deploy](.github/workflows/deploy.yml) workflow builds and publishes the site:

- on every push to `main`;
- when a release is published, edited or deleted in the main repository: its
  `Website` workflow starts this one, using the `SITE_DEPLOY_TOKEN` secret;
- by hand, from the Actions tab.

The number of supported hosts is not built in: the page reads it in the browser
from the plugin index that the main repository publishes at
`/neembuu-uploader/updates/v3.1/index.json`.

## The guide

[`src/guide.html`](src/guide.html) is a static page: it does not change with
releases. Its screenshots are in [`src/guide/`](src/guide/); they were painted
from the app's own windows at twice their size, so keep any new ones at 2x and
set `width` and `height` to half their pixel size.

Do not add a top-level `neembuu-uploader/` folder here: that path belongs to the
main repository's own GitHub Pages site, which serves the host plugins.

## Build locally

```sh
GITHUB_TOKEN=$(gh auth token) python3 scripts/build.py _site
python3 -m http.server -d _site
```

The token is optional; without it the GitHub API allows 60 requests an hour.
