# VibeDock release notes

The release workflows publish the section of the tagged version above the list of commits that GitHub generates: `## Server 0.6.1` for the tag `server-v0.6.1`, `## Client 0.6.2` for `client-v0.6.2` (up to 0.5.1, one section `## 0.5.1` for the common tag `v0.5.1` or `0.5.1`).

## Server 0.10.1

### Build and dependency updates

- **Spring Boot is updated to 4.2.1.**
- **Build plugins are updated:** git-commit-id-maven-plugin 10.1.1.

## Server 0.10.0

### Build and dependency updates

- **Alpine is updated to 3.25** for the Docker build and document stages.
- **Build plugins are updated:** git-commit-id-maven-plugin 10.0.2 and Maven License Plugin 2.10.1.

## Server 0.9.1

### Documentation

- **The manual's table-of-contents heading-number column is wider**, so three-digit section numbers no longer get
  clipped.

### Bug Fixes

- **The web display now also pauses while off-screen**, not only while its browser tab is hidden. Covers a display
  embedded in a dashboard, or scrolled out of view while the tab stays active.

## Server 0.9.0

Adds a Developer mode for local development, plus two bug fixes.

### Developer Mode

- **A Settings "Developer mode" can mirror another already-running instance's usage data as additional, read-only
  sources.** Useful for local development: point it at an instance's address (e.g. `http://localhost:10002`, Docker's
  own port) and its sources appear everywhere alongside your own — Data sources, Overview, Display — clearly marked
  "Remote", under the remote's own account ids. Your own sources keep signing in and polling exactly as before; this
  avoids two processes racing the same sign-in's refresh token.
- Developer mode's mirrored sources have their own "made-up usage" toggle, so they can be tried out without the
  remote instance actually needing real provider data of its own.

### Bug Fixes

- **Removing a data source that a design still shows now survives a restart.** Such a removal looked, to the
  startup repair for an interrupted id migration, exactly like one lost by that interruption, so it restored the
  whole account list from a backup and undid the removal. The repair now skips ids the user removed on purpose.

### Monitoring

- **The usage Flux query is sorted by time.** `group(columns: ["_field"])` after the join did not guarantee rows came
  back time-ordered, so Grafana drew line segments in response order instead of chronological order (a sawtooth with
  a spurious near-vertical double spike). Replace any earlier query with the generated one in *Settings → Monitoring*.
- **A quota point is re-affirmed once per heartbeat interval even when unchanged.** A quota was written only on
  change, so a source whose reading stayed constant longer than a chart's time range had no point in it at all,
  indistinguishable from missing data.

## Server 0.8.3

### Documentation

- **The manual screenshots were refreshed.** The documentation now reflects the current administration pages, themes, displays, device cases and device screens.

## Server 0.8.2

Security hardening, no behavior change for existing setups.

### Security

- **Pairing targets are restricted to private network addresses.** The administration already required an IP literal;
  it now also rejects public addresses (and the IPv4 link-local/metadata range), closing a path where a pairing
  request could be aimed outside the local network.
- **The support-file redactor's e-mail and hostname patterns no longer risk pathological run time** on crafted input.
- **The SVG theme-icon `transform` attribute validator no longer risks pathological run time** on crafted input.

## Server 0.8.1

Influx quota series now contain real quota observations only. Update the server image; the existing Influx target and
credentials stay unchanged. Replace any earlier Grafana query with the generated query in *Settings → Monitoring*.

### Monitoring

- **Quota events and sign-in heartbeats are separate.** `vibedock_usage` writes a quota point only when a quota changes;
  the new `vibedock_source_heartbeat` writes only the sign-in state on the configured heartbeat. Charts no longer get
  periodic duplicate quota values.
- **The source id is the only series identity.** `source` remains the sole tag of quota points. Type and display name
  are fields on the heartbeat, so renaming a source cannot start another quota curve. The Monitoring tab supplies a
  ready-to-paste Flux query that groups by id and uses the current name only for the legend.

## Server 0.6.0

The server no longer ships the display firmware: it downloads it from the client releases (tag `client-vX.Y.Z`, see
*Client 0.6.0*), checks every file and offers it as before, over USB from the browser and over Wi-Fi. Server and
firmware now have releases of their own, so a firmware fix no longer needs a new server image and the image builds much
faster. Update the server image; a short while after its start it fetches the firmware (*Devices → Firmware*, *Check
now* asks right away). A server without network access gets its firmware by upload. Firmware 0.6.0 speaks the same
protocol as before; the displays keep working with the firmware they run.

### Firmware

- **Firmware comes from releases.** Once after it starts and then every day the server fetches the newest firmware from the GitHub releases of the sources in `firmware-sources.yaml` (the official source, `McFcologne/org.frifra.vibedock` with tags `client-v…`, needs no file; further repositories for alternative firmware can be added, in order of priority), checks every file against the SHA-256 and size of the release's `index.json` and the identity of the app, and keeps the newest two versions per source in the data directory. Firmware of a source that is not `trusted: true` is for USB flashing only, never for updates over Wi-Fi. `FIRMWARE_SYNC=false` turns the downloads off. The Docker image carries no firmware any more.
- **Firmware sources in the administration.** *Devices → Firmware* lists the sources with their newest downloaded version, trust and the result of the last check, offers *Check now* and holds a downloaded version for a board until the newest applies again. A check no longer holds up the displays' pulls while it waits for the network.
- **Request firmware for a new board.** The firmware page has a short form: product page, retailer link, a photo and what the board reports over USB (read in the browser). It produces a package with a JSON report and the photo, to pass on for a build.
- **Own builds are recognised and never get another board's firmware:** a display that reports a board ID this server does not know (a firmware built for an own board) keeps that ID (*Own build: <id>*) instead of counting as a VibeTV M1, and is never offered firmware, so it cannot receive the M1 image over Wi-Fi. Screen sizes between 64 and 480 pixels per side that a display reports are accepted as its display type; the design editor offers them.
- **An own build that reports 200x200 is no longer taken for the e-paper.** Only the e-paper board keeps the black-and-white 200x200 type; any other board with that size gets a colour display of its own.
- **E-paper board marked as tested:** the Waveshare ESP32-S3-ePaper-1.54 (V2) runs on the real board; the *untested board* note on its device card is gone. Contrast thresholds and ghosting are still being tuned.
- **Use the released firmware** is the new name of *Use the built-in firmware* on the firmware page: it removes an upload, and the newest downloaded firmware applies again.
- **Firmware page follows the check.** *Check now* no longer needs a manual reload: the page shows that the check runs and displays the result by itself when it is over, also for a check started by the daily schedule or by another window.

### Releases

- **Server and firmware are released separately.** The server has its own tags (`server-vX.Y.Z`) and releases with the JAR and the Docker image; the firmware keeps its `client-v` releases. The *Latest* label on GitHub stays with the server. Until the first `server-v` tag existed, the plain tags (`v0.5.1`) gave the server's version. See `RELEASING.md`.

## Server 0.6.1

Updating many displays at once is gentler, firmware sources are edited on the page, and measured values are kept for 90 days and can be paged through. Update the server image. The measured values of earlier versions (`metrics.jsonl` per display) are split into day files at the first access; going back to an older server afterwards no longer shows them. Displays need no update.

### Updates

- **Updates of many displays run two at a time.** Updating many displays no longer sends every display to download at once: the server offers the update to two displays, and to the next one when a display has restarted, has reported a failure or has not fetched it within 150 seconds. Before, several VibeTV M1 downloaded together, one gave up (`download interrupted`) and then ignored every further offer until its next start.

### Firmware

- **Firmware sources are edited on the page.** *Devices → Firmware* shows every source as a card (repository as a link, trust, newest version, last check) instead of a table, and adds, switches off, removes and trusts sources without editing `firmware-sources.yaml` by hand. A new source is for USB only until it is trusted after a confirmation; the official source cannot be removed.

### Metrics and logs

- **Metrics are kept for 90 days and can be paged.** Measured values are stored per day. The metrics page still shows up to 30 days at a time and pages back with *Older* and *Newer*.
- **Retention is adjustable.** *Settings → Retention* sets the days for metrics and for the logs read from displays (by age, at most 200 per display; before, the last 10). Default 90 days. The server log and the access log are kept 90 days as well (`LOG_MAX_DAYS`, at most 1 GB).
- **Excel export.** The metrics page has an *Export* menu with CSV and Excel (.xlsx): one sheet per display with real dates and numbers, a filter and an *Info* sheet.

