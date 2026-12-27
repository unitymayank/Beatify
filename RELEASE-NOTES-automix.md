# Beatify v1.49.0 — Automix upgrade

## What's new

- **Standard / Pro beat model choice** (Settings → Automix): Standard is the
  original Beat This! final0 int8 model (~23 MB download); Pro is the same
  model at full precision (~83 MB download). Neither is inside the APK — both
  are optional downloads, verified by size and SHA-256. If the selected model
  is missing or fails, the other downloaded model is used; with neither,
  transitions fall back to plain crossfades. Playback never stops.
- **Smarter transition planner**: proper Camelot-wheel key compatibility
  (relative major/minor no longer counts as a clash), bass swap timed to the
  actual kick, shorter overlaps on big energy jumps, and less time spent
  riding heavily tempo-stretched vocals.
- **Optional server automix analysis** (Settings → Automix, off by default):
  the Beatify analysis server (`https://beatify-automix-server.onrender.com`) is already filled in, so just turn it on; you can also point the app at your own free analysis server (see `automix-server/`).
  The app first asks the server cache by track ID only; audio is uploaded
  only on Wi-Fi/unmetered networks when the server has no analysis yet, and
  the server deletes audio after analysis. Server results (beats, sections,
  phrases, vocal segments, key, mix cues) merge over on-phone analysis.
  Current + next track are prefetched in the background, a sleeping free
  server is woken with one health ping, and any server failure silently
  leaves on-phone analysis in charge. Includes a "Test server connection"
  button in Settings.

## Honest limits

- Standard vs Pro is the same model compressed vs full precision: most songs
  will sound the same; hard songs may align slightly cleaner with Pro, which
  is slower and heavier. The audible improvement is expected mainly from the
  planner changes and server structure/vocal analysis.
- Server section labels and vocal detection are heuristics, not a trained
  structure model; boundaries are more reliable than labels.
- Free hosting sleeps: the first analysis after idle can take about a
  minute; cached tracks are instant.
- Pro model needs the ONNX Runtime AAR rebuilt with the added operators
  (ConstantOfShape, Equal, Where in `native/onnxruntime/required_operators.config`)
  before it can open; until then it falls back to Standard.

## Release checklist (maintainer)

1. Rebuild ONNX Runtime AAR via opconfig.py with all three models
   (Standard, Pro, vocals) so Pro actually opens.
2. Build release APK (compileSdk 36, JDK 17), run unit tests
   (`ServerAutomixTest`, `AutomixModelsTest`, `AdvancedAutomixPlannerTest`).
3. Tag `v1.49.0` and attach the APK. Standard + vocals models download
   from the repository assets at this release tag (upstream mechanism);
   the Pro weights download from their published Hugging Face conversion.
   No model release assets are needed.
4. Phone-test: model download/select/delete, server toggle + test connection,
   cache hit, cache miss upload on Wi-Fi, server down fallback, metered
   network no-upload, listen to transitions.
5. Version verified 2026-12-27: based on the v1.48.21 release tree
   (versionName 1.48.20, code 100 in-tree) → 1.49.0, code 101. Note
   origin/main (1.44.0) is behind the release tags; do not release from
   main without merging this line first.
