# Timely

**Reminders, calendar and maps in one app — and it tells you when to leave.** Timely is a dark, greyscale, liquid-glass Android app. Type a reminder the way you'd say it, see your day on a timeline, and get turn-by-turn directions that show which lane to be in.

## Install

Grab the latest APK from [Releases](../../releases) on an Android 8.0+ phone and open it. Builds are demo pre-releases for now.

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
./gradlew recordRoborazziDebug   # unit tests + screenshots in app/build/screenshots
```

The APK lands in `app/build/outputs/apk/debug/`. Every push runs CI; pushing a `v*` tag publishes a release APK.
