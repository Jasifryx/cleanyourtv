Claude Code reads this file. The guide for every coding agent in this repo is AGENTS.md, imported below.

@AGENTS.md

## This fork (Jasifryx/cleanyourtv): one Google TV Streamer at home

This fork runs on the owner's Google TV Streamer (kirkwood, Google TV 14, 32-bit `armeabi-v7a` only). The
fork is public: keep IPs, Wi-Fi names and account details out of commits. Local notes, the change log and
the theme folders in use live outside the repo on the owner's PC (`A:\TV\`).

### Connect

- Use Google's adb from the Android SDK (`%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`), not `adb_shell`:
  Wireless debugging is TLS. Set `TV_ADB_BINARY` to that path and `TV_HOST` to `<tv ip>:<port>` for `tools/`.
- The owner turns on Wireless debugging and gives the port (it changes each time). Pair only if `adb connect` fails.
- Build with a JDK 17-22 (`JAVA_HOME`; the system Java is too new). Add-ons need `local.properties` with `sdk.dir`.

### Install

- Launcher, always this way: `launcher\build-and-install.ps1 -TvHost <tv ip>:<port> -StockLauncher none -HomeKeyService`.
- Theme: copy a folder from `themes/` to `A:\TV\themes\<name>-jase`, keep the keys below, push with `tools\theme.ps1`.
- Add-on: `gradlew assembleRelease` in `addons/<name>`, then `adb install -r`, or its own install script when it
  grants permissions. The owner presses Show card on the TV.

### Keys every theme copy keeps

- `stock_home_redirect`: `com.google.android.apps.tv.launcherx` (the Home button reaches this launcher).
- `app_keys`: `KEYCODE_BUTTON_3` (YouTube) TizenTube, `KEYCODE_BUTTON_4` (Netflix) Nuvio,
  `double:KEYCODE_BUTTON_3` Spotify. `double:` is this fork's addition (HomeKeyService, 350 ms).
- `game_day`: `io.github.sumyabazar1.weather` (the Home line: now playing, then the weather). Its `MediaWatcher`
  notification listener is enabled with `cmd notification allow_listener`; re-run that after a reinstall.
- `app_library`, `library_button`, `show_library_pill`: on. The owner arranges the dock on the TV: leave it.

### Add something to Home

- A tile: an add-on with a module card (`docs/modules.md`).
- A live line of text: publish rows through the `game_day` slot (`docs/modules.md`, "Game Day"). In this fork a
  row with `start_ms` 0 is a status line, `top_line` over `word`, no countdown; `end_ms` expires it. The
  Weather add-on's `HomeLineProvider` is the example to copy. Only one package can hold `game_day`, so add new lines as rows in the Weather add-on's provider.

### Photo Prints album

- This fork's Photo Prints syncs a Google Photos shared-album link once a day (`AlbumSync`, reads the public page).
  Set the link over ADB with `am start ... SlideshowActivity --es album <link>`; never commit the link.

### Never

- Disable `com.google.android.apps.tv.launcherx`, `com.google.android.tungsten.setupwraith` or
  `com.google.android.audioproxy`: setupwraith owns the saved Wi-Fi on this unit, and casting breaks.
- Change the launcher package name (`com.gathin.tvhome`): add-ons find it by that name.
- Map `KEYCODE_MACRO_1` (the star) in `app_keys`: launcherx's favorite-app shortcut opens RetroBat with it.
- Expect Mute or volume to reach the Streamer: the remote sends them to the display.
- Trust an injected key for a helper-handled button: the owner presses the real remote.
- Leave Wireless debugging on at the end: remind the owner to switch it off.
