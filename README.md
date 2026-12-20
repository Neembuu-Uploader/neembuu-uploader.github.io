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

### Retake the screenshots

[`tools/screenshots/take.sh`](tools/screenshots/take.sh) retakes them all, for
example after a release that changes how the app looks. It needs a JDK, curl and
python3, and runs only on a machine with a screen: the screenshots show the
app's macOS look, so take them on a Mac.

1. Download the release's "Any system with Java" archive and extract it (it is
   a RAR: `brew install unar`, then `unar` it).
2. Run the script with the `dist` folder it contains, the one that holds
   `NeembuuUploader.jar`:

   ```sh
   tools/screenshots/take.sh ~/Downloads/dist
   ```

   The app's windows open for about a minute; leave them alone.
3. Look at the new pictures in `src/guide/` before you commit them. The app
   lists hosts in no fixed order, so check that the `alt` texts in
   `src/guide.html` still name them in the right order. The script tells you
   when a picture's size no longer matches its `width` and `height`.

How it works:

- The app runs with a new, empty home folder each time, so it shows the
  first-start dialogs and your own settings and accounts never appear.
- It gets the host plugins from the main repository's GitHub Pages site, and
  stops if they are not there. `--plugins DIR` takes a local copy instead: the
  `updates/v3.1` folder of the `github-pages` artifact of the main repository's
  Plugins workflow.
- [`Shots.java`](tools/screenshots/Shots.java) clicks through the app inside
  the same Java process and paints each window to a PNG, so it needs no
  screen-recording permission. It uses the app's internal field names, so a
  release that renames them needs a matching change here.
- **Nothing is uploaded.** The finished upload is drawn with the link from a
  real upload of `neembuu-uploader-test.txt` to GoFile.io (`--link URL` changes
  it). The script stops before the upload is sent if the app starts it, and
  fails if the app contacted a file host during the run.

## The `/neembuu-uploader/` path

Do not add a top-level `neembuu-uploader/` folder here: that path belongs to the
main repository's own GitHub Pages site, which serves the host plugins.

## Build locally

```sh
GITHUB_TOKEN=$(gh auth token) python3 scripts/build.py _site
python3 -m http.server -d _site
```

The token is optional; without it the GitHub API allows 60 requests an hour.
