# O2P HUD

A native-looking performance overlay for the **AYN Odin 2 Portal**. No root and no Shizuku. The app uses the stock AYN `PServerBinder` helper for SurfaceFlinger FPS data and runs as a normal Android foreground service with a Quick Settings tile.

![Overlay and Quick Settings](docs/screenshots/overlay-grid.png)

## What it does

- **Presented FPS**, frame time, and 1% low from SurfaceFlinger
- **CPU load and clock**
- **GPU load and clock** for the Adreno 740 through kgsl sysfs
- **Battery %, whole-device watts, and estimated time left**
- Top-left overlay with individually selectable stats
- Custom stat order with drag handles
- **Pinch the live HUD to shrink it** (60%–100%), plus a **HUD size** slider in Settings
- Explicit **rows × columns** grid, plus a list layout
- Native **Material 3** settings surface at 16:9 landscape
- **Quick Settings tile**: tap to toggle the service, long-press for settings
- Ongoing notification with Settings and Stop actions
- Diagnostics page for checking PServer, FPS layers, GPU/battery nodes, and permissions
- Optional start on boot (off by default)

## Screenshots

| Settings · stats | Settings · overlay |
| --- | --- |
| ![Stats settings](docs/screenshots/settings-stats.png) | ![Overlay settings](docs/screenshots/settings-overlay.png) |

| Quick Settings on | Quick Settings off |
| --- | --- |
| ![Quick Settings on](docs/screenshots/quick-settings-on.png) | ![Quick Settings off](docs/screenshots/quick-settings-off.png) |

| Grid overlay | One-row strip |
| --- | --- |
| ![Grid overlay](docs/screenshots/overlay-grid.png) | ![Strip overlay](docs/screenshots/overlay-strip.png) |

| List overlay | Diagnostics |
| --- | --- |
| ![List overlay](docs/screenshots/overlay-list.png) | ![Diagnostics](docs/screenshots/diagnostics.png) |

> Screenshots were captured on an Android emulator. FPS, CPU, and GPU show `--` there because the emulator has no PServerBinder, cpuidle, or kgsl nodes. Those paths need validation on the O2P.

At 60% HUD size the same 2×3 layout becomes a thin top bar: [overlay-60.png](docs/screenshots/overlay-60.png).

## Install

1. Download `O2P-HUD-v0.1.3.apk` from `releases/v0.1.3/`.
2. Sideload it on the O2P.
3. Open **O2P HUD** and grant:
   - **Display over other apps**
   - **Usage access** (needed to find the foreground game layer for FPS)
   - **Notifications**
4. Add the tile: swipe down twice, tap the edit button, then drag **Perf overlay** into the active tiles.
5. Tap the tile to start. Long-press it to open settings.

No root, Magisk, KernelSU, or Shizuku is required on stock O2P firmware.

## Notes and limitations

- **FPS is presented FPS**, not the game engine's internal render rate. It is capped by the display refresh rate and may include system-level frame pacing.
- FPS and foreground-app detection require **Usage access** and the stock **PServerBinder** helper. Without PServer, the app still shows CPU, GPU, power, battery, and time remaining, but FPS will show `--`.
- GPU load depends on the firmware exposing kgsl nodes. The Diagnostics screen reports exactly what is readable.
- Power is **whole-device draw**, not per-game power. Time remaining is an estimate and hides while charging.
- Android owns the shade; this app can supply a standard Quick Settings tile but cannot inject a custom panel into System UI without root.
- Some system screens intentionally hide non-system overlays (for example, system Settings).
- This is v0.1.3. FPS/GPU paths are built from the known O2P/PServer approach but still need a real-device test.

## Diagnostics

Open **Diagnostics → Refresh** and share the report when reporting a problem. It includes:

- Build and Android version
- Overlay/usage/notification permission state
- PServerBinder availability and command output
- Foreground package and SurfaceFlinger layer candidates
- Latency row count and page-flip output
- CPU/GPU/battery raw readings
- Saved stat order and grid settings

## Build

Requirements:

- Android Studio with SDK 36
- JDK 17 or newer
- Android SDK Build-Tools

```bash
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`.

For a release build, create a `keystore.properties` in the project root:

```properties
storeFile=release/o2p-hud-release.jks
storePassword=...
keyAlias=o2phud
keyPassword=...
```

Then:

```bash
./gradlew assembleRelease
```

Keystores and `keystore.properties` are intentionally ignored by git. Keep the release keystore safe: future APK updates must be signed with the same key.

## Project structure

```text
app/src/main/java/com/o2phud/app/
├── MainActivity.java
├── Prefs.java
├── Metric.java
├── BootReceiver.java
├── overlay/
│   ├── OverlayService.java
│   ├── OverlayHudView.java
│   ├── MetricsEngine.java
│   └── collectors/
├── shell/
│   ├── PServerClient.java
│   └── RootLines.java
├── tile/PerfTileService.java
├── ui/StatsAdapter.java
└── util/
```

## Prior art

The no-root PServerBinder approach is used by AYN utilities and the handheld community. This project is informed by the public work of:

- **Charge Surfer** (this workspace) for the PServerBinder shell bridge
- **OdinHub** by dfdx047 (MIT) for the multi-line PServer and HUD approach
- **P.U.L.S.E.** by keiretrogaming for the broader no-root handheld tooling ecosystem
- **ClusterTune** for the PServer technique

The implementation here is independent; no GPL PULSE code was copied.

## License

MIT. See [LICENSE](LICENSE).