## Server 0.6.2

Displays keep their last reading when a sign-in is renewed, the battery voltage is smoothed on the metrics page, and a display that measures its battery can show a percentage learned from its own measurements (experimental, off by default). Update the server image; nothing has to be changed. The battery level stays off until it is switched on per display on its card.

### Sources and displays

- **A renewed sign-in no longer shows every source as "not ready".** When the sign-in file of one source changed (a renewed token), the displays showed all sources as *not ready* with empty bars until the next full minute. Now only that source waits, and the server asks it again within seconds. The log says `Sign-in of … changed; collecting at once`.
- **The displays keep the last reading for 30 minutes.** While a source waits, is unavailable or the provider answers with an error, the displays keep showing its last reading (with its original time) for up to 30 minutes instead of "not ready" or an error. A lost sign-in, a rate limit and a paused source are shown at once; the administration and the support file always show the real state.
- **Split bands line up.** The two half-width windows of a split band now sit next to each other, and their outer edges line up with the full-width window. Windows with rounded corners (Windows 11, macOS) keep a 2 px joint.

### Metrics and battery

- **Smoothed battery voltage.** The metrics page draws a smoothed line next to the measured battery voltage, and the CSV and Excel exports gain the columns `battery_smoothed_mV`, `battery_slope_mV_per_h` and `battery_phase` (`flat` or `decline_candidate`, never "charging"). The stored values do not change.
- **Battery level learned by the server (experimental, off by default).** Displays that measure their battery have the switch *Battery level (learned)* on their card. The server learns a percentage from the display's own measurements: only a discharge that reaches the limit range or ends in a failure counts, a rising voltage is never taken for charging, and nothing is taken from other displays. Until the first confirmed discharge the card says *Learning*; a display that goes silent in the limit range shows 0 % after 15 minutes. See `docs/design/battery-learning.md`.

## Server 0.7.0

The administration has a redesigned portal shared with PlcDock, speaks German and English, the Settings page is split into tabs with icons, the administrator sets a new password without the old one, and the manual has a new HTML-based design. Settings gained an InfluxDB v2 usage report, pairing over USB keeps a display's saved Wi-Fi network, and saving provider credentials no longer disturbs other providers. Displays on their battery pull less often. Update the server image; the Wi-Fi pairing change also needs this release's firmware on the display.

### Administration

- **Shared design with PlcDock.** The administration gets a redesigned portal: Space Grotesk/Inter/JetBrains Mono fonts (also used by the manual), a dot-raster background, a dark header with the product's accent-to-highlight line and motif, cards with an icon tile each, and a redesigned login and footer. VibeDock and PlcDock now share one design (`docs/DESIGN.md`); only the accent colour, highlight colour, header motif and product name/icon differ between them.
- **German and English.** A DE/EN button in the header switches the administration language; the choice is kept in the browser. The main pages are translated, long firmware and troubleshooting texts stay English for now.
- **Icons and finer tabs.** The top menu and the Settings tabs have small icons, the active tab has a thinner line, and the name in the header carries the brand colour. The order buttons of the read-only API access are aligned.
- **Settings are grouped into tabs.** The long Settings page has the tabs Network, Access, Display and Data. Links such as `#sign-in` or `#image-colors` open the right tab, and a message after saving stays on the tab that was saved.
- **Access: new password without the old one.** The signed-in administrator sets a new password directly, as in PlcDock; the sign-in card and the read-only API access card sit next to each other.

