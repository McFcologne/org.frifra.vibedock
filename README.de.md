<p align="center">
  <img src="docs/banner.svg" width="100%" alt="VibeDock: Verwaltung eines selbst gehosteten Nutzungsdisplays für Codex, Claude, Cursor, Grok und Gemini">
</p>

<p align="center">
  Ein selbst gehostetes Nutzungsdisplay für Codex-, Claude-, Cursor-, Grok- und Gemini-Konten — auf einem kleinen ESP8266-/ESP32-Tischdisplay oder im Browser.
</p>

<p align="center">
  <a href="README.md">English</a> · <b>Deutsch</b>
  &nbsp;&nbsp;│&nbsp;&nbsp;
  <a href="docs/manual/MANUAL.md"><b>Handbuch</b></a> ·
  <a href="vibedock-server/README.md">Server-Einrichtung</a> ·
  <a href="docs/reference/PROVIDERS.md">Datenquellen</a>
  &nbsp;&nbsp;│&nbsp;&nbsp;
  <a href="vibedock-client/README.md">Client-Firmware</a> ·
  <a href="vibedock-client/FLASHING.md">Backup und Flashen</a>
  &nbsp;&nbsp;│&nbsp;&nbsp;
  <a href="SECURITY.md">Sicherheit</a> ·
  <a href="CONTRIBUTING.md">Mitwirken</a> ·
  <a href="LICENSE">Lizenz</a>
</p>

