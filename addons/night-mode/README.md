# Night Mode

Switches an LG signage display (webOS signage, such as the SM5D) to night settings in the evening and back in the
morning, from the Streamer, over LG's RS-232C commands on TCP 9761 (the display's network control). No PC needed.

- At the night time (9:30 PM by default) it sends the night picture mode and volume (6).
- The first time the display is on after the morning time (4:00 AM by default) it sends the day picture mode and
  volume (50). Turning the display off and on during the evening keeps the night settings.
- If the display is off when a change is due, it tries again each minute and right after the screen turns on.
- Changes made by hand in between are left alone: each switch is sent once.

## Setup

1. `gradlew assembleRelease`, then `adb install -r app/build/outputs/apk/release/app-release.apk`.
2. Give it the display's address (kept out of the source):
   `adb shell am start -n io.github.jasifryx.nightmode/.MainActivity --es host <display ip> --es set_id 01`
3. Picture modes are read off the display, since LG's `dx` codes differ between models: set the display to the
   night mode by hand (e.g. Expert), open Night Mode and press OK on **Night picture**; do the same with the day
   mode (e.g. General) on **Day picture**. Until a picture is saved, only the volume changes.

The other rows change the times (◀ ▶, 15 minute steps), the volumes, and send either set now to test.

## Permissions

Internet (local network only, to the display), a foreground service for the clock and screen-on events, and start
at boot. Nothing leaves the home network.
