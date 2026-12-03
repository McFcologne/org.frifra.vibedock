<p align="center">
  <img src="../docs/banner.svg" width="100%" alt="VibeDock: administration of a self-hosted usage display for Codex, Claude, Cursor, Grok and Gemini">
</p>

<p align="center">
  The self-hosted VibeDock server collects AI usage, renders display images and manages paired devices.
</p>

<p align="center">
  <a href="../README.md">VibeDock</a>
  &nbsp;&nbsp;│&nbsp;&nbsp;
  <a href="../docs/manual/MANUAL.md"><b>User manual</b></a> ·
  <a href="../vibedock-client/README.md">Client firmware</a> ·
  <a href="../docs/reference/CLIENT-PROTOCOL.md">Device protocol</a>
  &nbsp;&nbsp;│&nbsp;&nbsp;
  <a href="../SECURITY.md">Security</a> ·
  <a href="../CONTRIBUTING.md">Contributing</a> ·
  <a href="../LICENSE">License</a>
</p>

> **Hobby project, use at your own risk.** VibeDock is independent and provided "as is". Provider credentials and
> device backups are private data: keep them out of Git and protect the server accordingly. The full disclaimer is in
> the [project README](../README.md).

## What the server does

The server reads the usage of Codex, Claude, Cursor, Grok and Gemini accounts (*data sources*), exposes compact JSON to allowed source IPs, and renders the status image for every device it has paired; the devices pull it. Legacy delivery to up to three manually configured devices remains available separately. The administration installs display firmware over USB from the browser and offers signed updates over Wi-Fi.

The sign-in to the providers uses the official command line clients bundled in the Docker image (Codex, Claude Code, Grok Build, Gemini CLI); Cursor uses its team Admin API. Everything beyond this page is in the **[user manual](../docs/manual/MANUAL.md)**: installation, pairing, the display editor, themes, settings, firmware and troubleshooting. Its PDF is also linked in the footer of the administration.

## Quick start

From this folder:

```sh
cp .env.example .env  # First setup only; keep an existing .env when updating.
# Set your own ADMIN_PASSWORD in .env.
docker compose up -d --build
```

| What | Where |
| --- | --- |
| Administration | `http://127.0.0.1:10001/index.html` on the Docker host, user `admin`. Plain HTTP and network-wide by default: use a strong password and a trusted network, or set `ADMIN_PUBLISH_ADDRESS=127.0.0.1` in `.env` and reach it through an SSH tunnel (`ssh -L 10001:127.0.0.1:10001 your-server`) |
| Public port | `http://<host>:10002`: the usage API `GET /api/v1/usage` (allowlist, empty = denies every read) and the device image pull `GET /api/v1/clients/{identifier}/image` |
| Persistent data | `vibedock-server/docker.data/`, mounted at `/data` (credential fields encrypted, readable with the private `.installation-id` in the same directory: keep it private; excluded from Git; `VIBEDOCK_DATA_PATH` in `.env` moves it). The container runs as UID 10001 |

Without Docker (Java 21, Maven 3.6.3 or newer): `mvn verify`, then `ADMIN_PASSWORD='YOUR-OWN-PASSWORD' java -jar target/vibedock-server.jar`. The administration then listens on `127.0.0.1:10001`; settings are in `./data`. The run configurations for IntelliJ IDEA are described in [AGENTS.md](../AGENTS.md).

## Where to read more

| Topic | Document |
| --- | --- |
| Installation, pairing, display editor, themes, settings, firmware, troubleshooting | [User manual](../docs/manual/MANUAL.md); its chapter *Operation and reference* holds the details of data protection, provider sign-in, quota collection, device management, HTTPS pinning, logs and color mapping |
| JSON interface and allowlists | [Usage API](../docs/reference/USAGE-API.md), schema [`usage.schema.json`](usage.schema.json) |
| Device protocol (pairing, image pull, delta and indexed images, authentication) | [CLIENT-PROTOCOL.md](../docs/reference/CLIENT-PROTOCOL.md) |
| Providers, limits, renewal behaviour | [PROVIDERS.md](../docs/reference/PROVIDERS.md) |
| Validation evidence and open checks | [VALIDATION.md](../docs/reference/VALIDATION.md) |
| Building, tests, releases, version and license information | [BUILD-AND-TEST.md](../docs/development/BUILD-AND-TEST.md), [RELEASING.md](../docs/development/RELEASING.md), [DEPENDENCIES.md](DEPENDENCIES.md) |
| Theme packages | [themes/README.md](themes/README.md) |

## Safety notes

- Provider quota endpoints are internal interfaces, not guaranteed public APIs.
- Keep credentials, `.env`, `docker.data/`, source exports and generated build files out of Git. `docker.data/` also holds the firmware signing key (`ota-signing.key`): keep it with your backups.
- Report security problems privately as described in [SECURITY.md](../SECURITY.md), not in a public issue.

## License

VibeDock is licensed under the [Apache License 2.0](../LICENSE); third-party components keep their own licenses, see the administration under **Licenses & notices**.
