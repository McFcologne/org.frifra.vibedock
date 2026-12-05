# Building and testing the server

The commands run in the folder `vibedock-server/`.

## Build locally

Use Java 27 or newer and Maven 3.6.3 or newer:

```sh
mvn verify
ADMIN_PASSWORD='YOUR-OWN-PASSWORD' java -jar target/vibedock-server.jar
```

Direct Java execution binds administration to `127.0.0.1` by default and the public port to all interfaces. Settings are stored under `./data`. Docker also uses Java 27. Spring Boot 4.1.2 is pinned (Jackson 3.1.4); the JSON compatibility settings retain omitted primitive defaults in older settings and device requests. See [dependency upgrades](../../vibedock-server/DEPENDENCIES.md).

**Emoji graphics.** The JAR does not contain the Twemoji graphics. Started from the repository (its root or `vibedock-server`), the server finds `third-party/twemoji/svg` by itself. To run the JAR elsewhere, copy the folder `third-party/twemoji` next to it as `twemoji` (the server looks for `twemoji/svg` in its working directory), or set `EMOJI_DIR` to the `svg` folder; an explicitly set `EMOJI_DIR` always wins. The start log names the folder in use (`emoji set …`), or says that it is missing. Keep `LICENSE-GRAPHICS` and `README.md` with the graphics.

## Automated regression checks

Run `./scripts/verify.sh` from the server folder to run Maven verification, the license-inventory test, and the Chromium browser suite. Java 27+, Maven, Node.js 22+ and npm are required. Set `MVN_BIN` to an absolute Maven executable if it is not on the path. The first run installs the pinned browser-test dependencies and Chromium. On Linux, `./scripts/verify.sh --with-deps` also installs the browser's system libraries.

Browser tests start a fresh, loopback-only server for every test with temporary settings, a synthetic device, dummy authentication and polling disabled. They never reuse the review or production server, never sign into a provider and never pair or flash physical hardware. Temporary state and server processes are removed afterwards. Build `target/vibedock-server.jar` first if running `npm --prefix e2e test` alone.

The browser suite covers create-panel triggers and cancellation, adding and renaming sources, conditional save actions, saving designs right away, device overrides/inheritance, saving before switching targets, orientation, photo upload and slideshows, support files, footer/license navigation, and eight pages at desktop/mobile widths in light/dark modes. Layout checks cover overflow, footer placement, overview alignment and Appearance below Preview. These are structural layout checks, not pixel-by-pixel screenshot baselines. Existing Java renderer tests cover the display output and its themes. Playwright retains screenshots, browser traces and isolated-server logs on failures; open `e2e/playwright-report/index.html` for diagnostics.

The GitHub Actions workflow runs the same checks on pushes and pull requests. It does not deploy, pair devices, flash firmware or use provider credentials.

## Validation and remaining deployment checks

`mvn verify` runs the Java test suite, including the renderer with the bundled Twemoji graphics (`ThemesImageTest` draws every scheme into `target/themes.png`; `VIBEDOCK_TWEMOJI` names another SVG folder for the tests, `VIBEDOCK_THEMES_IMAGE=../docs/manual/themes.png` updates the picture of the README and the manual), all layouts, the device protocol including force refresh, data source export/import, provider mappings including Gemini, generated license information and administration access rules. The combined [automated regression checks](#automated-regression-checks) also run the license-inventory test and Chromium browser tests. The server runs in Docker on a Synology NAS with paired devices and real Codex, Claude and Grok accounts. The notes below describe the earlier validation stages.

The Maven build and 24 focused Java tests ran on the Mac in the first stage. Earlier implementation stages also tested sign-in flows against the JAR using local client simulators; those process and access tests remain in the suite. Coverage includes quota mapping, missing data, IP/CIDR rules, login, CSRF, port separation, persistence, independent provider failures, rate-limit cooldowns, and HTTP delivery to a local device simulator. The generated legacy frame was also checked with the original VibeDock parser outside hardware.

The new registry, approval across restarts, IP changes, invalid keys, revoked clients, PNG/RGB565 pixel equality, and authenticated image delivery were checked. Four additional HTTP tests against the JAR cover registration, approval, preview, changed receiving port, and revocation using local simulators.

Docker was unavailable during the original validation. Subsequent base-image metadata checks succeeded with a corrected CLI PATH; user-provided container logs reached the missing-`ADMIN_PASSWORD` startup check. At that stage end-to-end Docker operation, real provider sign-in and physical displays were not yet validated. After changing the administration port to 10001, all eight access tests passed. Compose configuration validation also passed with the fixed container name.

[status-preview-example.png](../../vibedock-server/status-preview-example.png) shows unconfigured providers, the default emoji and a synthetic IP. It is not an actual device or usage state. See [VALIDATION.md](../reference/VALIDATION.md) for detailed evidence.
