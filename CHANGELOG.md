# Changelog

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
