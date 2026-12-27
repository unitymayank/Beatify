# Automix analysis server — client contract (v1)

The Android client (`ServerAutomix.kt`) optionally asks a listener-run
server for track analysis. It is **off by default**; the Beatify server URL
(`https://beatify-automix-server.onrender.com`) is prefilled in settings so enabling is one tap, and it can be changed to your own server. No data is sent while off, and on-phone analysis always remains the fallback.

## Endpoints the server must provide

### `GET /analysis/{track_id}`

- `200` with the analysis JSON below when the track is cached.
- `404` when it is not. Any other status is treated as failure.
- Must answer within **4 seconds** (client timeout) or the client gives up
  for this attempt.

### `POST /analyze`

Multipart form:

- `track_id` — text, the client's track id.
- `audio` — the complete audio file (client caps uploads at 25 MB and only
  uploads on unmetered networks while the setting is on).

Returns `200` with the analysis JSON. Client timeout **45 seconds**, so the
server should analyze synchronously within that budget or the client will
fall back to on-phone analysis (a later lookup may still hit the cache).

## Analysis JSON

```json
{
  "version": 1,
  "track_id": "abc123",
  "duration": 200.0,
  "bpm": 120.0,
  "beat_interval": 0.5,
  "beat_confidence": 0.9,
  "beats": [0.5, 1.0, 1.5],
  "downbeats": [0.5],
  "phrase_boundaries": [0.0, 30.0],
  "sections": [{"start": 0.0, "end": 30.0, "label": "intro"}],
  "first_beat": 0.5,
  "key": "C major",
  "key_confidence": 0.8,
  "audible_start": 0.2,
  "pickup": 0.5,
  "intro_end": 12.0,
  "content_end": 198.0,
  "outro_start": 185.0,
  "mix_in": 0.5,
  "mix_out": 190.0,
  "mix_in_candidates": [{"time": 0.5, "score": 0.9, "type": "phrase"}],
  "mix_out_candidates": [{"time": 190.0, "score": 0.9, "type": "phrase"}],
  "energy_curve": [{"time": 0.0, "energy": 0.2}],
  "vocal_activity": [0.1],
  "vocal_probability": 0.7,
  "loudness": -9.5,
  "confidence": 0.9
}
```

Rules:

- `version` must be `1`; `track_id` must echo the requested id; `bpm` must
  be within 40–220. Anything else is rejected as no evidence.
- All times are seconds on the track timeline. Unknown fields are ignored,
  missing fields degrade gracefully, so the server may add fields freely.
- `vocal_activity` is only used when its length matches `energy_curve`.
- Keep responses under 512 KB (round curves; the planner cannot tell).
- Cache by `track_id`: repeat lookups should be instant and free.

## Privacy / data behaviour (client side, already implemented)

- Disabled or no URL set: nothing is sent.
- Lookup sends only the track id.
- Audio uploads only after a lookup miss, only while enabled, only on an
  unmetered network, complete files only (never a partial stream).
- The server should not retain uploaded audio after analysis; cache only
  the analysis JSON.
