<p align="center">
  <img src="docs/banner.svg" width="100%" alt="VibeDock: administration of a self-hosted usage display for Codex, Claude, Cursor, Grok and Gemini">
</p>

<p align="center">
  A self-hosted usage display for Codex, Claude, Cursor, Grok and Gemini accounts — on a small ESP8266 or ESP32 desk screen, or in a browser.
</p>

<p align="center">
  <b>English</b> · <a href="README.de.md">Deutsch</a>
  &nbsp;&nbsp;│&nbsp;&nbsp;
  <a href="https://github.com/McFcologne/org.frifra.vibedock">Repository (private)</a>
  &nbsp;&nbsp;│&nbsp;&nbsp;
  <a href="docs/manual/MANUAL.md"><b>User manual</b></a> ·
  <a href="vibedock-server/README.md">Server setup & administration</a> ·
  <a href="docs/reference/PROVIDERS.md">Providers</a>
  &nbsp;&nbsp;│&nbsp;&nbsp;
  <a href="vibedock-client/README.md">Client firmware</a> ·
  <a href="vibedock-client/FLASHING.md">Backup & flashing</a>
  &nbsp;&nbsp;│&nbsp;&nbsp;
  <a href="SECURITY.md">Security</a> ·
  <a href="CONTRIBUTING.md">Contributing</a> ·
  <a href="LICENSE">License</a>
</p>

