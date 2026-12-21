<p align="center">
  <img src="assets/icon-circle.png" alt="O2P HUD icon" width="128" />
</p>

# O2P HUD

An **OLED Friendly HUD** for the **AYN Odin 2 Portal**. No root needed: it runs like an Android service with a Quick Settings tile, a foreground notification, and a draggable performance HUD over games — with a full-screen OLED-black settings UI and slow pixel-shift built to help prevent OLED burn-in.

- **Stats:** presented FPS, frame time, 1% low, CPU load/clock, GPU load/clock, whole-device power draw, battery %, and estimated time left.
- **Responsive FPS:** FPS, frame time, and 1% low poll at **10 Hz (100 ms)** over a 500 ms window; CPU, GPU, battery, and power stay at 1 Hz. FPS is shown as a zero-padded **3-digit** value (`000`–`120`, clamped at 120 Hz) that sweeps smoothly between targets, with a **12-segment LED tach** under the value (10 fps per segment, 0–120). The leading segment fills with the sweep, completed segments flash briefly, and drops drain smoothly. The label and value stay in the same place as every other stat.
- **Item spacing:** **Horizontal spacing** (0–32 dp, default 0 dp) sets real gaps between Grid columns — 0 dp packs columns tight and each dp visibly spreads them apart (columns are sized to their widest item and the HUD widens with them). **Vertical spacing** (0–32 dp, default 10 dp) sets the gap between Grid rows / List items. Sliders live in **Layout & appearance**, update the HUD live, scale with HUD size, and Horizontal is disabled in List layout.
- **Natural snapping:** magnetic drag plus a **Snap** button in the Position row. Slots include top-center, bottom-center, four corners, left/right-middle, and screen center — offered when enough negative space remains around the HUD. Wide bars prefer top-center, tall vertical strips and lists prefer side-middle (remembering your last chosen side, default left), and compact grids prefer the nearest corner or center. Snapped HUDs auto re-snap when shape, size, or spacing changes; free drags stay where you put them. Glides in ~180 ms with 16 dp edge margins.
- **Burn-in protection:** OLED Friendly HUD slowly shifts the HUD within ±4 dp on a 5×5 grid (2 dp per step, every 30 seconds) so static labels and borders don’t sit on the same OLED pixels. Pauses while dragging, pinching, or when the floating settings panel is open. On by default in **Overlay → Burn-in protection**.
- **Layout:** exact rows × columns grid (1–5 rows, 1–6 columns) with manual steppers and Fit, list layout, per-stat toggles, and drag-to-reorder.
- **Resize:** pinch the live HUD with two fingers, or use the HUD size slider.
- **Quick HUD opacity:** the first card in Stats. **Basic** mode moves HUD container + text together with one slider; **Advanced** splits them into Container opacity and Text opacity. Live percentage readouts and real-time HUD preview while dragging. Settings panel opacity lives under **Layout & appearance**.
- **Floating settings:** long-press the HUD to open a compact tabbed floating panel while your game keeps running behind it. The HUD stays visible and updates in real time, but the panel’s size and position stay fixed while open so controls never move under your finger; placement is recalculated when you reopen it (for example beside a tall vertical HUD). Launcher icon always opens the full-screen settings UI.
- **OLED full-screen UI:** the full settings app uses a true-black theme so empty pixels are off on OLED.
- **Tiling:** Quick Settings tile (`Perf overlay`) toggles the service; long-press the tile opens settings.
- **Diagnostics:** in-app report for PServerBinder, SurfaceFlinger layers, GPU/battery nodes, and saved preferences.

No root, Magisk, KernelSU, or Shizuku is required on stock O2P firmware.

![O2P HUD running over a game](docs/screenshots/hero.png)

## Install (no root, no ADB, no PC)

1. Download the latest APK from the [GitHub Releases](../../releases/latest) page and install it (allow "Install unknown apps" if prompted).
2. Open **O2P HUD** and grant:
   - **Display over other apps**
   - **Usage access** (needed to find the foreground game layer for FPS)
   - **Notifications**
