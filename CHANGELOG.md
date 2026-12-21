# Changelog

## v0.2.0 — FPS LED tach, true horizontal spacing

- FPS now always displays **three zero-padded digits** (`000`–`120`, clamped at 120 Hz) with tabular numerals and a reserved 3-digit width, so the FPS cell never shifts
- New **12-segment LED tach** integrated into the FPS cell (option G from the previews):
  - 12 rounded ticks, 10 fps each, spanning 0–120 fps
  - **Grid:** sits directly beneath the 3-digit value, same width as the 3-digit block; **FPS** label and value stay exactly where they were
  - **List:** sits directly beneath the right-aligned FPS value; label stays left, value stays right-aligned
  - Leading segment fills smoothly with the swept FPS value; each newly completed segment flashes briefly brighter and then settles to light blue; falling FPS drains smoothly
  - Lit count matches `round(fps / 10)` at rest (`047` → 5, `081` → 8, `100` → 10, `120` → 12); unavailable `--` shows the unlit track only
  - Scales with HUD size and respects Text opacity
- **Horizontal item spacing reworked** in Layout & appearance:
  - Grid columns are now sized to their own widest item instead of stretched across a fixed-width bar, so **0 dp packs items tightly** and every added dp becomes a real, visible gap between columns (0–32 dp)
  - HUD width is content-driven (`padding + columns + gaps`), capped at 92% of the screen / 16 dp snap margins
  - Vertical spacing behavior is unchanged

## v0.1.9 — Spacing, natural snapping, stable whole-number FPS

- FPS value now displays **whole numbers only** and reserves a fixed 3-digit width so double/triple-digit changes never shift layout
- Smooth 10 Hz target sweep continues internally; text only updates when the rounded integer changes
- **Removed the FPS timeline graph** setting and feature entirely
- New **Item spacing** sliders in Layout & appearance:
  - **Horizontal spacing**: 0–32 dp (default 0 dp) between Grid columns; disabled in List layout; widens the HUD up to the 92% cap so cells keep their width
  - **Vertical spacing**: 0–32 dp (default 10 dp) between Grid rows and List items
  - Live `dp` readouts, live HUD preview, saved prefs, reset defaults; gaps scale with HUD size
- New **natural snapping**:
  - Slots: top-center, bottom-center, four corners, left-middle, right-middle, screen center, plus free dragging
  - **Magnetic drag**: releasing within 48 dp of an eligible slot glides the HUD into place; otherwise stays free
  - **Snap** button in the Position row picks the best slot for the current shape: wide bars → top-center, tall vertical strips/lists → side-middle, compact grids → nearest corner/center
  - Tall strips remember the **last chosen side** (left/right middle), defaulting to left-middle if never chosen
  - Slots only offered when enough negative space remains around the HUD (16 dp fixed edge margins)
  - **Auto re-snap** when rows/columns/layout/size/spacing change: snapped HUDs stay glued or glide to the natural slot for the new shape; free HUDs stay put
  - ~180 ms ease-out glide; burn-in pauses during glide and resumes around the snapped anchor
  - Position row shows the current slot (`Top center`, `Left middle`, `Free`, etc.); snap state persists across restarts; Snap disabled while service is stopped
- Diagnostics reports gap values and snap slot

## v0.1.8 — 10 Hz FPS, smooth sweep, inline timeline

- FPS, frame time, and 1% low now poll at **10 Hz (100 ms)**; CPU, GPU, battery, and power remain at 1 Hz
- FPS averaging window shortened to 500 ms (falls back to 1 s if too few frames arrive) for a snappier target value
- Displayed FPS value now **sweeps smoothly** between 10 Hz targets:
  - Lightweight exponential follower (~90 ms time constant, no overshoot) refreshed at up to ~30 fps
  - First sample initializes directly; `--` resets immediately; animation stops when HUD is hidden or detached
  - Frame time and 1% low continue updating at poll rate without tweening
- Reduced 10 Hz overhead:
  - UsageStats foreground-package lookup throttled to ~0.9 s
  - 1% low recomputed about once per second and cached between ticks
