# Timely

**Reminders, calendar and maps in one app — and it tells you when to leave.** Timely is an Android planner with a greyscale interface. Type a reminder the way you'd say it, see your day on a timeline, and get turn-by-turn directions that show which lane to be in.

![Timely welcome, Today, Calendar and Focus with sample data](docs/design/greyscale-preview.jpg)

## Install

For the published demo, open [Releases](../../releases) on an Android 8.0+ phone. To try this branch alongside the demo, use the ARM64 preview command below. **Timely Preview** has separate local data and permissions.

## Getting started

During setup, choose **Find calendars** to pick individual Google, Samsung, Outlook or other calendars already synced to Android. Timely reads them without writing changes back. You can also subscribe to an ICS or webcal feed. Skip any step and revisit calendars from the Calendar toolbar.

- **Today** has an alarm clock beside the profile button. Choose a time, optional label and repeating weekdays. Enable notifications and exact alarms when requested. Allow full-screen alarms for lock-screen controls on Android 14 and newer. Ringing alarms use alarm volume, vibrate, and stop after ten minutes. Snooze adds nine minutes.
- **Map** lets you set Home, Work and custom bookmarks from a search, current position or a long press. Search accepts coordinates in latitude, longitude order. Suggestions use Photon. Submitting a search adds Nominatim matches. Search text and location bias go to public map services. Directions and travel estimates also require network access.
- **Driving** shows lane arrows and speaks the lane choice with Android text-to-speech when the route supplies recommendations. The route preview indicates coverage. Lane and voice availability depend on road data and the phone's English speech engine. Always follow road signs.
- **Focus → App limits** lets you select apps to pause using weekday hours (including overnight) or a radius around a saved place. Create multiple rules to combine schedules and places. The optional Accessibility service checks app package names on window changes and sends you Home during an active rule. It cannot read screen contents. Disable it in Android Accessibility at any time. Android may restrict this setting for sideloaded apps. This is a voluntary focus aid and can be bypassed.
- Place rules store a snapshot of the chosen pin. They require precise location, background access and Google Play services. Android can delay geofence updates. Edit the rule to move a pin. App limits and the Pomodoro timer are independent.

## On-device model

The APK includes the Apache-licensed, quantized **all-MiniLM-L6-v2** sentence encoder. No account, token, model download or cloud inference is required. It classifies English entries against example phrases, helps distinguish appointments from reminders, and suggests time slots for Auto-plan. The date parser, schedule checks and travel calculations run separately. The editor asks you to confirm new appointments. Uncertain inputs fall back to the usual planner.

Model provenance, hashes and license are in [assets/minilm](app/src/main/assets/minilm/NOTICE.txt). You can turn off local AI or import an optional compatible Gemma file in Settings. Existing imported bundles remain usable.

## What it does

- **Quick add, Samsung Reminder style:** type “Call mum tomorrow 6pm” or “Pay rent on the 1st every month”. The date is read as you type. Tap Time, Place, Repeat, Image or Checklist for the rest.
- **Place reminders:** remind me when I arrive at, or leave, a place.
- **Leave on time:** for anything with a place, Timely measures the trip from where you are (live GPS + Valhalla routing), adds your buffer and a rush-hour margin, and alerts you “Leave in 15 min” and “Leave now”, each with a Navigate button. It re-checks every 15 minutes, then every 5 as departure nears.
- **Navigation with lane guidance:** MapLibre maps, Ferrostar turn-by-turn, and a lane bar that highlights which lanes to use before each turn.
- **Calendar:** month, week and day views. Pulls in your phone's calendars or any `.ics` feed.
- **Auto-plan:** fits your backlog into today's free gaps, with a preview before anything moves.
- **Focus:** a Pomodoro timer with on-device focus sounds, linked to the block you're working on.
- **Habits, insights, CSV export, morning kickoff and evening wrap-up.**

## Built with

Kotlin, Jetpack Compose, Room and WorkManager.

- Maps: [MapLibre Native](https://github.com/maplibre/maplibre-native) with [OpenFreeMap](https://openfreemap.org) tiles (© OpenStreetMap contributors)
- Routing and lanes: [Ferrostar](https://github.com/stadiamaps/ferrostar) on [Valhalla](https://github.com/valhalla/valhalla) (public server `valhalla1.openstreetmap.de` by default; change it in Settings)
- Liquid glass: [Backdrop](https://github.com/Kyant0/AndroidLiquidGlass) by Kyant0
- Type: [Geist and Geist Mono](https://github.com/vercel/geist-font)
- Design spec: [`docs/design/DESIGN_SPEC.md`](docs/design/DESIGN_SPEC.md)

## Build it yourself

```bash
git clone https://github.com/bachjae/Timely.git
cd Timely
./gradlew assembleDebug
./gradlew assembleDebug -PtimelyPreview=true  # Optional ARM64 preview, separate app and data
./gradlew recordRoborazziDebug   # unit tests + screenshots in app/build/screenshots
```

The APK lands in `app/build/outputs/apk/debug/`. Every push runs CI; pushing a `v*` tag publishes a release APK.
