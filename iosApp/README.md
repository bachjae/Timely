# Timely for iOS

A SwiftUI app on the same rules as the Android one.

## What is shared and what is not

Every rule lives in `:shared`, a Kotlin Multiplatform module compiled into a static framework
called `TimelyShared`. That includes the scheduler, streaks and their freezes, recurrence, the
wager, running late, quests, badges, the quick-add parser, the weekly review, and — the reason any
of this exists — `SharedCompanion`, which decides how a companion two people look after together
is feeling.

That last one is why the rules are shared rather than reimplemented. A shared pet is only a shared
pet if both phones agree about it. Two implementations of "he is only as happy as whoever is having
the worse day" will diverge, and the first time one person sees a cheerful hamster while the other
sees a miserable one, the feature is finished.

What is *not* shared, deliberately: notifications, calendar access, audio, location, widgets, and
the entire UI. Each of those is a different API on each platform and wrapping them buys a layer to
debug rather than a layer of value.

## Building

Requires macOS and Xcode. Nothing here has been compiled — see the note at the bottom.

```sh
# From the repository root, build the framework for the simulator:
./gradlew :shared:linkDebugFrameworkIosSimulatorArm64

# ...then open the Xcode project and build. The framework search path points at
# shared/build/bin/iosSimulatorArm64/debugFramework
open iosApp/Timely.xcodeproj
```

For a device build, swap `IosSimulatorArm64` for `IosArm64`.

## Layout

| Path | What it is |
| --- | --- |
| `Sources/TimelyApp.swift` | App entry point and the tab shell |
| `Sources/Store/` | `SqlitePlannerStore` — the iOS half of `PlannerStore` |
| `Sources/Screens/` | Today, Calendar, Companion, Analytics, Settings |
| `Sources/Components/` | Block cards, the checklist, the hero |
| `Sources/Companion/` | The shared-pet screens |

## Honest status

This iOS source has never been compiled. It was written on a Linux machine with no Xcode, no Swift
toolchain for iOS and no simulator, as part of a change that could be verified on the Android side
(295 tests) but not on this one. Expect to fix build errors on the first run; the shape is right
and the rules underneath it are tested, but the Swift has not met a compiler.

The Kotlin side has been verified as far as this machine allows: the shared module compiles for the
JVM target and passes its common tests, and `compileCommonMainKotlinMetadata` type-checks it
against the common standard library, which is what proves no JVM-only API leaked into code the iOS
build will compile. The iOS link step itself is skipped on Linux by Kotlin/Native.
