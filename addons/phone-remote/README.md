# Phone Remote

A private page for a phone on the home Wi-Fi: open TV apps, switch the display input (LG signage, RS-232C over
TCP 9761), night or day settings now (through the Night Mode add-on), display volume and mute, the d-pad, OK,
Back, Home and play/pause. Add it to the phone's home screen.

- The server runs inside an accessibility service on port 8780. It answers only callers with private (LAN)
  addresses, and only under a random 128-bit path made on first use: the page's link is the key. The TV screen
  shows the link; "New link" (OK twice) replaces it.
- No events are read and nothing on screen is inspected: the service only sends global actions (d-pad, Back).
- Night/Day goes to Night Mode's `NOW` receiver, guarded by a signature permission: both add-ons must be signed
  with the same key. Install Night Mode first.

## Install

```
gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell appops set io.github.jasifryx.phoneremote SYSTEM_ALERT_WINDOW allow
adb shell settings put secure enabled_accessibility_services "<existing>:io.github.jasifryx.phoneremote/.RemoteService"
adb shell am start -n io.github.jasifryx.phoneremote/.MainActivity --es host <display ip> --es set_id 01
```

Append to the existing `enabled_accessibility_services` value; never replace it. The display address is optional:
without it the add-on searches the /24 network for port 9761.
