# Timely

**A daily planner that plans the day for you.** Timely is an Android app that takes your to-do list and turns it into a realistic timeline: hard tasks go where your focus is sharpest, travel time is blocked out before anything with a location, and nothing overlaps. Timmy, a hamster who reacts to how your day is really going, keeps you on track.

## Install

Grab the latest APK from [Releases](../../releases) on an Android 7.0+ phone and open it. Builds are demo pre-releases for now.

## What it does

- **Auto-schedule:** tap once and Timely slots your backlog into the open gaps of the day. Deep work lands in the morning peak, lighter tasks in the afternoon, with a buffer between blocks. Night shifts that run past midnight work too.
- **Travel time:** give a block a place and Timely works out how long it takes to get there (OpenStreetMap geocoding), blocks out the commute and tells you when to leave.
- **Calendar sync:** pull in your phone's calendars or any `.ics` feed (Google Calendar, school, work). Events update on their own in the background; anything you already finished is never erased.
- **Morning kickoff and evening wrap-up:** start the day with a plan and end it with a review.
- **Focus mode:** a Pomodoro timer with built-in focus sounds, generated on the device.
- **Habits and analytics:** track habits and see where your time really went. Export everything to CSV.
- **Timmy:** your hamster reacts to your schedule. He gets hungry when you slack, pouts when something is overdue, panics when blocks overlap and is happy when you are in flow. Finish blocks to earn accessories for his wardrobe.
- **Reminders:** notifications before each block and before it is time to leave.

## Built with

Kotlin, Jetpack Compose, Room, WorkManager and Firebase. Screenshot tests run with Roborazzi.

## Build it yourself

```bash
git clone https://github.com/bachjae/Timely.git
cd Timely
cp .env.example .env    # add a GOOGLE_MAPS_API_KEY if you have one
./gradlew assembleDebug
./gradlew test
```

The APK lands in `app/build/outputs/apk/debug/`. Pushing a `v*` tag builds a release APK and publishes it through GitHub Actions.