> **Hobbyprojekt, Nutzung auf eigene Gefahr.** VibeDock ist unabhängig und wird ohne Gewährleistung bereitgestellt.
> Das Projekt steht in keiner Verbindung zu Vibe TV ([vibetv.shop](https://vibetv.shop/)) oder einem KI-Anbieter.
> Siehe den [Haftungsausschluss im Handbuch](docs/manual/MANUAL.md#disclaimer), die [Apache-Lizenz 2.0](LICENSE)
> und [TRADEMARKS.md](TRADEMARKS.md).

## Was VibeDock macht

VibeDock zeigt verbleibende Kontingente und Rücksetzzeiten von Codex, Claude, Cursor, Grok und Gemini auf einem
kleinen Display neben dem Bildschirm. Ein selbst gehosteter Server meldet sich bei den Anbietern an, sammelt die
Werte und verwaltet Displays, deren Gestaltung und Firmware zentral. VibeTV M1, unterstützte ESP32-Boards sowie
Browser oder Tablets können als Display dienen; Anmeldedaten bleiben auf dem Server.

### Funktionen

- **Mehrere Konten je Anbieter**, getrennt verwaltet und unabhängig den Displays zugeordnet.
- **Ein Design-Editor** für Standard- und individuelle Gerätegestaltung.
- **Flexible Layouts** mit Nutzungswerten, Wetter und Stimmung in unterschiedlichen Breiten.
- **35 mitgelieferte Display-Themen** und ein visueller Theme-Editor mit `.vibetheme`-Import/-Export.
- **Fotos und Diashows** als Alternative zur Statusansicht, bei Bedarf zeitgesteuert.
- **Verschlüsselter Konto-Transfer** für gesicherte Datenquellenexporte und -importe.
- **Geräteverwaltung** für Kopplung per WLAN oder USB, Vorschau, Umbenennung und Firmware-Updates.
- **Wenig Übertragungsdaten** durch differenzielle Bildaktualisierung.
- **Fehlersuche** mit Geräte-Logs, Messkurven und verschlüsselten Supportdateien.
- **Web-Displays** für Browser, Tablets und Smartphone-Startbildschirme ohne Hardware.

## Handbuch

Das [Handbuch](docs/manual/MANUAL.md) (englisch) beschreibt Installation, Kopplung und Firmware, Display- und
Theme-Editor, Datenquellen, Einstellungen und Fehlersuche mit Bildern. Im Docker-Image liegt es auch als PDF vor
(*Manual (PDF)* im Footer).

## Unterstützte Datenquellen

| Anbieter | Einrichtung | Angezeigtes Kontingent |
| --- | --- | --- |
| Codex | Anmeldung über die offizielle Codex-CLI | kurze und lange Zeitfenster, meist fünf Stunden und eine Woche |
| Claude | Anmeldung über Claude Code | Fünf-Stunden- und Wochenfenster |
| Cursor | Team-Admin-API-Schlüssel und Mitglieds-E-Mail | Anteil eines Mitglieds am Abrechnungszeitraum |
| Grok | Gerätecode-Anmeldung über Grok Build | wöchentlicher oder monatlicher Kreditpool |
| Gemini | Google-Anmeldung über Gemini CLI | tägliches Code-Assist-Kontingent |

Das Display zeigt **verbleibende** Nutzung und Rücksetzzeiten. Fehlende Werte erscheinen als `--`, nicht als
erfundene Null. Details und Grenzen stehen in [PROVIDERS.md](docs/reference/PROVIDERS.md).

## Schnellstart

Das Repository ist auf GitHub privat; zum Klonen wird ein Zugang benötigt.

```sh
git clone git@github.com:McFcologne/org.frifra.vibedock.git
cd org.frifra.vibedock/vibedock-server
cp .env.example .env
# Eigenes ADMIN_PASSWORD in .env setzen; eine vorhandene .env beim Aktualisieren behalten.
docker compose up -d --build
```

Ohne lokalen Build `VIBEDOCK_IMAGE=mcfcologne/vibedock-server:latest` in `.env` setzen und anschließend
`docker compose pull && docker compose up -d` ausführen.

| Was | Wo |
| --- | --- |
| Verwaltung | `http://<host>:10001/index.html` (im Netzwerk erreichbar, unverschlüsseltes HTTP) |
| Öffentliche Nutzungs-API und Gerätebild-Abruf | `http://<host>:10002` |
| Dauerhafte Daten | `vibedock-server/docker.data/` (private Zugangsdaten und `.installation-id`; nicht in Git einchecken) |

1. Unter **Data sources** Konten anlegen und über **Manage** anmelden oder den Cursor-Team-Schlüssel hinterlegen.
2. Display per USB verbinden und in Chrome oder Edge **Devices → Firmware** öffnen: Backup herunterladen, Firmware installieren und Gerät mit Name und WLAN koppeln.
3. Alternativ nach einem Backup mit `vibedock-client/scripts/flash.sh` flashen und über **Devices → Pair device** koppeln.
4. Unter **Display** das Standarddesign einrichten; mit **Edit design →** kann ein Gerät ein eigenes Design erhalten.

Ausführliche Anleitungen: [Handbuch mit Bildern](docs/manual/MANUAL.md) · [Server-Einrichtung](vibedock-server/README.md) · [Client-Einrichtung](vibedock-client/README.md).

VibeDock ist auf dem **VibeTV M1** von Vibe TV ([vibetv.shop](https://vibetv.shop/)) getestet; vor dem Ersetzen der
Firmware muss ein geprüftes Backup erstellt werden. Es baut auch für unterstützte ESP32-Boards. Der
[Client-README](vibedock-client/README.md) nennt Boards und Hardwarestand; [FLASHING.md](vibedock-client/FLASHING.md)
beschreibt Backup, Flashen und Wiederherstellung.

## Repository-Aufbau

| Pfad | Inhalt |
| --- | --- |
| [`vibedock-server/`](vibedock-server/README.md) | Server, Docker-Image, Verwaltung, Anbieterintegration und automatisierte Prüfungen |
| [`vibedock-client/`](vibedock-client/README.md) | ESP8266-Firmware, PlatformIO-Build, Kalibrierung und Geräteeinrichtung |
| [`docs/`](docs/) | Projektlogo, Screenshots der Verwaltung und Display-Beispiele |
| [`docs/reference/CLIENT-PROTOCOL.md`](docs/reference/CLIENT-PROTOCOL.md) | Kopplung, Bildabrufe und Geräteauthentifizierung |
| [`docs/reference/PROVIDERS.md`](docs/reference/PROVIDERS.md) | Anbietereinrichtung, gesammelte Zeitfenster und Grenzen |
| [`vibedock-client/FLASHING.md`](vibedock-client/FLASHING.md) | Vollständiges Backup, Flash- und Wiederherstellungsverfahren |
| [`docs/development/BUILD-AND-TEST.md`](docs/development/BUILD-AND-TEST.md) | Tests, Browsertests und CI |
| [`SECURITY.md`](SECURITY.md) | Unterstützte Versionen und private Meldung von Sicherheitslücken |
| [`CONTRIBUTING.md`](CONTRIBUTING.md) | Mitwirken und Regeln für Beiträge |
| [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md), [`TRADEMARKS.md`](TRADEMARKS.md) | Fremdkomponenten und Produktnamen |

## Hinweise zur Sicherheit

- Vor dem Flashen ein privates, vollständiges Backup des eigenen Geräts erstellen und prüfen.
- Herstellerfirmware und Gerätebackups werden nicht verteilt.
- Kontingent-Endpunkte der Anbieter sind interne Schnittstellen und können sich ändern.
- Sicherheitsprobleme wie in [SECURITY.md](SECURITY.md) beschrieben privat melden, nicht als öffentliches Issue.
- Zugangsdaten, `.env`, `docker.data/`, Quellexporte und generierte Build-Dateien gehören nicht in Git.

## Lizenz

VibeDock steht unter der [Apache-Lizenz 2.0](LICENSE); siehe auch [NOTICE](NOTICE). Drittkomponenten behalten ihre
eigenen Lizenzen; siehe [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), **Licenses & notices** in der Verwaltung
und das [Handbuch](docs/manual/MANUAL.md#license).