3. Add the tile: swipe down twice, tap the edit button, then drag **Perf overlay** into the active tiles.
4. Tap the tile to start. Long-press the tile (or tap the notification) to open full settings.
5. With the HUD on screen: drag to move, pinch with two fingers to resize, long-press to open the floating settings panel.

## Permissions

- **Display over other apps:** draws the HUD and the floating settings panel.
- **Usage access:** identifies the foreground app for FPS. Without it, CPU/GPU/power/battery still work, but FPS shows `--`.
- **Notifications:** persistent foreground-service notification (Android 13+).
- **Boot/foreground service:** declared at install; optional "Start overlay on boot" is off by default.
- No accessibility service and no root access are used.

## Notes and limitations

- **FPS is presented FPS**, not the game engine's internal render rate. It is capped by the display refresh rate and may include system-level frame pacing.
- FPS requires the stock **PServerBinder** helper on AYN firmware. Without it, CPU, GPU, power, battery, and time remaining still work, but FPS stays `--`.
- GPU load depends on firmware exposing the kgsl nodes. **Diagnostics** reports exactly what is readable.
- Power is **whole-device draw**, not per-game power. Time left is an estimate and shows `Charging` while externally powered.
- Android owns the Quick Settings shade; the app can supply a standard tile but cannot inject a custom panel into System UI without root.
- Some system screens intentionally hide non-system overlays (for example, system Settings). Returning to the game re-resolves the FPS layer.
- **Basic** opacity mode drives container and text together; switch to **Advanced** to split them. Panel opacity sliders affect only the floating panel, not the full-screen app.
- The floating panel keeps its size and position while open; if the HUD grows behind it during a live edit, the panel stays usable and the HUD updates behind it. Close and reopen the panel to reposition it around the new HUD shape.
- **Snapping:** tall vertical strips/list HUDs remember the last side you snapped to (left-middle or right-middle); if you have never chosen a side, they default to left-middle. Horizontal spacing does not apply to List layout. If a HUD is too large to leave enough negative space at a slot, that slot is skipped and Snap falls back to top-left.
- **Burn-in protection** reduces OLED burn-in risk by moving the HUD over time, but no software setting can guarantee zero burn-in. Static content outside the HUD (game UI, system bars) is not affected by this app.
- Target device is the AYN Odin 2 Portal. Other AYN Odin devices may work if they expose the same PServerBinder and sysfs layout.

## Diagnostics

Open **Diagnostics → Refresh** and share the report when reporting a problem. It includes:

- Build and Android version
- Overlay/usage/notification permission state
- PServerBinder availability and command output
- Foreground package and SurfaceFlinger layer candidates
- Latency row count and page-flip output
- CPU/GPU/battery raw readings
- Saved stat order, grid, appearance mode, opacity, spacing, scale, snap slot, and burn-in settings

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
│   ├── FpsLedTachView.java
│   ├── SettingsPanelWindow.java
│   ├── MetricsEngine.java
│   └── collectors/
├── shell/
│   ├── PServerClient.java
│   └── RootLines.java
├── tile/PerfTileService.java
├── ui/
│   ├── SettingsController.java
│   └── StatsAdapter.java
└── util/
```

## Prior art

The no-root PServerBinder approach is used by AYN utilities and the handheld community. This project is informed by the public work of:

- **Charge Surfer** for the PServerBinder shell bridge
- **OdinHub** by dfdx047 (MIT) for the multi-line PServer and HUD approach
- **P.U.L.S.E.** by keiretrogaming for the broader no-root handheld tooling ecosystem
- **ClusterTune** for the PServer technique

The implementation here is independent; no code from P.U.L.S.E. was copied.

## Releases

Download the latest APK from the [GitHub Releases](../../releases/latest) page. Release APKs are hosted as GitHub release assets; the signing keystore is kept private and not committed to this repo.

## License

[GNU General Public License v3.0](LICENSE) (GPL-3.0).

You are free to use, modify, and share this app. If you distribute a modified version, it must remain open source under GPL-3.0 and include its source code. You may not turn it into a proprietary or closed-source resale product.