- FPS timeline graph redesigned:
  - Short **10-second** window (100 samples at 10 Hz)
  - Fixed **0–120 fps** vertical scale, clamped, no auto-zoom, no axes/labels
  - Now lives inside the FPS cell beside the counter in both Grid and List layouts instead of a full-width strip underneath
  - Scaled with HUD size with a minimum size lock (~26×14 dp) so it stays readable at 60% HUD size
  - Same **Layout & appearance → FPS timeline graph** toggle (off by default)

## v0.1.7 — 5 Hz FPS and optional FPS timeline

- FPS, frame time, and 1% low now sample at **5 Hz (200 ms)** for a more responsive, connected readout
- CPU, GPU, battery, and power stay at **1 Hz** and are cached between fast ticks
- Notification updates use wall-clock 5-second timing; layer-health timeout is time-based so faster polling doesn’t make layer switching eager
- New optional **FPS timeline graph** toggle in **Layout & appearance** (off by default, reset turns it off)
  - Thin full-width sparkline under the stats, 16 dp tall scaled with HUD size
  - Rolling 60-second window (300 samples at 5 Hz), newest on the right
  - Auto-scales with a minimum 15 fps span so peaks and valleys are readable without magnifying 1-fps jitter
  - Breaks cleanly on `--` gaps, pauses, and layer resets; no axes or labels
  - Faint area fill, respects HUD text opacity and size
  - Appears only while the FPS stat is selected
- Diagnostics reports the FPS timeline toggle

## v0.1.6 — Floating panel polish and quick opacity

- Removed confusing row/column preset chips; manual Rows/Columns steppers and Fit remain
- Quick **HUD opacity** card at the top of Stats in both the floating panel and full-screen settings
  - Basic: one slider moves HUD container + text together
  - Advanced: expands into Container opacity and Text opacity
- Settings panel opacity controls moved to the set-and-forget **Layout & appearance** card
- Floating settings panel redesigned with its own compact layout:
  - Top tab strip (Overlay, Stats, Permissions, Diagnostics) with Full settings and Done in one row
  - Single-column responsive Stats page; no squeezed side-by-side columns on high-density screens
  - HUD opacity stays visible above the fold without scrolling
- Panel size and position are fixed once opened; HUD changes update live behind it without moving or reflowing controls
- Panel placement is recalculated on reopen, so a tall vertical HUD gets a clean side-by-side panel
- Full-screen Stats keeps the two-column layout with the quick HUD opacity card first and no presets

## v0.1.5 — OLED Friendly HUD: burn-in protection

- Slow HUD pixel-shift for OLED burn-in protection: ±4 dp bounded drift on a 5×5 grid, 2 dp per step every 30 seconds
- Burn-in protection toggle in Overlay settings (on by default); disabling immediately returns the HUD to its anchor
- Shifting pauses while dragging, pinching, when the HUD is hidden/screen is off, or while the floating settings panel is open
- Drag-drop and pinch resize rebase the anchor at the current visual position with no jump; offsets are clamped on-screen
- Diagnostics reports burn-in setting, offset, and step
- Toolbar subtitle and README/GitHub description updated to “OLED Friendly HUD”

## v0.1.4 — Floating settings, split opacity, OLED UI

- Long-press the HUD to open settings as a floating overlay panel while the game keeps running
- HUD stays visible and updates live while dragging sliders
- Separate container and text opacity for the HUD and for the floating settings panel
- Basic mode links each opacity pair into one slider; Advanced mode splits container and text
- Panel container/text opacity sliders tune the floating panel's look without affecting the full-screen app
- All sliders labeled with live percentage readouts
- Standard full-screen settings uses a true-black OLED theme (pure black surfaces, black bars/splash, no dynamic surface tinting)
- Launcher icon always opens the full-screen settings UI; floating panel is only available from the live HUD
- Shared settings controller between the full-screen app and the floating panel
- GPL-3.0 license, app icon assets, refreshed README and screenshots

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