- **README and project documents inside the administration.** The footer link *README* opens the README in the administration instead of GitHub, and the documents it links (server and client README, protocol, providers, validation, `AGENTS.md`, `RELEASING.md`, the change log, licenses and the manual's text) open there as well, with their pictures. Only files that are not part of the image (source folders, firmware code) still go to GitHub. The documents come from the Git context of the image build, independent of `MANUAL=skip`; a build without that context keeps the GitHub link. The page renders Markdown with the bundled marked library (MIT).
- **The PDF manual has a new design.** A cover shows the three kinds of display (LCD, e-paper, web display) with the pictures the demo installation really sends, chapter pages carry the table of contents of their sections, and the fonts are Space Grotesk, Inter and JetBrains Mono (SIL Open Font License, listed in the licenses). The layout is in `docs/manual/style-html`, made by pandoc 3 and Chromium; the earlier XeLaTeX design is gone. The PDF opens with the file name `vibedock-manual-<version>.pdf`, with `-snapshot` instead of `-dirty` for uncommitted changes.

### Sources and monitoring

- **Settings → Monitoring** reports the usage of every connected source to InfluxDB v2, like PlcDock does for its PLCs: a point whenever a reading changes and one per heartbeat (five minutes by default) when it does not, so Influx draws clean curves without counting anything in VibeDock. A source is tagged with its id, so a rename keeps the series; suspended sources are left out. Measurement `vibedock_usage`, tags `source`, `type` and `name`, fields `five_hour_percent`, `week_percent`, `status`, `period` and `changed`. URL, organization, bucket, token and the heartbeat are set in the administration; the token is kept in `influx.json` of the data directory, and **Write now** reports every source once to try the settings out.
- **Saving provider credentials no longer disturbs other providers.** Saving credentials or completing a browser sign-in used to clear every quota reading and restart every provider's poll. Only the source whose effective credentials actually changed is refreshed now; the other providers keep their current values and polling schedule.

### Pairing

- **Pairing keeps the Wi-Fi of a display that already has one.** Pairing over USB marks the network the display is set up for, offers it even when no scan found it and preselects it. Its password stays on the display: the password field can be left empty, so moving a display to another server changes only the server. A typed password replaces the saved one. Needs the firmware of this release on the display; with older firmware the password is asked for as before.

### Displays

- **Displays on their battery pull less often.** A display with battery power saving that runs on its battery now waits at least five minutes between pulls (before: as often as its picture can change, usually every minute). A change of the design reaches it with the next pull, within five minutes.
- **Turns from unknown boards.** The server no longer ignores turns from boards it does not know: they get the orientation header and may be turned by the circle gesture or the pad key.
- **Can it play Doom?** The device card of the Raspberry Pi Pico 2 W with the Pico-LCD-1.3 has a small "can it play doom?" link. Its dialog says where the game data comes from and what is packed. On download the server fetches the shareware `DOOM1.WAD` itself (SHA-1 checked), converts it and appends it to the Doom program, so no game data is part of the repository, the image or a release.
- **Device card and design preview match the Pico-LCD-1.3 board.** The Raspberry Pi Pico 2 W with Waveshare Pico-LCD-1.3 is drawn in a case like the real board: blue PCB, joystick above the screen, the four keys below (measured on a photo of the board). The case turns with the board and follows the turn animation; no behaviour change, only the preview.

## Server 0.8.0

The learned battery level gets a weighted curve, a confidence and a reset.

### Battery

- **Learned battery level: weighted curve, confidence and a reset.** The learned percentage now comes from the
  weighted mean of a display's last four confirmed discharges (newest counts most), not only its latest one. A
  confidence (low, medium, high) is shown next to the percentage with how many discharges it rests on; "learning"
  and "established" replace the earlier always-on single curve. An administrator can reset a display's learning
  (a cut-off time, nothing measured is deleted), and the device's metrics page shades the discharges the current
  curve rests on over its voltage chart. Once established and current, the display's own image uses this
  percentage instead of the firmware's step of 20 %.

## Client 0.7.0

The Waveshare ESP32-S3-ePaper-1.54 now sleeps between pulls on its battery, which takes it to about 24 hours on one charge (measured on the real board with a pull every five minutes, starting from a cell that was not quite full; see docs/design/epaper-battery-measurements.md), and gets a PWR hold gesture and a theme key. Pairing over USB also keeps a display's saved Wi-Fi network. Updating is recommended for e-paper displays on a battery and for re-pairing a display; the others can stay on 0.6.3.

### E-paper display

- **Sleeps between pulls on its battery.** With battery power saving on, the display stops its radio and processor until the next pull (light sleep, the picture stays) when the server allows it. It never sleeps on USB or while charging, during the first minute and a half after a start, or while an update or a log is waiting. A pull requested in the administration (and *Restart display*) waits for the next wake, at most five minutes. The display log records every sleep and wake.
- **PWR hold switches the display off.** Holding PWR for about a second wakes the display from its sleep, or switches it off (the picture stays with an *OFF* mark in the middle); a short touch does neither.
- **BOOT shows the next theme.** The BOOT key advances to the next colour scheme of the server.

### Other boards

- **Raspberry Pi Pico 2 W with Waveshare Pico-LCD-1.3 (prepared).** New board `rpi-pico2w-lcd-13` (RP2350, 1.3" ST7789 240 x 240), installed by copying `firmware.uf2` onto the board in BOOTSEL mode. Not run on hardware yet; no updates over Wi-Fi, no battery.
- **Keys and joystick** of that board work like the swipes of the touch boards: A redraws the picture, B steps the brightness, X switches the colour scheme, Y turns the picture, the joystick changes scheme and brightness, pressing it shows version, address and server.

### Pairing

- **Keeps the Wi-Fi it is already set up for.** Pairing over USB preselects the saved network and accepts an empty password to keep it; only a typed password changes it, so moving a display to another server changes just the server. Older firmware still asks for the password every time.

## Client 0.6.3

Fixes the battery icon of a display whose cell sags below 3.0 V: it showed three dots right before it went dark and now shows the empty icon. Updating is recommended for displays on a battery; the others can stay on 0.6.2.

### Battery

- **An empty battery no longer shows as "unknown".** A cell that sags below 3.0 V (empty, or loaded by the radio) was reported without a level, so the display drew three dots in the battery icon right before it went dark. Readings from 2.5 to 3.0 V now count as 0 % and show the empty icon; only readings outside that range (no cell, open input) stay unknown.

## Client 0.6.2

Fixes a display that ignored every further update after one failed download. Updating the displays is recommended for those that failed to update before; the others can stay on 0.6.1.

### Firmware

- **A failed update over Wi-Fi no longer blocks the next one.** A display that failed to download an update ignored every further offer of that version until its next start, so *Update* did nothing until it was unplugged. It now tries again when the offer comes more than a minute after the failure.

## Client 0.6.1

Same firmware functionality as 0.6.0: the release rebuilds the images with the version 0.6.1 and records the Waveshare ESP32-S3-ePaper-1.54 (V2) as run on the real board (`hardware: tested` in `index.json`). Updating the displays is optional.

### Firmware

- **E-paper board marked as tested.** The release manifest no longer calls the Waveshare e-paper 1.54 *prepared*.

## Client 0.6.0

The first firmware release of its own: a tag `client-vX.Y.Z` builds the firmware of every board and publishes it with an
`index.json` that a server uses to download and check it. The firmware speaks the same protocol as 0.5.x. Update the
displays over Wi-Fi from the administration (the server offers the firmware once it has downloaded this release); the
e-paper board gets the battery changes below.

### Displays

- **The Waveshare e-paper 1.54 gets the Battery power saving switch** on its device card (Wi-Fi modem sleep and 80 MHz while it runs on its battery). It has no backlight, so nothing is dimmed, and the status page no longer says "backlight dimmed" for it.
- **Battery power saving: the main loop sleeps** (10 ms per round, 40 ms while the backlight is dimmed), so the processor idles between the ticks instead of running without a pause. Touch is still read every 20 ms and wakes the display as before. Measured on batteries of 150 mAh, runs lasted 1.5 to 5.8 hours before this change; compare after installing it.
- **Battery power saving: pulls at most once a minute.** While saving power, neither the poll interval nor a wait announced by the server is shorter than 60 s, which saves a Wi-Fi/TLS session every half minute. A display that has to change at once is still reached by the server's immediate pull request.

### Build and releases

- **The firmware has its own releases.** A tag `client-vX.Y.Z` builds the firmware of every board and publishes it as a release with `index.json` (client version, protocol version, SHA-256 and size of every file), independent of the server's releases. The firmware version follows the client tags.
- **Every firmware build writes a manifest.** manifest.json beside firmware.bin and flash.bin says what the build is (board, chip, display, capabilities, how it was built) and holds the SHA-256 of both images and its own checksum. It is made from the custom_* keys of the environment in platformio.ini by manifest.py, the files of every client release carry it, and manifest.py --to-ini turns one back into an environment.

## 0.5.1

Support for the black-and-white e-paper board Waveshare ESP32-S3-ePaper-1.54 (first tests on hardware are running;
thresholds and refresh are still being tuned), a metrics window on the device cards, a switch that hides weather and mood so that small displays have room
for two full bands, and a fix for windows that were drawn empty for a moment. Update the server image first; the
board needs the firmware of this release (install it over USB), all other displays keep their firmware.

### Displays and images

- **Waveshare ESP32-S3-ePaper-1.54 (V2):** a black-and-white e-paper board with a battery connector (200 × 200, no touch). The server sends the picture in greyscale with raised contrast, dark designs and large dark areas shown light (the preview shows the same); the firmware turns it into black and white and refreshes the panel only when the picture changes (partial refresh, a full one every twelve and after big changes); it measures the battery voltage. First tests on hardware are running; thresholds and refresh are still being tuned.
- **Windows no longer drawn empty for a moment:** a reading counts as stale only after one interval plus three minutes (was 90 s). A poll that came a little late (slot rounding plus a slow collection) used to leave empty windows without bars until the new reading arrived seconds later.

### Administration

- **Weather and mood can be hidden:** the *Weather & mood* band of a design has a switch *Show weather, update time and mood*. Without it the band shrinks to the row of the device IP (22 px instead of 56 px) and the usage bands get the room, so a small display such as the 200 × 200 e-paper board shows two full bands instead of one. The row shows the time of the last update right-aligned when it fits beside the IP, so an e-paper display shows at a glance whether it is still being updated.
- **Metrics window on the device cards:** a *Metrics* button left of *Edit design* opens the memory, Wi-Fi and battery charts of the display in a window, for the last 6 hours (or the last day when there are few samples), with a link to the full metrics page.
- **Offline gaps in the charts:** where no sample arrived for more than 15 minutes, also up to now, the charts show a light grey area marked *Offline*.
- **Scrollable sample table:** the table on the metrics page keeps its header and scrolls instead of growing with the samples.
- **Turned device case no longer overlaps the card text:** a case that is not square (the e-paper board) takes the room of its turned shape in the card.

## 0.5.0

The displays now report what they measure, and the administration shows it as curves and a table. Several displays no
longer pull in the same second, the status page of a display loads its picture straight from the server, and the
VibeTV Classic shows its status page completely. Update the server image first; everything below except the measured
values, the status page picture, the complete status page and the faster retry works with the firmware displays
already run. Those four need the new firmware: update the displays over Wi-Fi from the administration. The status
page of a display shows its picture after its first pull following the update.

### Administration

- **Measured values of the displays:** displays send memory, Wi-Fi signal, picture time, battery voltage and how long the backlight was dimmed with every pull in one short header (`X-VibeDock-Metrics`, `CLIENT-PROTOCOL.md` 3i). The server keeps one sample every 5 minutes for 30 days. *Logs → Metrics* shows memory, Wi-Fi and battery curves and a table, the key figures of a log include the samples in its time, the support file has them as `samples`, and `/admin/metrics.csv` exports them as CSV (filter by display and period). Needs firmware 0.5.0.
- **Battery simulation in the design preview:** a checkbox with a level (unknown, 100, 60, 20, 10 %) shows the battery icon in the preview of the design page, to see how it looks in a theme. Nothing is saved.

### Displays and images

- **Displays no longer pull in the same second:** with several displays the announced time to the next pull gets up to 10 s on top, in fixed steps with a random order that is drawn anew every round (`CLIENT-PROTOCOL.md` 3h). Not for `pending` answers, slideshows, single displays or intervals under 20 s.
- **Picture on the display's status page straight from the server:** the display no longer fetches and relays the picture for its page (`/image.bmp` is gone, which saves memory and time on the VibeTV Classic). The server announces a token with every pull, the page loads `/api/v1/clients/<id>/preview.png?t=<token>` from the server, tries the second server address when the first does not load, and offers *Retry* (`CLIENT-PROTOCOL.md` 3j). The picture appears after the display's first pull following the update.
- **Device status page complete on the VibeTV Classic:** the page is sent in slices of 256 bytes and built piece by piece in one buffer. When the Wi-Fi took only part of a write, the page used to break off or show the chunk sizes as text. A new row shows the free memory and the largest free block.
- **Battery icon in the colour of the title text:** on a display that runs on its battery, the icon at the top right is drawn in the colour of the window title (or heading) instead of the body text or the window controls, so it reads like part of the title bar in every theme.
- **Faster retry when the server does not answer:** over plain http a display waits 3 s instead of 5 s for the answer to a pull before it retries (the log shows `read Timeout, TCP ... works, no HTTP answer` on a weak connection). https is unchanged.

### Development

- **Checks run once per change:** the checks run for pull requests and for pushes to `main` and `release/**` only, so a push to a branch with an open pull request no longer starts them twice, and a new push to a pull request cancels its running check.

## 0.4.2

Fixes for signing in to the administration after hours and for two themes whose small colour accents got lost on the
display. Update the server image; the firmware is unchanged. Browsers get the new cookies with their next sign-in.

### Administration

- **Stay signed in after hours:** when the persistent cookie signs you in, it is sent to the browser again once per
  session. A cookie that an earlier version stored as `SameSite=Strict` (not sent by some in-app browsers when a tab is
  restored, so the sign-in page appeared although you were signed in) is replaced by the current one at the next visit
  instead of after the next hourly renewal.
- **Sign-in page left open:** a sign-in form that stays open until its session has expired, or until the server
  restarted, no longer ends on a 403 page. The sign-in page opens again with its hint. Pages also no longer get
  `;jsessionid=…` appended to their links, which made the stylesheet fail (an unformatted page) and "Back to the
  administration" end on a 400 page.
- **Sign-in problems explained in the server log:** a request rejected by the CSRF check is now logged as a warning
  with the reason (missing or wrong token), the cookie names that arrived, whether the session was known and a few
  request headers, never their values. It helps to find out why the sign-in form ends on a 403 page in some browsers.

### Displays and images

- **macOS theme keeps its window buttons:** the red, yellow and green window buttons are protected colours in the
  palette reduction, so they no longer disappear or turn into a neighbouring shade at 16 to 128 colors.
- **Bauhaus keeps its ochre dot:** the highlight dot is a protected colour in the palette reduction, so it no longer
  turns into the yellow of a neighbouring icon at 16 to 128 colors.

## 0.4.1

Fixes for sign-in from other apps and for displays on networks without internet. Update the server image first. The
firmware change needs the new firmware on the display: update it over Wi-Fi from the administration.

### Administration

- **Sign-in from links and shortcuts:** the session and "Stay signed in" cookies are now `SameSite=Lax` instead of
  `Strict`. Opening the administration from another app (for example in mobile Edge) no longer drops the cookies,
  shows the sign-in page although you are signed in, and ends on a 403 page after signing in. Cross-site form posts
  stay blocked. Browsers get the new cookies with their next sign-in.

### Displays and images

- **Clearer transfer log:** a partial update that is sent with a palette also names the full palette image and the
  saving against it (`palette full=14410 bytes, saved against it=… (98.8%)`). The saving against the raw RGB565
  image, which counts the palette and the partial update together, stays as before.
- **Fewer external detours while the server answers slowly (firmware):** when the server accepts the connection but
  the HTTP answer is missing, the display retries the same address and tries the next one (the external HTTPS address)
  only after six such failures in a row, instead of at every failure. In a network without internet that detour cannot
  succeed, and each failed TLS attempt used up memory on the VibeTV Classic. The external address is still tried at
  once when the first address does not accept a connection at all.

## 0.4.0

Themes become portable packages you can edit, export and import, the gallery grows to 45 built-in themes, and
hardware displays receive much smaller images. Update the server image first; everything below works with the
firmware displays already run, except the indexed image bodies, which need this firmware (update the displays over
Wi-Fi from the administration; displays on older firmware keep receiving RGB565 as before). Existing designs keep
their themes, emoticon and *None* choices.

### Themes

- **Theme packages:** every built-in theme loads its manifest, palette, font and drawing recipe from a
  self-contained package directory, with the appearance pixel-identical to the former renderer (checked over 1,750
  panel, layout, data and browser-scale combinations). The `.vibetheme` archive carries theme and icon IDs, renderer
  requirements, package-relative files and SHA-256 checks; a bounded reader, JSON Schema and an example are included.
  Themes are now an ordered catalog of immutable definitions keyed by their existing IDs, so theme order, disabled
  selections and design files stay compatible.
- **Import and export:** share compact ZIP `.vibetheme` packages, optionally with a coding-agent guide and the format
  schemas. The administration validates, installs, updates or copies themes without a restart; a selected design
  resolves the latest package on its next image. Built-ins stay protected, and themes or fixed icons in use cannot be
  removed. An invalid import leaves the catalog intact, and missing packages keep their saved references with a
  temporary fallback. Exports omit unreferenced graphics but keep declared icons and license notices.
- **Theme editor:** palette, font, style, decoration and package-icon controls, with previews rendered as the device
  renders them for different panel sizes. Customise a built-in as an independent copy, save versioned updates of an
  installed theme, or export an unsaved draft. Concurrent updates are rejected without losing the page-local draft.
  Design controls come first; sharing metadata and drawing operations are collapsed. Unsaved drafts can be discarded
  and a built-in appearance restored, without touching the installed theme until *Save*.
- **Editable window paints:** Classic Mac, Classic Windows, Windows 11 and macOS expose surface, title bar, title
  text, borders and profile-specific shadow and corner settings. These window recipes use renderer version 2;
  version 1 imports keep their look, and older readers reject version 2 instead of ignoring it.
- **Compact theme gallery:** five columns, a selection marker, an edit pencil and an accessible menu for the package
  actions replace the stacked buttons. Availability per instance and the protection of themes in use stay intact.
- **Theme icons:** the design editor keeps the emoticon or *None* choice, follows a theme's default icon, or keeps a
  fixed icon from the theme catalog. Every theme has an original vector default, the earlier illustrations remain
  available. The first opt-in over an existing configuration creates a private rollback snapshot; a missing fixed icon
  falls back to the stored emoticon. Selected emoticons always show the bundled Twemoji images, also after a reload.
- **Ten more themes:** Windows XP, Windows 7, DOS, Nuclear, Halloween, Christmas, Winter, Cyberpunk, Orbital and
  Oscilloscope bring the gallery to 45 built-ins, each with an original, attributed SVG default icon and an editable
  recipe. The original 35 appearances stay unchanged.
- **Icon artwork:** uploaded SVGs stay vectors and are cleaned on upload (the editor reports what was removed and
  accepts literal presentation styles and `currentColor`; XML entities are rejected). An optional uniform color
  applies to SVG icons, and single-color PNGs with transparency can get a main color; *Reset* restores the source of
  the editing session, and saved packages contain the colored SVG.
- **Credits:** creators and licenses are tracked per icon, a custom upload needs a creator, and packages and previews
  list the credits per asset. Twemoji notices stay only while its artwork is included. The editor asks for missing
  creators before save or export and can remember a contributor suggestion on the server across restarts, with
  confirmation per new icon and a *Forget* action.
- **Offline preview:** an export contains a script-free `preview.html` with a rendered snapshot and the package icons,
  branded with the VibeDock icon, for inspection after extraction.

### Displays and images

- **Automatic hardware palettes:** ordered width and height rules select 32, 64, 256 or full colors (by default 32
  up to 420×420 and 256 up to 640×640). One quality switch calibrates all themes across small displays and low,
  average and high quota reference states and allows one lower or at most one higher level. Theme base and window
  paints, bar contrast and weather and mood hues keep priority. Photos use up to 256 colors, and an invalid
  `image-colors.json` falls back to the defaults.
- **Only the colors in use are sent:** unused palette entries are removed losslessly at every limit. Full images and
  exact delta spans use the smallest index width, and compatible firmware streams them with one shared 512-byte
  palette. Legacy firmware keeps RGB565; web images keep every pixel and use smaller exact PNG palettes.
- **Substantial savings:** at 240×240 a full RGB565 image is 115,200 bytes; with 32 colors it is 36,066 bytes
  (68.7% less), with 16 colors 28,834 (75.0% less), with four colors 14,410 (87.5% less), including palettes
  (calculated body sizes, not radio measurements). A single 40×10 four-color patch is 160 bytes including checks.
  Updates transfer only changed spans when that is cheaper; unchanged images still answer with HTTP 304. The transfer
  log shows the raw size, the payload, the mode and the saving.
- **Cached analysis and live comparison:** image fingerprints reuse quality metrics and encoded frames; a changed icon
  or policy is recalculated. The live comparison in the administration shows all themes at their native pixel sizes
  with actual color counts, bytes, metrics and ↑/↓ indicators, references labelled apart from live data. The
  [image pipeline reference](https://github.com/McFcologne/org.frifra.vibedock/blob/main/docs/design/image-color-pipeline.md)
  describes algorithms, protection of semantic colors, calibration, packet layout and byte formulas; the
  [manual](https://github.com/McFcologne/org.frifra.vibedock/blob/main/docs/manual/MANUAL.md#much-smaller-full-images-and-partial-updates)
  explains the controls.
- **Explicit LCD footer colors:** a custom footer background survives the color reduction of the Handheld LCD; its
  four-shade look stays the default.
- **Old update errors go away:** a failed Wi-Fi update (for example *no answer within ten minutes* while the display
  was offline) stayed on its device card until the server restarted, also after new firmware came over USB. It now
  disappears with the first pull that reports another firmware.

## 0.3.3

Displays keep their pairing and an M1 recovers on its own when its memory runs low; the administration names why a
data source has no figures and shows the Wi-Fi of every display on the overview. Update the server image first: it
already protects every display from losing its pairing over a request cut off for lack of memory. Then update the
displays over Wi-Fi from the administration: every board gets the pairing protection and the fix for a missing Wi-Fi
name, the M1 also the restart on low memory and the smaller heap use of its log.

### Displays

- **Pairing kept on single rejections:** after a night of aborted transfers an M1 had so little memory left that it
  sent its request without a whole key, and on the server's 401 it removed its pairing. The server now answers a
  missing or cut-off key with 400, which every firmware ignores; firmware 0.3.3 on every board removes its pairing
  only after three 401 answers in an unbroken row (log *Server rejected the device key (401), 1 of 3*); any other
  answer, or none, starts the count again.
- **M1 restarts itself when memory runs low:** when three pulls in a row find no block of 6 kB left (a TLS connection
  needs 4.6 kB for its stack), the M1 restarts (*Restart: too little memory in one piece …*, start kind `low-memory`)
  instead of failing on. Between log events its log lines are no longer kept in memory but only in its file, also
  when the same event repeats; they took up to 7 kB of its heap.
- **M1 log after a broken-off handshake:** when a TLS connection broke off before the certificate was checked (for
  example *-0x7200* from an address that does not answer with TLS), the log line listed every certificate problem at
  once (*certificate expired, not yet valid, host name does not match, root from pairing does not match*). It now
  names only the error.
- **No network "null":** a display whose configuration holds no Wi-Fi name read it as the text *null* and tried to
  connect to a network of that name (*Network "null" was not found*); it now opens its setup instead.

### Administration

- **No more 404 when coming back:** the address of the administration port alone (for example a bookmark of
  `https://host:10001/`) now opens the overview; before it showed *There is no page at this address*. Other unknown
  administration pages still show the 404 page, which now leads to the overview by itself after 3 seconds.
- **Why a data source has no figures:** below the badge the overview and the data sources page name the reason of
  the last answer, for example *No Code Assist project; open the Gemini CLI once with this account* or *Sign in
  again under Manage (HTTP 401)*. The reason is shown in the administration only, never in the usage API.
- **Badges in one style:** source states read *Unavailable*, *Sign-in required*, *Rate limited*, *Provider error*
  and so on instead of the raw *unavailable*, *authentication required*. The route on the device card reads
  **LAN**, **External** or **Other**; the address of the last pull stays in its tooltip.
- **Overview:** the device list shows the Wi-Fi, signal and route of every display, as its card does, so a display
  with a weak signal stands out. The *Default display* box ends below its content and says how many displays use the
  default design.
- **Signal bars:** the device cards and the overview show the Wi-Fi signal with the four blue bars of the network list
  in USB pairing, next to the value in dBm.
- **USB pairing:** *Refresh networks* updates the network list instead of replacing it: new networks and signals
  come in, a network the scan missed stays below the others as *not found in the last scan*, and the chosen network
  stays chosen.
- **Display editor:** for a device design the coloured box no longer repeats the device name of the selection above;
  *Display* has its own line below the explanation. A link of the administration clicked right after an edit waits
  for the save; before, the edit was sent along only as the page closed, and could be lost when a save was already
  running.
- **Data source cards of one row are equally high:** a paused source (without the *Updates* line) no longer ends
  higher than its neighbour; *Manage* stays at the bottom of every card.
- **Troubleshooting:** long start reasons and firmware names wrap instead of pushing the buttons out of the table; on a
  phone every display is a block with labelled lines. *Read all over the network* above the table asks every display
  that can for its current log (as *Request current logs* in the support file card) and the table follows while the
  logs arrive.
- **Support file key:** shown in full length, it wraps instead of being cut off; the key field of *Open a support
  file* takes the free width.
- **Made-up Wi-Fi with DEMO_USAGE:** a display that has not reported its Wi-Fi shows *Demo Wi-Fi*, a signal between
  −45 and −85 dBm and the route LAN or External, so the overview and the device cards can be tried without real
  displays. Reported values always come first.

## 0.3.2

Wi-Fi updates of the M1 over the external address no longer stop with *Out of memory*. Update the server image; a
VibeTV M1 that pulls over HTTPS then needs this firmware once over USB, since its current firmware carries out the
update itself. In the LAN over HTTP, without TLS, the update over Wi-Fi should work with the old firmware too. The
other boards are not affected.

- **Wi-Fi update of the M1:** the update failed with *no space: Out of memory* when the heap had no 4 KB in one piece
  left after the TLS handshake. The display now keeps that block from before the download's connection and hands it to
  the updater. A failed download names its reason (for example the TLS error) instead of *download failed*. Needs the
  new firmware, installed once over USB.

## 0.3.1

Pinned certificates on every board, PSRAM on the ESP32-S3 boards and the Wi-Fi of each display on its device card.
The ESP32 boards now check the server certificate against its pin like the M1 and run the full chain check only
after a renewal. The S3 boards keep a copy of their picture in PSRAM and turn without loading it again. A display
goes back to its LAN address after a restart, and a phone with a web display shows the last image blurred while it
turns.

**Updating:** update the server image first, then update the displays over Wi-Fi from the administration. The new
firmware is needed for the pin check on the ESP32 boards and the pin after a renewed certificate, PSRAM and the
picture copy, the return to the LAN and the Wi-Fi name on the device card. The route on the device card, the
background TLS check of the server and the web display are server-side. Releases no longer carry Docker image files;
the image comes from ghcr.io or Docker Hub.

- **Pinned certificate on every board:** the ESP32 boards (Waveshare 1.54, 1.47, S3 1.69, C6 1.69, LilyGO, CYD, C3)
  now use the simple check the M1 already had: they compare the server certificate with its pin and run the full
  chain check only when that fails, for example after the certificate was renewed. Before, they checked the whole
  chain with every pull. The device log names the check after the status: *HTTP 200, TLS pinned* or *TLS full check*
  (M1: *TLS 1.3 pinned …* or *TLS 1.3 full check …*). Needs the new firmware.
- **Pin after a renewed certificate:** after a full check every board keeps the server's pin only when it matches the
  certificate it has just verified, otherwise that certificate (log line *Server pin differs from the verified
  certificate, pinned the verified one*), and the server no longer sends an older pin after a failed refresh. Before,
  a pin from before the renewal could make every pull fall back to the full check for up to ten minutes. Needs the new
  firmware and server.
- **No waiting for the server's own TLS check:** image answers after a display's full certificate check no longer
  wait for the server to check its external address. Where the server could not reach it (no route from the
  container to the reverse proxy, no NAT loopback), every pull of the ESP32 boards took the 5-second connect timeout;
  the check now runs in the background and a failure is retried after ten minutes. Server only.
- **Back to the LAN after a restart:** a display that last answered on its second (usually external) address tries
  the first one again once after each start, without an error message when it is not reachable. Before, it stayed on
  the external address until that failed. Needs the new firmware.
- **PSRAM on the ESP32-S3 boards:** the Waveshare 1.54, 1.47 and S3 1.69 and the LilyGO T-Display-S3 (all ESP32-S3R8
  with 8 MB octal PSRAM) now use it. The copy of the picture lives there, so these displays too turn their picture and
  apply a new colour correction without loading it again (before, the 1.54 logged *No memory for a copy of the
  picture*). Wi-Fi buffers and larger allocations move there as well, leaving more internal memory for TLS. Needs the
  new firmware.
- **Picture copy also without PSRAM:** a board that has no room for the copy while the first picture's TLS connection
  is open (the C6 1.69) tries again right after that pull and loads the picture once more to fill it.
- **Turning without a copy:** the patch that came with the turn was made for the old orientation; it is now dropped
  silently and the whole picture follows at once, instead of the log line *Image aborted: unsupported image or delta
  basis*.
- **Wi-Fi and route on the device card:** below the IP the card shows the Wi-Fi the display is in, its signal (in the
  warning colour below −75 dBm) and whether its last pull used the internal address (**LAN**) or the external one
  (**external**). The route works with every firmware; the Wi-Fi name needs the new firmware. The support file lists
  both; the Wi-Fi name is hidden together with the host names.
- **Turning a phone with a web display:** until the image in the new size has loaded, the page shows the last one
  stretched over the new area and blurred, instead of a picture in the old shape. Server only.
- **Releases without Docker image files:** a GitHub release now carries the server JAR and the firmware of every
  board only. The image is built and pushed straight to ghcr.io and Docker Hub as before (`<version>`, `latest` for a
  plain `x.y.z`, one tag for amd64 and arm64); for a machine without registry access `scripts/image.sh` or
  `docker save` makes the file. The files of earlier releases stay as they are.

## 0.3.0

About 99 % less data for displays, fifteen new themes and simpler USB pairing. The server sends only the changed
parts of a picture, after an aborted transfer only the rest, and tells displays when to fetch the next one. The
administration adds a gallery of all thirty-five themes, instance-wide theme availability and a shared Wi-Fi/USB
pairing dialog. Touch rotation and optional, experimental battery power saving extend the firmware.

**Updating:** update the server image first, then update the displays over Wi-Fi from the administration. The new
firmware is needed for delta transfers and their resume, scheduled image pulls, the circle gesture and turns without
a new picture, battery power saving and battery icon, and the Wi-Fi scan and power-cycle fixes. The themes, pairing
interface, data-source intervals and preview fixes are server-side. Older firmware remains supported with complete
pictures and its existing polling behaviour; it can be updated later. Battery power saving is off by default and
remains experimental; energy savings have not been measured.

- **About 99 % less data for displays:** the server still renders the complete picture, but a display with the new
  firmware receives only the parts that changed: usually a few hundred bytes to a few KB instead of 115,200 bytes
  (112.5 KiB) for a complete 240 × 240 picture. Measured on a Waveshare 1.54 with readings every minute: 20 KB
  instead of 1.84 MB in 20 minutes; the saving depends on how much of the picture changes. A complete picture is sent
  after a start, for photos, on a forced refresh, when the previous picture is unavailable or uncertain, or when a
  delta would not be smaller. The server log reports the complete and transferred sizes and the percentage saved.
  Older firmware and older servers keep using complete pictures.
- **Rest only after an abort:** a picture that breaks off on the way (weak Wi-Fi) keeps the rows already drawn; the
  next pull gets only the rest as a delta, and the half-loaded picture stays while each retry gets further. The
  server log shows `delta resumed`. Needs the new server and firmware.
- **Pull when the picture can change:** every answer tells the display when its picture can change next (the
  next update of the sources it shows, a reading turning stale, the next photo), and the display pulls then instead
  of every 30 s, so the unchanged answers in between are gone. Pending source updates get short retries. Waits are
  capped at ten minutes for displays the server has reached directly within the last day, and two minutes otherwise.
  The poll interval under *Settings* is now called *Fallback poll interval*: it applies to older firmware, failed
  pulls and answers without a schedule. Both delta transfers and scheduled pulls need the new server and firmware.
- **Update interval of the data sources:** *Data sources → Update interval* chooses between a fixed and a dynamic
  interval, with a shortest and a longest one (default dynamic, 1 to 10 minutes). Dynamic learns for every source
  how often its provider answers: each HTTP 429 adds a minute, an hour without one tries a minute less, and a 429 at
  that shorter interval waits two, then four hours before the next try. Before, a source halved its interval with
  every successful answer, so after a single 429 the next answer brought it back to one minute and it soon ran into
  the limit again. The card of each source shows its current interval, and the server log every change. Server only.
- **Theme gallery and instance availability:** Display shows all thirty-five themes with previews from the device
  renderer. Choose a theme for the default or a device override, or disable individual themes for new selections
  and swipe cycling across the instance. Existing designs keep their saved theme; at least one stays enabled.
  Availability is stored in `themes.json` in the data directory.
- **Ten new themes:** Mission Control, Departure Board, Nordic, Hi-Fi, Solarized, Pixel Quest, Bauhaus, E-Ink,
  Industrial and Porcelain. All use the existing band layouts and display sizes. Update the server image;
  no firmware update is needed.
- **Five developer themes:** GitHub Dark, VS Code, Terminal, Git Diff and Debugger, with code-style headings,
  reset lines and bars. Their mood emoji sits slightly higher. Server-rendered; no firmware update is needed.
- **Clearer emoji contours:** Handheld LCD outlines icons in dark green; Blueprint adds a light contour and keeps
  eyes and mouths dark enough to read. Icon sizes and positions stay unchanged, including scaled web displays.
- **Pair over USB from the device list:** *Devices → Pair device* switches between **Wi-Fi** (IP and code) and
  **USB**, remembered per browser. USB is the same form as *Firmware → Only pair*, without the detour to the firmware
  page.
- **Choosing a display over USB:** the firmware page and Troubleshooting list the displays allowed in this browser
  before by their name, identifier, board and firmware, as each reports them over USB, instead of the browser's port
  names (*USB JTAG/serial debug unit*). The browser's dialog for a new display lists only the USB chips of the boards.
  Server only.
- **Circle gesture on touch displays:** a circle drawn with one finger turns the picture in that direction, by a
  quarter on the square Waveshare 1.54 and between upright and upside down on the other touch boards. The device
  card turns with it, live. Needs the new server and firmware.
- **Turns without a new picture:** ESP32 displays with the memory for a copy of their picture turn it themselves
  (180°, and 90°/270° on square panels) and redraw it for a new colour correction; only the normal changes follow.
  The device log says *Copy of the picture kept* when a display has one. Needs the new firmware.
- **Battery power saving (experimental):** displays with a battery connection (Waveshare 1.54, 1.47, C6 1.69, S3
  1.69, LilyGO T-Display-S3) get a switch on their device card. On battery, without a computer on USB, the display
  uses Wi-Fi modem sleep (not while it pulls its picture or loads an update), runs at 80 MHz and dims its backlight
  after a minute without touch. USB ends it. Off by default; needs the new firmware.
- **Battery icon:** on battery these displays show a small battery at the top right of their picture, on the 1.54 and
  the C6 1.69 filled to its level; boards that cannot measure it show three dots instead of an empty battery. It goes
  away on USB.
- **Shared web appearance:** the administration's Light/Dark choice applies to the device setup and status pages.
  Reachable devices receive a small push through the existing callback; the next authenticated image response is
  the fallback. Open pages update appearance and refresh changed previews automatically, pausing in hidden tabs.
- **Display logs with the server's view:** a display's log page compares its logs (free memory, memory after TLS,
  slowest picture, aborted pictures, Wi-Fi signal, each with the change against the log before). Every saved log
  keeps the server's own entries about the display from the same time (image transfers with delta or full and the
  next pull, starts, updates); the switch **Server lines** shows them between the display's lines and adds them to the
  download. An open log request shows when the display's next pull is due and how long the request stays valid.
- **USB startup:** native USB output no longer waits indefinitely for a computer to read it. Device information
  is sent on an active HELLO request, keeping USB pairing and log reading available without blocking Wi-Fi startup.
  The M1 starts automatically after flashing through a soft reset in both the script and browser flasher.
  Both confirm its USB start to prevent unintended quick-boot setup/reset, including same-version reinstalls.
- **Wi-Fi scan while a saved network is out of reach:** a display that keeps trying a saved network it cannot reach
  (for example when it is paired over USB at another place) found no networks for **Pair now** or its setup portal;
  it now pauses those attempts for the scan. Firmware.
- **Quick power cycles:** the Wi-Fi setup and the factory reset count power cycles within ten seconds after power-on
  instead of five; the Waveshare 1.54, with its start sound, left too little time. Firmware.
- **Display editor preview:** the device preview in the editor fits wide cases again instead of clipping the picture,
  shows the right case after switching between devices, and opens enlarged at full size.
- **IP without a box:** the server draws the display's IP in the theme's font and colour straight over the background;
  the dark box behind it was left over from the time the display drew the IP itself.
  Where it does not fit (narrow displays), `IP:` goes first, then the leading parts of the address (`…123.193`), so
  the last parts stay visible.
- **Dependency refresh:** Spring Boot 4.1.2 / Jackson 3.1.4 retain existing settings, layouts and credential formats;
  ESP32 boards move to Arduino 3.3.12 and the M1 uses upstream Mbed TLS 3.6.7 LTS. Firmware requires fresh device
  validation. USB flashing selects one port before probing, avoiding resets of other connected displays.
- **Emoji graphics in the repository:** the Twemoji 17.0.3 SVGs (unmodified, CC BY 4.0) and their license are
  versioned under `third-party/twemoji`, with their origin, the archive's checksum and the update steps. The server,
  the tests, the manual and the Docker image use these same files; the build no longer downloads Twemoji. Started from
  the repository, the server finds them by itself; a JAR elsewhere uses a copy named `twemoji` next to it, and
  `EMOJI_DIR` still names another folder. `ThemesImageTest` now always runs and draws into `target/themes.png`.
  Rendering, the available emoji and the firmware stay the same.

## 0.2.4

Claude sign-in renewal fixed, the Waveshare ESP32-S3-Touch-LCD-1.54 as a new tested board, quarter turns for square
displays, settings and preview cases for the prepared boards, a web display in the colour of its image, clearer
Synology setup instructions and TLS pin examples. Update the server image, then the displays over
Wi-Fi.

- **Claude sign-in renewal fixed:** the previous `claude auth status` command did not reliably renew stored
  credentials. The server now runs a minimal Haiku request through the official CLI, with no tools, skills,
  MCP servers or saved session, in an empty working folder. These are real model requests and count toward
  the account's usage. Attempts start 30 minutes before the access token expires and repeat every ten minutes
  if it has not been renewed, including the first eligible attempt after expiry. Only after a failed attempt
  with an already-expired token does the retry interval increase to six hours. The server reports
  "renewed until …" only when the stored expiry has advanced.
- **Separate Claude sign-ins for each server instance:** do not copy the same sign-in to another server or local
  test instance. Refresh-token rotation can invalidate the other instance's copy; sign in separately on each
  instance. This does not limit the number of Claude accounts configured on a server.
- **Synology setup and TLS pin documentation:** the manual explains how to point `EXTERNAL_TLS_PROBE_URL` at a
  separate reverse proxy's LAN HTTPS listener and allow its destination port from the Docker source subnet in
  the DSM firewall. It distinguishes external, NAS-host and container reachability. The network screenshot shows
  successful demo TLS pin inspection; pairing and USB setup screenshots reflect the simplified forms. All
  screenshots are refreshed for 0.2.4; generation uses a fixed locale, time zone and refresh line.
- **Waveshare ESP32-S3-Touch-LCD-1.54:** new firmware build, tested on hardware (240×240 ST7789, CST816 touch).
  Its speaker plays start, connection, pairing and quota sounds; volume and mute on the device page and with the
  + / - buttons, with a volume bar on the display. The device page and the USB command `VIBEDOCK-BATTERY` show
  battery diagnostics.
- **Quota sounds:** a display with a speaker (currently the 1.54) that asks for it with `X-VibeDock-Audio: 1` gets
  the remaining quota of its sources in `X-VibeDock-Quota` and sounds on every rise and fall; other displays get no
  extra header.
- **Orientation instead of Flip image:** the device card shows the orientation with a rotate button; square panels
  turn in 90° steps (`rotated-90`, `rotated-270`), the others by 180°. Quarter turns need the new firmware; older
  firmware keeps its orientation.
- **Previews:** the 1.54 in its white case; every case has a fixed screen area. When turned, the picture turns with
  the case and the new one draws from the top as on the display.
- **Pairing forms** only offer **Do not send TLS pin**; the pin status stays under **Settings → Network**.
- **Backlight:** stays dimmable after full brightness, and the display no longer flashes at start.
- **Prepared boards:** settings from the makers' documentation (LilyGO T-Display: power pin 14; Waveshare
  ESP32-S3-LCD-1.69: colour order RGB, power hold on pin 41) and a preview case for each. They remain untested on
  hardware; the manual shows all boards with real renderings in their screen sizes.
- **Web display:** the page and the status bar (also of the iPhone home screen app, now translucent) take the colour
  of the current image: from the start the background of the display's theme, then the top edge of every loaded
  image, also after timed reloads, swipes to another theme and photo changes. Offline the last colour stays.

## 0.2.3

The VibeTV M1 connects over https again after pairing, and the server finds its certificate pin in more networks.
Update the server image; the M1 then offers the update in the administration.

- **VibeTV M1 connects over https again after pairing:** firmware 0.2.x left about 1 kB less memory than 0.1.x, so
  the first full certificate check after pairing could run out of memory and was reported as *certificate not
  trusted* (e.g. over a phone hotspot when the server cannot reach its own public address). Texts of the display's
  pages, log and diagnosis now stay in flash, and Mbed TLS leaves out certificate texts and the AES decryption tables
  it never uses: about 8.5 kB more free memory than 0.2.2.
- **TLS pin behind a local DNS rewrite:** to read the certificate of its external https address, the server now
  also tries the internal host on the external port and the public DNS servers 8.8.8.8 and 1.1.1.1, always with the
  external host name for SNI and the certificate check; `EXTERNAL_TLS_PROBE_URL` names the reverse proxy's HTTPS
  listener explicitly. Pairing then sends the pin, and the M1 skips its first full certificate check.
  **Settings › Network** and the pairing forms show whether a pin is known, with the route and certificate details;
  **Do not send TLS pin** pairs without it, to test the full check.
- **Server log in Troubleshooting:** the latest entries of the application log, including the TLS and DNS checks,
  updated live while open.

## 0.2.2

The administration remembers the browser. Update the server image; nothing to do on the displays.

- **Stay signed in:** on by default, the sign-in lasts 30 days, renewed while in use, and survives browser and
  server restarts. Unchecked, the session still ends after 15 minutes of inactivity. **Sign out** revokes this
  browser's login; changing or resetting the administration password signs out all browsers. The server keeps only
  hashes of the browser tokens in `/data/admin-logins.json`; it is not part of the data-source export.

## 0.2.1

Claude sign-ins stay valid, and stored credentials are encrypted. Update the server image; nothing to do on the
displays.

- **Claude sign-in renewed automatically:** the access token of a Claude Code sign-in lives about eight hours and
  was never renewed, so every Claude source showed *authentication_required* after that, often noticed after an
  image update. Like Grok and Gemini, the server now runs the official Claude CLI (`claude auth status`) in the
  source's folder half an hour before the token expires, and also once it has expired while its refresh token is
  still valid; the CLI renews the token itself. The server log says whether it worked ("renewed until …" or "not
  renewed"); a renewal that changed nothing is tried again after ten minutes.
- **Credentials encrypted on disk:** tokens and keys in `settings.json` and in the sign-in files under `auth/` are
  stored as encrypted fields (AES-256-GCM); configuration and metadata stay readable. The first start migrates
  existing files and creates `/data/.installation-id`: include this hidden file in backups, without it the stored
  sign-ins cannot be read. The key lives in the data directory, so keep the directory private as before. Official
  CLIs see the decrypted files only in RAM (`/dev/shm`) while they sign in or renew. Older versions cannot read the
  encrypted fields; to go back, export the sources with a password and import them into a fresh data directory.

## 0.2.0

New boards, touch, photos and better diagnosis. Update the server image; paired displays then offer the update in
the administration (over Wi-Fi where their firmware can, otherwise once over USB).

- **Waveshare touch displays:** ESP32-S3-Touch-LCD-1.47 (172×320) and ESP32-C6-Touch-LCD-1.69 (240×280) are tested
  on hardware. A swipe left or right changes the theme, up and down the brightness; a double tap starts or stops the
  slideshow, whatever its schedule. The other ESP32 boards are prepared (they build, but have not run on hardware);
  the administration, `flash.sh` and the manual mark both.
- **Sharp web displays:** the page asks for its window's size and pixel ratio, so phones, tablets and TVs get a
  sharp image; *Fit the browser* takes the window's shape. Emoji are drawn from the Twemoji SVGs. Added to the home
  screen of an iPhone, the page has the display icon and opens full screen. Changes appear within seconds, and a
  swipe on the page changes the theme (or the photo).
- **Five usage bands** for tall screens, spread evenly or aligned to the top.
- **Flip image** on the device card turns a display mounted upside down, also its own screens and the swipes.
- **Photos and slideshows:** a design can show uploaded photos instead of the status, one after the other, optionally
  only at certain times of day. The server keeps reduced copies (600 × 600 at most) and cuts them to each display; a
  swipe shows the next photo.
- **Seven new themes:** Windows 11, macOS, a starship console, a handheld LCD, a blueprint, neon and a newspaper
  page. Narrow and rounded displays get their own layout (no clipped text, corners kept free).
- **Administration:** previews in the case of each board, live updates after a swipe, the preview builds up like the
  display, the design editor saves every change right away, a link to each display's own page.
- **Troubleshooting page:** read a display's log over USB from any board (no board to choose) or over the network,
  logs refresh by themselves, and an **encrypted support file** (the user's description of the problem, summary,
  data sources, displays, logs; opened again as sections or raw JSON to copy; secrets removed) for problem reports,
  with the key shown once.
- **Crash diagnosis:** displays report how each start came about (power on, update, reset button, crash, watchdog,
  …), the platform's reset code and the last phase, run time and memory before a reset; each start counts once. After
  a crash, ESP32 boards also send its code addresses (on the C6 a backtrace), the cause and the text of an abort, to
  decode with the ELF without a USB cable. The
  Troubleshooting page shows how old the newest log is and from which firmware, asks all displays for current logs at
  once, and the support file adds a diagnosis per display (observed, suspected, missing). Closing an administration
  page no longer logs "Saving failed".
- **Colours:** calibrated defaults for the VibeTV M1 (gamma 3.20, 100/74/40 %) and the Waveshare boards (1.50,
  100/91/76 %); the device page shows the uncorrected image beside the sliders and applies changes without reloading.
- **Firmware updates** are also offered for another build of the same version (e.g. a local build).
- **`flash.sh`** finds the chip, takes the board the device reports, and asks only when it cannot tell.
- **Test mode for development:** made-up usage and no sign-in (`DEMO_USAGE`, `ADMIN_AUTH=none`), and a quicker Docker
  build without the manual.
- Displays no longer corrupt their heap after an image: the connection was freed before the HTTP client that still
  stopped it. On the ESP32-C6 this crashed in the Wi-Fi driver or in `multi_heap_free`, more often while swiping.
- Photos: a very wide or tall photo is cut before it is scaled (no huge image in between), and photos still uploading
  when the editor switches to another display only join the library.
- ESP32 boards stay on Arduino core 2 (core 3 crashed on the ESP32-S3); only the C6 uses core 3. Docker needs room
  for its toolchain: free space in Docker Desktop if the build reports *No space left on device*.

## 0.1.1

Security fixes for the server and the display firmware. Update the server image; displays then offer
**Update to 0.1.1** in the administration.

- **No secrets in the access log:** web display links are logged as `/web/[redacted]`, query strings not at all.
  Access logs written by 0.1.0 can contain web display links; delete them or create new links for your web displays.
- **Password changes sign out every session**, the current one included; the login page says why.
- **Immediate redraws only reach the display's own network.** The server asks a display to pull a new image right
  away only inside the network fixed when it was paired: the subnet mask the display reports (at least `/16`), or
  `/24` around its first address; displays paired over USB get it with their first image pull. Addresses a display
  cannot have (loopback, link-local, unspecified, multicast) are ignored.
- **HTTP pairing shows a warning** that it is unencrypted; **Only pair** over USB is the alternative.
- **Firmware 0.1.1** reports its subnet mask with every image pull, so displays paired before learn their network once.
  Displays with 0.1.0 keep working.

## 0.1.0

The first release of VibeDock: a server that reads how much of your AI coding plans is left and small desk displays
that show it. VibeDock continues an earlier private project and starts its versions anew; displays with that
project's firmware are installed again over USB and paired.

VibeDock is an independent hobby project, not affiliated with Vibe TV (<https://vibetv.shop/>), which sells the
display hardware with its own firmware.

### Highlight: TLS 1.3 on the ESP8266

The VibeTV M1 (ESP8266, about 80 kB RAM, 4 kB stack) now speaks TLS 1.3, with the same trust model as before: the root from pairing, the host name and the certificate's validity are checked, never an unchecked connection. The core's BearSSL only has TLS 1.2, so the M1 runs Mbed TLS 3.6. What made it fit:

- the 16 kB receive buffer in otherwise unused instruction RAM (a second heap of 20 kB),
- the handshake on its own 4.5 kB stack, freed afterwards with the server's certificates,
- the server's certificates parsed without a copy, the TLS contexts only while connected, closed connections without two minutes of TIME_WAIT,
- after one full check the server certificate pinned: later handshakes skip the RSA check of the root (about 1.2 s and the memory that was short),
- 160 MHz, AES-128-GCM only, no Wi-Fi modem sleep.

A handshake takes about 2 s with the full check and less with the pinned certificate; an image of 115 kB about 3 s. Tested against a Synology reverse proxy with TLS 1.3 only, at home and over a phone hotspot. [vibedock-client/TLS.md](vibedock-client/TLS.md) describes the way there, including the dead ends.

What the M1 supports over TLS 1.3, and what not:

| | Supported | Not supported |
| --- | --- | --- |
| Cipher suite | `TLS_AES_128_GCM_SHA256` (every TLS 1.3 server must offer it, RFC 8446) | AES-256-GCM, ChaCha20-Poly1305 |
| Key exchange | X25519, P-256, P-384 | P-521, FFDHE, post-quantum hybrids (`X25519MLKEM768`) alone; a server must also accept a classic group |
| Server certificate | RSA up to 4096 bit (RSA-PSS and PKCS#1 v1.5 signatures), ECDSA P-256/P-384, SHA-256/384 | Ed25519/Ed448, RSA above 4096 bit, P-521 |
| Session | a full handshake per pull | session resumption (tickets are ignored), 0-RTT, client certificates |

The ESP32 boards still use TLS 1.2; a server with TLS 1.3 only is not reachable from them yet.

### Displays and firmware

- **Boards:** the VibeTV M1 (ESP8266, 240×240) and ESP32, ESP32-S3 and ESP32-C3 boards with a display (Cheap Yellow Display, LilyGO T-Display and T-Display-S3, Waveshare ESP32-S3-LCD-1.69, ESP32-C3 with ST7789). The ESP32 builds are not yet tested on hardware and speak TLS 1.2.
- **Installation from the browser** (Chrome or Edge) over USB after a full backup of the display, then **pairing over the same cable**: name, Wi-Fi from a searchable list of the networks the display sees (*Refresh networks* scans again), password. Pairing with a code from the display's own setup Wi-Fi works as well.
- **Updates over Wi-Fi**, signed with the server's key; the running firmware stays if anything fails. Only newer firmware is offered, never a downgrade. An **own firmware build** can be uploaded per board and replaces the built-in one until you go back.
- **Robust pulls:** the display tries the address that answered last, switches to the other one right away after a failure, retries a stalled answer, works behind reverse proxies that drop `Content-Length`, and keeps Wi-Fi modem sleep off.
- **Diagnostics on the display and over USB:** the problem screens say why (DNS, TCP, the TLS error, a stalled answer) and which address failed; the device log over USB keeps the last 24 events with TLS, memory and crash details. Reading it or flashing does not count as a power cycle.
- **Web displays:** a browser, tablet or program shows the image without hardware, as a full-screen page or a PNG link protected by a renewable secret.

### Display and design

- A **design editor** for the default and per-device designs: up to four usage bands (also compact), split bands, weather and mood, display types from 240×240 upwards; bands a display cannot show are marked with a one-click fix.
- **Thirteen colour schemes**; quota bars change gradually from green to red. The server draws the whole image including the device IP.

### Data sources

- Claude, Codex, Grok, Gemini and Cursor (team Admin API), several accounts per provider, pausing, and an **encrypted export and import** of all sources with their sign-ins.

### Administration and operation

- Administration with overview, devices, display, data sources, firmware and settings; light and dark appearance.
- **User manual** with screenshots of every page, the problem screens, the display log and a troubleshooting chapter. The Docker build makes it as PDF for its own version, ending with every third-party component of that build.
- Docker image for amd64 and arm64 with the firmware of the same commit; `scripts/image.sh` saves it as a file with the single tag `vibedock-server:<arch>` (Synology: *Container Manager › Image › Import*).
- Licensed under the **Apache License 2.0**.