> **Hobby project, use at your own risk.** VibeDock is independent and provided "as is", without warranty or
> liability for damage from installing, flashing or running it. It is not affiliated with Vibe TV
> ([vibetv.shop](https://vibetv.shop/)) or an AI provider. See the [manual's disclaimer](docs/manual/MANUAL.md#disclaimer)
> and sections 7 and 8 of the [Apache License 2.0](LICENSE). Product names are used only as described in
> [TRADEMARKS.md](TRADEMARKS.md).

## What VibeDock does

VibeDock puts the remaining quota and reset times of Codex, Claude, Cursor, Grok and Gemini on a small display next to
your screen. A self-hosted server signs in to the providers, collects every account's usage and centrally manages the
displays, their designs and their firmware. A VibeTV M1, supported ESP32 board or browser/tablet can be a display;
provider credentials remain on the server.

### Features

- **Several accounts per provider**, kept separate (e.g. personal and work), with their own display names and independent assignment to displays.
- **One design editor for defaults and devices.** Devices follow the default until a complete custom design is enabled; they can return to it at any time.
- **Flexible layouts.** Up to ten usage widgets, weather and mood, full-width, half-width or compact — the display type decides how many fit.
- **Thirty-five built-in display themes**, from modern dark/light to classic computers, terminals and print-inspired looks, plus a visual theme editor and `.vibetheme` import/export.
- **Photos and slideshows** as an alternative to the status, optionally only at certain times of day.
- **Encrypted account transfer** to export and restore data sources with their saved sign-ins.
- **Device management**: pairing over Wi-Fi or USB, status and previews, renaming, reordering, firmware updates over Wi-Fi.
- **Little data per update**: a display with current firmware receives only the parts of the image that changed.
- **Troubleshooting**: USB and network device logs, measured curves (memory, Wi-Fi, battery) exported as CSV, and encrypted support files.
- **Web displays**: a browser, tablet or phone home screen shows the image without any hardware.

The Java 27 / Spring Boot server collects usage, renders an image in each device's resolution and handles provider
credentials; the firmware (ESP8266 or ESP32 with an SPI display) manages Wi-Fi and pairing, pulls the image and draws
it. Provider credentials never go to a device.

## User manual

The [user manual](docs/manual/MANUAL.md) covers installation, pairing and firmware, display and theme editing, data
sources, settings and troubleshooting, with pictures. The Docker image also includes it as a PDF (*Manual (PDF)* in
the footer).

<details>
<summary>Pictures</summary>

![Overview: data sources beside the default display preview, with devices below](docs/manual/images/02-overview.png)
![Devices: current images, design inheritance and device actions](docs/manual/images/10-devices.png)
![Display editor: band arrangement, weather and mood, preview and Appearance](docs/manual/images/30-display-default.png)
![Data sources: separate accounts, usage status and management controls](docs/manual/images/40-sources.png)

</details>

## Supported data sources

| Provider | Setup | Displayed quota |
| --- | --- | --- |
| Codex | Sign in through the official Codex CLI | Short and long usage windows, usually 5 hours and a week; other plans are matched by duration |
| Claude | Sign in through Claude Code, including supported SSO flows | 5-hour and weekly windows |
| Cursor | Team Admin API key and member e-mail | Member's share of the billing-period limit; individual subscriptions are not supported |
| Grok | Device-code sign-in through Grok Build | Weekly or monthly credit pool |
| Gemini | Google sign-in through Gemini CLI | Daily Code Assist quota of the model with the least remaining share; accounts requiring a custom Cloud project are not supported yet |

The screen shows **remaining** usage and reset times. Missing readings show `--`, not invented zeroes. The read-only
JSON API reports **consumed** percentages instead. Internal provider endpoints can change; details and limitations
are in [PROVIDERS.md](docs/reference/PROVIDERS.md).

## Quick start

The repository is private on GitHub; cloning requires access.

```sh
git clone git@github.com:McFcologne/org.frifra.vibedock.git
cd org.frifra.vibedock/vibedock-server
cp .env.example .env
# Set your own ADMIN_PASSWORD in .env; keep an existing .env when updating.
docker compose up -d --build
```

Without building, set `VIBEDOCK_IMAGE=mcfcologne/vibedock-server:latest` in `.env`, then run
`docker compose pull && docker compose up -d`. Release images for amd64 and arm64 are on Docker Hub and GitHub.

| What | Where |
| --- | --- |
| Administration | `http://<host>:10001/index.html` (network-wide by default, plain HTTP) |
| Public usage API and device image pull | `http://<host>:10002` |
| Persistent data | `vibedock-server/docker.data/` (credential fields encrypted, readable with the private `.installation-id` in the same directory: keep it private; excluded from Git) |

1. Open **Data sources**, add accounts as needed and use **Manage** to sign in or configure the Cursor team key.
2. Connect the display by USB and open **Devices → Firmware** in Chrome or Edge (administration over HTTPS or on `localhost`): download a full backup, install the firmware and pair it right there with name and Wi-Fi.
3. Without the browser: build and flash with `vibedock-client/scripts/flash.sh` after a backup, connect Wi-Fi with the setup QR code and use **Devices → Pair device** with the IP and code from its screen.
4. Open **Display** to configure the default. Use **Edit design →** on a device when it needs its own design.

Full instructions: [user manual with screenshots](docs/manual/MANUAL.md) · [server setup and administration](vibedock-server/README.md) · [client setup](vibedock-client/README.md).

VibeDock is tested on the **VibeTV M1** by Vibe TV ([vibetv.shop](https://vibetv.shop/)); save a verified backup before
replacing its firmware. It also builds for supported ESP32 boards. The [client README](vibedock-client/README.md)
lists boards and hardware status; [FLASHING.md](vibedock-client/FLASHING.md) describes backup, flashing and recovery.

## Repository layout

| Path | Contents |
| --- | --- |
| [`vibedock-server/`](vibedock-server/README.md) | Server, Docker image, administration, provider integration and automated checks |
| [`vibedock-client/`](vibedock-client/README.md) | ESP8266 firmware, PlatformIO build, calibration and device setup |
| [`docs/`](docs/) | Project logo, current administration screenshots and display examples |
| [`docs/reference/CLIENT-PROTOCOL.md`](docs/reference/CLIENT-PROTOCOL.md) | Pairing, image pulls, force refresh, formats and device authentication |
| [`docs/reference/PROVIDERS.md`](docs/reference/PROVIDERS.md) | Provider setup, collected windows and limitations |
| [`vibedock-client/FLASHING.md`](vibedock-client/FLASHING.md) | Full backup, flashing and restore procedure |
| [`docs/development/BUILD-AND-TEST.md`](docs/development/BUILD-AND-TEST.md) | Test suite, browser tests and CI |
| [`SECURITY.md`](SECURITY.md) | Supported versions and how to report a vulnerability privately |
| [`CONTRIBUTING.md`](CONTRIBUTING.md) | How to contribute safely and constructively |
| [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md), [`TRADEMARKS.md`](TRADEMARKS.md) | Third-party components and product names |

## Safety notes

- Create and verify a private full backup of your own device before flashing. Build and test commands never flash hardware.
- Original-firmware redistribution rights have not been established. No manufacturer firmware or device backups are distributed with this project.
- Provider quota endpoints are internal interfaces, not guaranteed public APIs.
- Report security problems privately as described in [SECURITY.md](SECURITY.md), not in a public issue.
- Keep credentials, `.env`, `docker.data/`, source exports and generated build files out of Git. `docker.data/` also holds the firmware signing key (`ota-signing.key`): keep it with your backups; with a new key, displays must be paired again before they accept updates over Wi-Fi.

## License

VibeDock is licensed under the [Apache License 2.0](LICENSE); see also [NOTICE](NOTICE). Third-party components keep
their own licenses; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), the administration's **Licenses & notices**
and the [manual](docs/manual/MANUAL.md#license).
