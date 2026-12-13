# Sketchbook

Drawings from one person's private drawing page, on Home. The module card shows the latest drawing as its
picture (this fork's `com.gathin.tvhome.card_art`, see `launcher/.../CardArt.java`), OK opens it full screen, and
Left/Right go through older ones. While a drawing is new, the Weather add-on's Home line says so.

- Package: `io.github.jasifryx.sketchbook`
- Server: a Cloudflare Worker (not in this repo). The TV holds a read-only key; only the artist's key can post.
- Checks about once a minute while the screen is on (an ETag, so usually a 304), every 15 minutes while it's off.

## Permissions

`INTERNET` (HTTPS only, cleartext off) and `RECEIVE_BOOT_COMPLETED` (to start the checks again after a reboot).
The provider is exported without a permission, as every Home provider is: apps on the TV can read the latest drawing.

## Build and set up

```powershell
cd addons\sketchbook; .\gradlew assembleRelease
adb install -r app\build\outputs\apk\release\app-release.apk
adb shell am start -n io.github.jasifryx.sketchbook/.SketchActivity --es url https://<worker> --es key <view key> --es from <name>
```

Never commit the URL or the key. Press Home and answer Show on the card prompt.
