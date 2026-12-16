# Changelog

## v0.1.3 — FPS recovery after app switches

- Re-resolve the foreground app's SurfaceFlinger layer when returning from another app or from HUD settings
- Treat any sample without a valid FPS as unhealthy, so a half-dead layer can't pin FPS to `--`
- Switch layers and re-list layers after 2 bad samples instead of 5
- Retry layer resolution every 1.5 seconds when no layer is found
- Clear cached foreground/layer state when the overlay is shown again after being hidden
- Fix PServer shell wrapper permanently disabling itself after one transient command failure
- Re-acquire the PServerBinder service if its binder dies instead of keeping a dead handle

## v0.1.2 — HUD resize

- Pinch the live HUD with two fingers to shrink it (60%–100%)
- HUD size slider in Settings → Stats → Layout
- Scales text, padding, spacing, corner radius, and overlay width together
- Default remains 100%, so existing layouts are unchanged
- Pinch and drag/long-press are arbitrated so they don’t fight each other
- Size is saved and applied after service restarts

## v0.1.1 — FPS stability patch

- Keep the last valid FPS/frame-time/1% low for up to 3 seconds while the foreground package or SurfaceFlinger layer is being re-resolved
- Keep the last foreground package through transient UsageStats gaps
- Delay layer switching from 3 to 5 stale samples to avoid unnecessary FPS dropouts
- Cache the launcher package name once instead of resolving it every second
- Do not fall back to whole-display page flips while a game layer is known but temporarily stalled

## v0.1.0 — first build

- Native 16:9 Material 3 settings surface for the O2P
- Top-left performance overlay with:
  - Presented FPS, frame time, and 1% low
  - CPU load and clock
  - GPU load and clock
  - Power draw, battery %, and estimated time left
- Per-stat toggles and drag-to-reorder
- Explicit rows × columns grid (1–5 rows, 1–6 columns) and list layout
- Quick Settings tile with active/inactive state; tap to toggle, long-press for settings
- Ongoing foreground-service notification with Settings/Stop actions
- Optional start on boot
- Diagnostics page for PServer, SurfaceFlinger layers, GPU/battery nodes, and permissions
- Gauge app icon, tile icon, notification icon, and monochrome themed icon
- No root and no Shizuku; uses the stock AYN PServerBinder helper

### Known limitations

- FPS and foreground-app detection require Usage access plus PServerBinder. Without PServer, FPS shows `--`.
- GPU load depends on the firmware's kgsl nodes.
- Presented FPS is not the game engine's internal FPS.
- Power is whole-device draw, not per-game power.
- System Settings can hide non-system overlays.
- The O2P hardware data paths still need validation on a real unit.
