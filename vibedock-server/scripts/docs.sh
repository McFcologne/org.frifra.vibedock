#!/bin/sh
# Makes the screenshots of the user manual (docs/manual/images) again, always identical for the same sources: builds
# the server, starts it with the demo data of e2e/docs/screenshots.mjs (fixed clock, made-up usage and weather, no
# network access to providers), takes the pictures with Playwright's Chromium and stops it.
#   scripts/docs.sh                 version shown: the newest CHANGELOG.md section, else the checkout's version (scripts/version.sh)
#   scripts/docs.sh serve           no screenshots: the demo server stays up at http://127.0.0.1:10001/admin for local work
#   DEMO_DATA=docker.data scripts/docs.sh serve   the same with that data directory (demo-… tokens give made-up usage)
#   DOCS_VERSION=0.1.0 scripts/docs.sh
#   EMOJI_DIR=…/twemoji/svg         another Twemoji SVG (or 72x72 PNG) set than the repository's third-party/twemoji/svg
#   PLAYWRIGHT_CHROMIUM=…/chromium  a Chromium of your own instead of Playwright's
#   DOCS_PDF=…/vibedock-manual.pdf    also makes the PDF (docs/manual/style-html, fonts in third-party/fonts): pandoc 3 makes HTML, the
#                                     Chromium of the screenshots prints it (e2e/docs/manual-pdf.mjs); the Docker build does
#   LICENSE_INVENTORY=…/components.json  the Docker image's components for the PDF's license list (the Docker build)
#   DOCS_COMMIT=<sha> DOCS_STAMP=<unix time>  the build's commit and its date (default: the checkout's HEAD)
set -eu
server=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$server"
# Running it directly or through IntelliJ's Shell configuration must use the project's Java 27.
# IntelliJ may supply another JAVA_HOME; `/usr/libexec/java_home` only locates the installed JDK and
# does not modify macOS' JDK registry.
if [ -x /usr/libexec/java_home ]; then
  java27=$(/usr/libexec/java_home -v 27 2>/dev/null || true)
  [ -z "$java27" ] || JAVA_HOME=$java27
fi
[ -z "${JAVA_HOME:-}" ] || export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"
# IntelliJ bundles Maven but does not add it to a shell configuration's PATH.
command -v mvn >/dev/null 2>&1 || for d in /opt/homebrew/bin /usr/local/bin /usr/local/opt/maven/bin "$HOME/.sdkman/candidates/maven/current/bin" \
  "/Applications/IntelliJ IDEA.app/Contents/plugins/maven-plugin/lib/maven3/bin"; do
  [ -x "$d/mvn" ] && PATH="$d:$PATH" && break
done
if [ -n "${DOCS_VERSION:-}" ]; then
  version=$DOCS_VERSION
elif changelog=$(sed -n -E 's/^## Server ([0-9]+\.[0-9]+\.[0-9]+)[[:space:]]*$/\1/p' ../CHANGELOG.md | head -n 1) && [ -n "$changelog" ]; then
  # The newest CHANGELOG section is the version being prepared, also before its tag exists.
  version=$changelog
else
  # The project's version script is the source of truth. Commit distance and hash are useful for
  # development artifacts but would make committed documentation pictures non-reproducible.
  version=$(sh scripts/version.sh | sed -E 's/-[0-9]+-g[0-9a-f]+//')
fi
printf 'Documentation version: %s\n' "$version"
mvn -q -Drevision="$version" -DskipTests package dependency:build-classpath -Dmdep.outputFile=target/docs-classpath.txt
# The Twemoji graphics versioned in the repository (third-party/twemoji, see its README.md), as for the server.
EMOJI_DIR=${EMOJI_DIR:-$(cd .. && pwd)/third-party/twemoji/svg}
[ -d "$EMOJI_DIR" ] || { echo "No Twemoji graphics in $EMOJI_DIR (EMOJI_DIR)" >&2; exit 1; }
[ -d e2e/node_modules ] || (cd e2e && npm ci --silent)
export EMOJI_DIR DOCS_VERSION="$version"
if [ "${1:-}" = serve ]; then cd e2e && exec node docs/screenshots.mjs --serve; fi
(cd e2e && node docs/screenshots.mjs)
if [ -n "${DOCS_PDF:-}" ]; then
    manual=$(cd ../docs/manual && pwd)
    case "$DOCS_PDF" in /*) pdf=$DOCS_PDF ;; *) pdf=$server/$DOCS_PDF ;; esac
    # The build: commit and its date; the date is also the PDF's date.
    commit=${DOCS_COMMIT:-$(git -c safe.directory='*' rev-parse HEAD 2>/dev/null || echo unknown)}
    stamp=${DOCS_STAMP:-$(git -c safe.directory='*' show -s --format=%ct "$commit" 2>/dev/null || echo 1791963660)}
    built=$(date -u -d "@$stamp" +%Y-%m-%d 2>/dev/null || date -u -r "$stamp" +%Y-%m-%d)  # GNU or BSD date
    # The third-party licenses of this build at the end of the License chapter: the JAR's Maven report, and in the
    # Docker build the image's inventory as well.
    node scripts/license-appendix.mjs target/classes/MAVEN-THIRD-PARTY.txt "${LICENSE_INVENTORY:-}" > target/manual-licenses.md
    # The cover pictures are the 65-case-*.png made above.
    (cd e2e && node docs/manual-pdf.mjs --out "$pdf" --version "$version" --build "$(echo "$commit" | cut -c1-7), $built" "$server/target/manual-licenses.md")
    echo "Manual in $pdf"
fi
