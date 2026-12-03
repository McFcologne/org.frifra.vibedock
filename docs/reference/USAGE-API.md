# Usage API

The read-only JSON interface of the server on the public port. Which clients may read it is decided by the allowlist under *Settings → Read-only API access*.

## IP allowlists

Only the socket peer address observed by the server is used. `Forwarded` and `X-Forwarded-For` are ignored. Administration shows the observed browser address for reference.

With NAT, Docker Desktop, or a reverse proxy, this may be a gateway address. Allowing that gateway then allows all readers forwarded through it. For individual source-IP controls, expose the API port directly or enforce the IP policy at the proxy and restrict the backend accordingly. Do not trust unchecked client headers as source addresses.

## Usage JSON contract

```http
GET http://SERVER:10002/api/v1/usage
Accept: application/json
```

Allowed source IP: `200` with JSON. Disallowed source IP: `403`. Other HTTP methods: `405`. Administration requested on the public port: `404`.

The complete structure is in [usage.schema.json](../../vibedock-server/usage.schema.json). This example is synthetic and is never emitted as default or actual usage:

```json
{
  "schemaVersion": 1,
  "generatedAt": 1791925200,
  "providers": {
    "3f2c9a4e-0b7d-4c1e-9a55-2d8e6f1b7c90": {
      "status": "ok",
      "observedAt": 1791925190,
      "fiveHour": { "usedPercent": 12.5, "resetsAt": 1791936000, "seconds": 18000 },
      "week": { "usedPercent": 42, "resetsAt": 1792440000, "seconds": 604800 },
      "period": null
    },
    "8a1d6b2f-5e3c-4f70-b1a9-7c4e0d2f9b16": {
      "status": "authentication_required",
      "observedAt": null,
      "fiveHour": null,
      "week": null,
      "period": null
    }
  },
  "labels": {
    "3f2c9a4e-0b7d-4c1e-9a55-2d8e6f1b7c90": "Codex Work",
    "8a1d6b2f-5e3c-4f70-b1a9-7c4e0d2f9b16": "Claude"
  }
}
```

`providers` and `labels` are keyed by the data source id, in the order of the sources; `labels` holds the display names. `seconds` is the length of the window. `resetsAt` 0 means the window has not started yet. `period` names a single window (`Day`, `Week` or `Month`, e.g. Gemini, Grok and Cursor), otherwise it is `null`. All timestamps are UTC Unix seconds, not milliseconds. `usedPercent` means **consumed**, not remaining. `null` means a missing value, not zero consumption. `generatedAt` is the response time; `observedAt` is the last successful provider collection time. A fresh response timestamp does not make old provider data fresh.

`partial` indicates that only one quota window is available. Missing authentication, collection errors, or stale data produce `null` windows. Data becomes `stale` after the source’s current polling interval plus 90 seconds without successful collection (150 seconds at the normal one-minute pace). Display labels are exposed through `labels`. Provider account details, member e-mail addresses, workspace IDs and credentials are not included as separate fields; choose display labels accordingly.
