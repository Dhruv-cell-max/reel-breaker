# ReelGuard analysis service (optional)

Turns a few weeks of daily totals into plain observations and, at most, a suggestion to **lower** the
limit. It keeps nothing: each request is processed in memory, with no database and no request
logging. The app works fully without it.

## Run it

Node 20 or newer, no dependencies:

```sh
npm start        # listens on 0.0.0.0:8787 (set PORT to change)
npm test
```

The app only talks to **HTTPS** addresses, so put the server behind a TLS proxy or a host that
provides HTTPS.

Or deploy to Cloudflare Workers (needs your own account):

```sh
npm run deploy   # npx wrangler deploy, using wrangler.toml
```

Your host or proxy may keep its own access logs (IP address, time). Check its settings.

## Connect the app

In ReelGuard open **Settings → Online analysis**, enter the service's base URL (for example
`https://reelguard-analysis.example.workers.dev`), and turn it on. To ship a build with a default
address, set `reelguard.analysisEndpoint` in [`gradle.properties`](../gradle.properties).

## API

`GET /health` returns `{"ok": true}`.

`POST /v1/analyze` (JSON, at most 64 KB):

```json
{
  "schemaVersion": 1,
  "currentAllowanceMinutes": 30,
  "days": [
    {
      "daysAgo": 1,
      "weekday": 1,
      "usedMinutes": 18,
      "allowanceMinutes": 30,
      "limitReached": false,
      "sessions": 3,
      "longestSessionMinutes": 9,
      "blockedAttempts": 0,
      "increaseRequests": 0,
      "increasesGranted": 0,
      "reductions": 0
    }
  ]
}
```

`days` holds at most 31 entries; `weekday` is 1 (Monday) to 7. There are no dates, names,
identifiers or anything the user typed.

Response:

```json
{
  "schemaVersion": 1,
  "observations": [{ "title": "…", "detail": "…" }],
  "suggestion": { "minutes": 25, "rationale": "…" },
  "checkpointExtraPauseSeconds": 0
}
```

`suggestion` is `null` unless there are at least five recent days of data. It is never more than a
quarter below the current limit, and the app ignores any suggestion that is not lower.
`checkpointExtraPauseSeconds` (0, 30 or 60) lengthens the in-app pause after repeated requests to
raise the limit.

Errors are `{"error": "…"}` with status 400, 404, 405, 413 or 500.

The rules are in [`src/analyze.js`](src/analyze.js). They are simple, deterministic heuristics, not a
model.
