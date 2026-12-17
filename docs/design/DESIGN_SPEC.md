# Timely · Android design specification

Kotlin · Jetpack Compose · Material 3 interaction primitives · API 24+ · dark only. Replace the entire visual theme, including launch art and notifications. Remove Timmy, portraits, accessories, moods, rewards, ranks, game scores and associated copy from every flow.

## 1. Principles

1. **Lead with the next decision.** Align times on one rail. Give the next action the strongest type and light.
2. **Capture in one line.** A title is enough. Show every interpretation before saving and let the user correct it.
3. **Keep the day honest.** Show travel, conflicts, unscheduled work and stale estimates explicitly.
4. **Use depth for context.** Let the map or schedule continue beneath floating controls. Keep reading surfaces still and text sharp.
5. **Reserve blue for progress and direction.** Only the route, recommended lanes and primary focus arc emit blue light.

## 2. Foundations

### Frame and rhythm

All measurements in dp except typography (sp), physical hairlines (px) and map styling (style px). Sizes are minima at 1× font scale unless marked fixed. Reference phone 390 × 844. Let W and H be usable width and height inside system bars, cutouts and gesture insets. Paint through insets with light system icons. Anchor controls inside them. Use the greater of IME and bottom system inset once.

- Spacing scale 2, 4, 8, 12, 16, 20, 24, 32, 40, 48, 64. Screen gutter 20, card inset 16, related rows 8 apart, sections 24 apart. Below W 360 use 12 gutters. At W ≥600 center content at max 640, maps full bleed, floating panels max 480.
- Radii 8 small inset, 12 field, 16 button, 20 card, 24 dock, 28 modal, 32 navigation, 50% capsule/circle. Use continuous rounded corners, clip content to shape.
- Root screens share the dock. Keep 16 scrollable padding beyond the lowest item above all fixed controls. Save scroll, selected date, drafts and active sessions across tab changes and rotation.

### Color and elevation

Hex is sRGB followed by opacity. Disable dynamic color, tonal elevation tint and default colored selection/error states.

| Token | Value | Use |
|---|---|---|
| Canvas / well | #0B0B0B 100% / #101010 100% | Page / recessed track |
| Solid / raised | #181818 100% / #252525 100% | Reading panel / nested control |
| Glass 1 / 2 / 3 | #181818 80% / #161616 86% / #1C1C1C 92% | Card / floating chrome / modal |
| Scrim / legibility veil | #000000 60% / #101010 90% | Behind modal / behind map text |
| Primary / secondary / muted | #F8F8F8 100% / #CECECE 100% / #B4B4B4 100% | Heading / body / metadata, hint |
| Disabled / inverse | #828282 100% / #101010 100% | Inert only / on light fill |
| Hairline / divider / control | #FFFFFF 16% / #FFFFFF 10% / #969696 100% | Edge / decorative rule / required outline |
| Selected / pressed | #FFFFFF 12% / #FFFFFF 8% | State overlays on dark surfaces |
| Destructive | #FFFFFF 100% on #383838 100% | Trash glyph + explicit verb, double underline on text-only actions |
| Accent / glow | #4FB3FF 100% / #4FB3FF 24% | Blue core / bloom only |

| Elevation | Surface | Backdrop blur | Fallback fill opacity | Shadow y / blur / black opacity |
|---|---|---:|---:|---|
| 0 | Canvas, well, solid, raised | 0 | 100% | None |
| 1 | Glass 1 | 16 | 94% | 2 / 8 / 20% |
| 2 | Glass 2 | 24 | 95% | 6 / 20 / 32% |
| 3 | Glass 3 | 32 | 97% | 12 / 36 / 44% |

**Glass stack, back to front.** Shadow x 0 spread 0, clipped blurred backdrop, fill, stationary 128 × 128 monochrome noise tile at 2% opacity, inside 1 physical px linear stroke from top left to bottom right (#FFFFFF at 24%, 8%, 14% opacity at positions 0%, 55%, 100%), then content. On API 31+ sample the underlying scene into a separate layer with one radius of overscan, apply RenderEffect or [Compose blur](https://developer.android.com/develop/ui/compose/graphics/images/customize#blur) there and crop to the panel. Keep foreground, route and type crisp. On API 24–30 or an inaccessible map surface use the fallback column, zero blur, same grain, stroke and shadow. Never blur a second glass layer into the first. Nested rows use solid or transparent fills.

### Type, symbols and motion

Bundle Geist and Geist Mono from Google Fonts with the app. Use platform sans fallback for missing scripts. Use lining tabular figures for changing values. Type columns are size / line height, weight and letter spacing in sp.

| Role | Size / line | Weight | Tracking | Use |
|---|---:|---:|---:|---|
| Display | 36 / 42 | 600 | −1.2 | Day, headline metric |
| Title L | 26 / 32 | 600 | −0.6 | Screen and dialog |
| Title M | 20 / 26 | 600 | −0.3 | Maneuver, section |
| Body | 16 / 24 | 400 | 0 | Prose, fields |
| Body strong | 16 / 24 | 600 | 0 | Item title, button |
| Label | 14 / 20 | 500 | 0.1 | Chips, street, metadata |
| Caption | 12 / 16 | 500 | 0.2 | Dock, units, weekday |
| Mono S / M | 14 / 20, 22 / 28 | 500 | 0 | Rail time / speed |
| Mono L / XL | 32 / 38, 60 / 72 | 500 | −1 | ETA / timer |

Material Symbols Rounded, bundled outlines, grade 0, optical size 24, weight 400, fill 0. Selected weight 600 fill 1. Standard 24, inline 18, empty state 32. Use vector paths for lane markings and puck. No emoji or tinted category icons.

| Transition | Timing |
|---|---|
| Press / release | 80 ms linear / 120 ms cubic-bezier(0.2,0,0,1), overlay only |
| Selection / content swap | 160 ms crossfade, cubic-bezier(0.2,0,0,1) |
| Sheet, dialog enter / exit | 280 ms cubic-bezier(0.2,0,0,1) / 180 ms cubic-bezier(0.4,0,1,1). Sheet slides from bottom, dialog fades with 8 rise |
| Drag release | Sheet snap damping ratio 1, stiffness 500. Swipe return 0.9, 700. Compose spring, zero initial velocity unless released in motion |
| Route fit / timer | 360 ms cubic-bezier(0.4,0,0.2,1) / linear 1 s arc steps, digits change instantly |

## 3. Component contracts

Each independent target owns at least 48 × 48, including around smaller visuals. No overlapping hit areas. Unless specified, titles use Body strong, supporting text Label secondary, actions Body strong.

| Component | Anatomy and behavior |
|---|---|
| Bottom dock | Glass 2, 68 high, inset 16 sides and 8 bottom, 4 equal targets. Today / Calendar / Map / Focus use timeline / calendar_month / map / timer. Stack 24 icon, 4 gap, Caption. Selected white on 56 × 32 selected capsule behind filled icon, others muted. Reselect returns to now, current date, position or active timer respectively. |
| Top bar | 64 high, Title L left, trailing 48 action slots, last slot 32 circular grayscale photo or initials on raised, hairline border. Avatar opens Profile. Transparent at rest, Glass 2 on scroll. Detail screens use 48 back in place of root navigation. |
| Glass card | Glass 1, radius 20, inset 16, 8 internal gap. Title, optional trailing control, body, optional action row. Whole card opens detail only where no child action intercepts. |
| Timeline block | 56 time column Mono S, 12 gap, flexible card min 80 with 12 inset. Title, duration · location, optional 48 action row. Current has 2 white leading rule and “Now”, pinned has lock, conflict has warning + “Overlap”. Completed uses checked icon and muted struck title. Travel uses 56 high inset row with route icon, duration and destination, attached 4 above event. |
| Reminder row | Solid, min 64, 48 leading circle target (22 outline, control stroke 2), title and optional metadata, trailing 48 More. Add 48 second action row for place, 40 thumbnail for image, “2 of 4” for checklist. Checked = filled white circle, inverse tick and muted strike. Tap body to edit. |
| Row swipe | Reveal after 16 horizontal travel. Toward end exposes check + Complete (Reopen if done), toward start trash + Delete on destructive fill. Snap open at 120 after 48 drag, otherwise spring closed. Release past 60% commits directly. Tapping exposed action also commits. One row open. Stack icon over label, widen for translations. Both actions offer Undo for 6 s in a 56 Glass 2 bar above composer. More contains equivalents. |
| Quick add | Glass 2 capsule, 56 min, 16 side margins, 8 above dock. Leading 24 plus, “Add reminder”, trailing 48 send when editing. Expanded radius 20, 12 inset, input grows 1–3 lines then scrolls. Parsed chip flows after title, wraps whole. Below, 48 horizontal scrolling strip with Time, Place, Repeat, Image, Checklist in order. |
| Chip | Raised capsule 32 high, 12 horizontal inset, Label, optional 18 icon with 6 gap. Selected white with inverse tick/text. Parsed date uses calendar icon + date/time, tap to edit. Removable version has separate 48 clear slot. |
| Segmented control | Well capsule 48 high, 4 inset, equal slots, selected raised 40 capsule + primary semibold Label, others muted. Whole slot targets full height. |
| Buttons | Primary 52 high, radius 16, 20 side padding, primary white fill with inverse label. Secondary same size, transparent, 1 control outline. Icon gap 8. Press primary adds black 10%. Disabled raised fill and disabled text. Busy replaces icon with 20 spinner and retains width. No FAB. |
| Bottom sheet | Glass 3, top radii 28, scrim, 20 sides, 36 × 4 handle centered 8 from top in 48 drag zone, 48 Title M row with Close. Fit content up to 90% H then scroll body, pin actions 16 above bottom. Back, outside tap or swipe down dismisses. Retain drafts. Map panels override scrim and height. |
| Dialog | Glass 3, radius 28, width min(W − 48, 400), 24 inset. Title L, 12 gap, scrollable Body, 24 gap, trailing secondary and primary 8 apart. Stack if narrow. Back = defer or cancel. |
| Leave alert | 32 capsule, schedule icon, Label “Leave in 15 min” on raised. At departure invert to white “Leave now”. Adjacent 48 Navigate arrow target with visible label when it fits. Updates each minute. |
| Empty / failed | Center 32 outline, 12 gap, Title M, 4 gap, one sentence Body, 16 gap, one secondary action. Min 200. Loading uses two static 64 raised placeholders. Errors retain last good content with 48 retry row. |
| Place marker | 6 white dot, 2 canvas casing. Saved 10 dot, selected 14 dot with 24 white ring, 2 stroke. Cluster overlapping targets into 28 count disc, tap zooms to bounds or opens list at max zoom. Current position 12 white core, 28 halo at 16% white. |

### Navigation instruments

| Element | Geometry and states |
|---|---|
| Rail | Vertical 2 line, 6 dash / 6 gap. Upcoming #FFFFFF 64%, passed 16%. Destination and next maneuver each have 12 white core, 24 outer ring with 2 white 56% stroke and 10 blur white 24% halo. Passed nodes use 10 grey core and 22 ring at 20%, no glow. No pulsing. |
| Speed | 10 white dot on rail, 8 white blur at 16%, value 16 to its right in Mono M, unit Label baseline aligned. “56 km/h” or “— km/h” without a fix. |
| ETA | Bottom-right aligned solid dark backing at 90%, radius 16, 12 inset, min width 104. Mono L “20” over Label “minutes”, Caption arrival time 4 below. Under a minute show “<1” and “minute”. |
| Lane bar | Glass 2, radius 20, 12 padding, centered single row, 6 gap. Each lane 40 × 52, radius 12. Inactive #262626, #A6A6A6 arrows. Recommended accent at 12% over solid, 2 accent outline, accent arrow, 12 × 3 blue underline and 8 glow. Valid-only lanes stay grey. |
| Lane glyphs | 24 square, 2.25 rounded strokes, 6 arrowheads. Straight ↑, slight left/right ±45°, normal ±90°, sharp ±135° from vertical up, U-turn 180° hook on indicated side, merge left/right diagonal joining a vertical shaft. Combine allowed directions on a common stem. Light only recommended branches. Unknown = grey dash. |
| Overflow | Keep road order left to right. Shrink gap to 4 and width evenly to 28 minimum, glyph 20. If still too wide, replace row with full-width 52 text summary “Use lanes 2–3 of 10 from the left” using actual indices. No scrolling or interaction. |

Use [Valhalla maneuver lanes](https://github.com/valhalla/valhalla/blob/master/docs/docs/api/route/api-reference.md) with turn lanes enabled. Decode direction flags per lane. Only active directions qualify as recommended. Bind to the approaching maneuver, replace atomically on advancement. Hide the bar for absent, ambiguous or stale guidance and non-driving modes. Never infer lane count from a turn arrow.

## 4. Screens

Read each layout from top to bottom. Root screens end in the dock. Route preview, active navigation, onboarding and full-screen details replace it. Back restores the prior context.

### Today

| Region | Layout and behavior |
|---|---|
| Header | Top bar “Today”, add block and avatar. Display local weekday and date below, 12 gap to Timeline / Reminders segments. Keep segments pinned below collapsed bar. |
| Timeline | 16 gap, 56 “Backlog · 4” row with Auto-schedule, 12 gap. All-day reminders first, then blocks, travel and due reminders merged by time, 8 apart. Mark now with 8 dot and 1 white line. Initial scroll to current block with preceding travel visible. Open gaps ≥15 min get a 48 “35 min free” row to add a block. |
| Editing | Tap block or gap for sheet with 56 title, 56 date/time and duration, 56 place, 48 Pin, expandable options for energy, buffer after and notes, then Save. New blocks default to 30 min at next quarter hour. No start time sends to Backlog. Imported events show source and read-only details. |
| Scheduling | Backlog opens selectable rows. Auto-schedule previews moves in a sheet with old/new times, unplaced count and Apply. Protect completed, pinned, busy and imported blocks, travel and post-block padding (10 min default). Fit flexible tasks in remaining working hours, matching energy and habit windows. Leave overflow in Backlog. “No gaps today” links to working hours. |
| Bottom | Persistent quick add in both segments. Empty timeline “Your day is open” with Add block. Keep Backlog visible. |

**Daily dialogs.** On first Today visit during the working window show “Plan your day” once per shift with count of fixed blocks, next departure, optional 80 intention field and Review schedule / Later. Review opens the scheduling preview. On first visit after shift end before next start show “Wrap up your day” with completed count, actual versus planned focus minutes, 80 optional reflection, selectable unfinished items to return to backlog and Finish / Later. Key overnight shifts by start date. Never interrupt navigation, editing or a running timer. Defer to a 48 inline reopen row.

### Calendar

Top bar “Calendar” with add and avatar, 48 Month / Week / Day segments, then 56 date header with previous, next, tappable period title and Today. Horizontal swipe pages one period. Preserve selected date across modes. Start weeks per locale.

| View | Body and interaction |
|---|---|
| Month | 24 weekday labels above fixed 6 × 7 grid, 48 rows. Use centered width min(available W, 448), reducing gutters to fit 7 targets. Day number 32 circle, today 2 white outline, selected white fill with inverse type, adjacent months muted. Up to three 4 dots under number, third becomes short 8 dash for overflow. Tap selects and updates agenda below, double tap or Open day enters Day. |
| Week | Seven 64 date cells across with weekday and number, same selection rules. Below, vertical agenda for seven days with 48 sticky day headings, timeline cards and reminder rows. Tap date to scroll there, heading to open Day. |
| Day | 48 expandable all-day strip, then 24-hour scroll, 56 time gutter, 72 per hour, full-hour divider and half-hour hairline. Position events proportionally, travel attached at actual start, white now rule. Divide overlapping intervals equally with 4 gaps. For short or crowded events sharing a 48 target, group into one 48 hit area opening a time-ordered list, preserve true bars. Tap free space to add at nearest 15 min. Long-press flexible block to drag in 15 min increments, confirm conflicts before saving. Edit time also available in detail. |

Month agenda starts 16 below grid with 48 selected date row, then chronological items. Empty date “Nothing scheduled” + Add block. Sync trouble shows last update and Retry without clearing events. Below W 336 switch month and week to a horizontally scrollable 336 grid with aligned headings. At large type offer the same dates as a linear agenda.

### Reminders and quick add

Today → Reminders keeps the header and bottom composer. Stack collapsible 48 group headings with counts and 8-spaced reminder rows. Move finished items to Completed first. Assign each open item to the first matching group.

| Group | Rule and order |
|---|---|
| Today | All overdue or due today, plus undated items without a place. Overdue first with “Overdue”, then due time, then newest undated. |
| Scheduled | Future due date, ascending, including timed place items. |
| Places | Remaining open place triggers by place name. |
| Completed | All completed by most recent, collapsed. Reopen restores grouping. |

1. Tap Add reminder. Replace dock with keyboard, pin expanded composer 8 above IME. Keep list visible and scroll to latest insertion. Back hides IME, then collapses and retains draft.
2. Parse local dates and times after 150 ms idle, outside IME composition. “Call mom tomorrow 5pm” previews “Call mom” + inline “Tomorrow · 5:00 PM”. Keep raw text editable. Backspace at chip restores original phrase. Clear removes the interpretation and leaves literal text. Explicit picker overrides parsing. Ambiguous input stays literal with “Set time” suggestion. Date alone is all-day. Time alone uses next occurrence with date shown.
3. Each chip opens its picker above the draft. Confirm returns focus, Cancel makes no change.

| Chip | Picker |
|---|---|
| Time | Calendar then optional clock with locale format. Show chosen date/time and Clear. |
| Place | Search or drop pin, then Arrive / Leave, radius 100 / 200 / 500 m (200 default). Request precise then background access when enabling unattended triggers. If denied, retain place with “Location alerts off” and Enable. Timed arrivals can also have a departure estimate. |
| Repeat | Daily, weekly with weekday selectors, monthly, custom interval and optional end date. Show next occurrence. Completing advances one occurrence, edits ask This one / Future occurrences. |
| Image | System image picker or document chooser, 48 preview tiles with Remove. Preserve draft on failure. |
| Checklist | 48 check rows, Enter adds next, blank last row ignored. Show progress on reminder. Checking final item offers Complete. |

4. Send or IME Done saves once, strips only accepted phrases and clears composer on success. Require nonblank title. Keep typing for another item. Show “Reminder added” with Undo. On failure retain all fields and Retry. Empty list “No reminders yet” + focus Add reminder. Place rows always expose one-tap Navigate. Without an arrival time show “On arrival” or “On leaving” in place of a countdown.

### Map · browse

Full-bleed map centered at last viewport or current fix z14. With neither, show world z2 and search. Float 56 Glass 2 search field and avatar 12 below top, 16 sides. Searching expands a sheet of 64 results with name and address. Show 48 compass and locate controls 8 apart on right, 16 above panel. Keep a 48 attribution target clear near the lower left of the exposed map in every map state.

Pin a nonmodal Glass 2 Places panel 8 above dock, 16 side margins, 120 peek with handle and horizontally scrolling saved places. Expand to 60% H for Saved / Recent lists. Tap a dot, result or long-press map to show a 240 panel with name, address, distance, 48 Save and Add reminder row, then Directions. Refit selection into visible area. Denied GPS keeps search and manual origin available. Offline keeps cached tiles, shows “Map unavailable” and Retry over uncovered regions.

### Route preview and departure

- Top 48 back control, map fitted to route with 32 padding inside uncovered viewport. White start dot, destination ring, alternatives grey. Pan reveals Recenter.
- Bottom Glass 3 sheet, no scrim or title row, 400 peek or 60% H if smaller, expands to 90%. Pin Start 16 above bottom and scroll body on short screens. Two 48 origin/destination rows, 48 mode selector (Drive, Walk, Cycle), 56 duration · distance · arrival row, leave chip for timed stops, 52 Start navigation. Expanded view adds route choices and maneuver list. Default origin live GPS, editable. Changing endpoint, mode or route recalculates and refits.
- While calculating, disable Start. No route or server failure offers Retry, Edit route and Routing settings. Start requires a current precise fix. A manually planned origin switches to current position and previews any changed route before starting. **Navigate** from an alert or reminder goes directly to live guidance when route and fix are ready, otherwise opens this preview with the missing step.

**One departure time** drives timeline, reminder, map and notifications. For a timed destination, use live GPS and Valhalla route seconds. For future plans show “Estimate” from the preceding known location or chosen origin until live data is available.

| Rule | Product default |
|---|---|
| Travel | Round route seconds × factor up to whole minutes. Factor 1.25 for driving if the unadjusted departure (arrival minus raw travel and buffer) is Mon–Fri 07:00–09:00 or 16:00–19:00 local at origin, end exclusive. Otherwise 1.00. Use 1.00 for traffic-adjusted durations. |
| Leave | Arrival target minus adjusted travel minus leave buffer (10 min default, override per event). Reserve the entire interval before the event. Label travel and buffer separately. Example 09:00 target, 20 min raw weekday peak drive, 10 min buffer → leave 08:25, first alert 08:10. Navigation ETA excludes buffer. |
| Refresh | Recompute on schedule, route or origin change, at preview, and target every 5 min within 60 min of departure when location updates are available. Count down using ceiling minutes, switch at zero. Stale fix over 5 min outside guidance shows last estimate and timestamp. Without a usable route or origin show “Check travel time”, no invented ETA. |
| Notification | Android standard template, monochrome 24 route icon, Travel channel. At 15 min remaining “Leave in 15 min”, at zero replace with “Leave now”. Body “Studio · 25 min drive · Arrive by 9:00 AM”. Navigate action, body opens preview. If time jumps across thresholds send only the current one with actual minutes. Once per stage per occurrence. Cancel on completion, deletion or navigation start. If blocked, retain in-app chip and Enable alerts. |

### Active navigation

Top row 56 with 48 audio toggle, centered “Navigating” and 48 Overview. Below, inset 12 sides, single Glass 1 framed radius 32 card fills remaining height above 8 gap and 64 bottom row with Recenter and End. Back minimizes to a 56 “Return to navigation” strip above root controls. End asks “End navigation?” with Keep going / End.

| Card layer, back to front | Placement |
|---|---|
| Map | Clip to card. Follow heading at z17, pitch 35°, pull back to z15 above 80 km/h. Anchor 28 white arrow puck with 2 canvas edge at x 80%, y 56% of instrument area. Keep route visible ahead. Pan suspends follow until Recenter. |
| Contrast | Horizontal #101010 overlay at 98%, 94%, 0% opacity at x 0%, 52%, 78%. Add legibility veil under any text extending into map. No divider at map edge. |
| Timeline | Reserve 100 at card bottom when lanes show (12 + 76 + 12). Rail x 32 from left. Nodes at y 12%, 37%, 58%, 74%, 90%. Text starts x 56, ends at 68% width. “Destination” Body strong, then 24 turn glyph + Title M “Turn left in 300 m” over Label “St. Peter Street”, then speed, then two dim history nodes when available. Wrap instruction before reducing map. |
| Bottom | ETA 16 from right and bottom of instrument area. Attribution target starts 56 from left at bottom, clear of rail. Lane bar inset 12 sides and bottom, standard height 76. Hide and reclaim space when unavailable. |
| Compact | If instrument area <400 high or text collides, drop history, place full-width maneuver above map and speed / ETA along bottom. At landscape W ≥600 use left 40% for rail, right 60% for map, lanes below map. Allow tall text to push secondary details into Overview. |

Update turn, distance, speed and ETA with each matched fix. Advance on confirmed passage. Off route → “Rerouting…” with dim previous route, hide lanes until replacement. Lost fix for 10 s → “GPS signal lost”, freeze position, clear speed, ETA and lanes. Restore on match. On arrival replace lanes with “You’ve arrived” and Done, return to source item without automatically completing it.

### Focus

Top bar “Focus” and avatar, 48 Focus / Short break / Long break segments, 24 gap, 56 linked block selector (“No task selected” allowed). Center a ring of diameter min(W − 64, 288), 8 track #666666, round caps, start at 12 o’clock. Remaining arc recedes clockwise, blue with 12 glow in focus, white on breaks. Center Mono XL “25:00” and Label “Session 1 of 4”. Below, 48 duration presets (15, 25, 45, 60, 90 min), 52 Start, 56 Sound row, dock. Scroll when short.

Start locks duration. Running shows Pause and End, paused shows Resume and Reset. Confirm before discarding. At zero stop sound, record elapsed focus once against linked block, show Start break / Skip. Short break 5 min, long 15 after four completed focus intervals. No auto-start. Restore remaining time after backgrounding. Sound sheet has Off (default), Pink noise, Rain and stream, 40 Hz pulse, Rhythm, plus 48 volume slider. Generate locally, fade 250 ms on change, pause with timer or audio interruption.

### Profile and Settings

Profile sheet starts with 48 avatar, name and Close. Five 60 rows with leading 24 icon, title, optional status and chevron. Each pushes a detail with 64 back bar. Back restores sheet position.

| Row | Detail, top to bottom |
|---|---|
| Habits | 48 week strip, 64 habit rows with today check and frequency, Add habit. Edit title, days per week, duration, preferred window and reminder. Empty “Add your first habit”. |
| Insights | 48 Week / Month switch, 112 planned vs actual focus card, 160 daily bar chart with direct values, 56 rows for completed blocks, habits and travel. No data shows “No activity in this period”. |
| Export CSV | Date range, block and habit counts, 52 Save CSV via system file chooser. Busy, saved with filename, canceled or retry states. |
| Calendar sync | Last sync and Sync now, Device calendars with permission and 56 toggles, .ics feeds with Add feed URL and per-source status. Show syncing, last success, access denied or Retry. Refresh enabled sources in background. Deduplicate updates, preserve completed history. Confirm before removing a source and its upcoming imports. |
| Settings | Open detail below. |

**Settings.** Back bar, 24 section gaps, 64 rows with Label current value. Routing server URL opens 56 field prefilled from configured Valhalla base URL, Test connection and Save. Validate HTTPS and host, show inline failure, retain previous working value. Default leave buffer opens 0–60 min stepper in 5 min steps, initially 10. Working hours opens paired 56 time pickers, initially 08:00–21:30. Earlier end shows “Next day”, equal times show “24 hours”. Preview affected upcoming departures before applying changes. Finish with notification, calendar and location access rows linking to system settings when blocked.

### Onboarding · three screens

Shared 56 header with “1 of 3” and Skip, centered 200 monochrome preview, 24 gap, Title L and Body, then controls. Pin primary 16 above safe bottom. Back retains choices. Skip enters Today with remaining defaults. No permission wall.

| Step | Preview and action |
|---|---|
| 1 · Plan your day | Two sample timeline blocks and a free gap. Working hours pickers, Continue. |
| 2 · Bring in your calendar | Read-only event preview. Choose calendars requests access on tap, lists sources, then Continue. Offer Add .ics feed and Later. Denial keeps manual planning available. |
| 3 · Know when to leave | Sample travel and leave chip. Set leave buffer, Enable alerts requests notification permission where required, Open Today completes. Defer location requests to feature use. |

## 5. MapLibre GL cartography

Use a style v8 vector source from [OpenFreeMap](https://github.com/hyperknot/openfreemap) at `https://tiles.openfreemap.org/planet`. Match [OpenMapTiles source layers and fields](https://openmaptiles.org/docs/schema/). Retain [provider attribution](https://openfreemap.org/quick_start/) including OpenFreeMap, © OpenMapTiles and OpenStreetMap contributors. Expose credits from the map attribution control. No satellite imagery, 3D extrusions, colored shields or default POI sprite layer.

Paint notation below uses style pixels, opaque sRGB unless specified. Width arrays correspond to zoom **[6, 10, 12, 14, 16, 18]**. Interpolate linearly between stops, clamp outside, zero means invisible. Draw fills first, then lines from narrowest to widest hierarchy, then route, symbols and puck.

| Source layer · filter | Paint and layout |
|---|---|
| background | {color: #121212} |
| landuse · residential / commercial / industrial | {fill: #171717 / #191919 / #1C1C1C} |
| landcover · wood, grass / park · polygons | {fill: #202020} |
| water / waterway | {fill: #080808} / {line: #090909, width: [0,0.5,1,2,4,7]} |
| building · z14+ | {fill: #232323, outline: #303030, opacity: 0.85} |
| transportation · motorway | {line: #EEEEEE, width: [0.6,1.5,2.2,3.8,7,13]} |
| trunk | {line: #DADADA, width: [0.5,1.3,2,3.4,6,11]} |
| primary | {line: #BDBDBD, width: [0.3,1,1.6,3,5,10]} |
| secondary | {line: #949494, width: [0,0.8,1.3,2.4,4.5,9]} |
| tertiary | {line: #747474, width: [0,0.5,1,1.8,3.5,7]} |
| minor · includes residential streets | {line: #505050, width: [0,0,0.6,1.1,2.4,5]} |
| service | {line: #424242, width: [0,0,0,0.8,1.5,3]} |
| track | {line: #484848, width: [0,0,0,0.7,1.2,2], dash: [3,2]} |
| path | {line: #595959, width: [0,0,0,0.5,1,1.6], dash: [1,2]} |
| raceway | {line: #525252, width: [0,0,0.5,1.2,2,4]} |
| busway, bus_guideway | {line: #646464, width: [0,0,0.6,1,2,4]} |
| ferry | {line: #686868, width: [0,0.6,0.8,1,1.2,1.6], dash: [4,4]} |
| `*_construction` | {line: #484848, width: 0.7 × parent, dash: [2,2]} |
| app · alternate / traveled route | {line: #777777, width: 4} |
| app · remaining route | {casing: #101010, width: 9} then {line: accent, width: 15, blur: 10, opacity: 0.24} then {line: accent, width: 5 preview / 6 active} |
| transportation_name | {color: #BBBBBB, size: 12 at z13 → 15 at z18, placement: line, spacing: 320} |
| place | {color: #D6D6D6, size: 16 city z6+, 14 town z9+, 12 neighbourhood z13+} |
| app · saved, scheduled, searched | {circle: #F8F8F8, radius: 3, casing: #0B0B0B, stroke: 2}, apply marker states from §3 |

- Filter transportation to lines. Draw tunnel passes first at 40% opacity, surface next, bridges last over #101010 casing 2 wider. Use round joins and caps. Ramps use 70% class width. Suppress other transport classes. Keep unscheduled POIs hidden.
- Use Noto Sans Regular from the provider glyph stack, halo #101010 width 2, padding 6, no overlap. Prefer localized name then local name, motorway ref first. Label major roads from z13, minor from z16. Prioritize selected destination, city, primary roads, then smaller labels. During guidance suppress neighborhoods and minor names, keep maneuver street in the card.
- At z12 city scale, arterial continuity should be visible across the viewport. Minor streets should read as a fine mesh. Only user-relevant places produce white points. Inside navigation reduce base road opacity to 65%.

## 6. Voice and key strings

Sentence case, short verbs, concrete times. No praise, blame, exclamation marks or points. Localize dates, units, plurals and 12/24-hour time. Keep numbers with units. Use the full date for ambiguous relative references.

| Situation | Visible copy | Action |
|---|---|---|
| Empty composer | Add reminder | Send |
| Parse accepted | Tomorrow · 5:00 PM | Change time |
| Schedule preview | 3 blocks fit. 1 stays in Backlog. | Apply |
| Deleted | Reminder deleted | Undo |
| Leave soon / due | Leave in 15 min / Leave now | Navigate |
| Route unavailable | Couldn’t get a route. Check your connection. | Retry |
| Lane summary | Use the two left lanes | — |
| Focus complete | 25 minutes focused | Start break |
| Sync stale | Last synced yesterday at 6:10 PM | Sync now |

## 7. Accessibility and acceptance

- **Contrast.** Require 4.5:1 for normal text, 3:1 for large text (24 sp regular or 19 sp bold) and essential icons, boundaries and progress. Target 7:1 for speed, ETA and turns. Test composited pixels over the brightest roads. Cap backing behind light text at #404040 equivalent luminance using extra canvas scrim or solid fill. Decorative hairlines never carry state alone.
- **Input.** Minimum 48 × 48 per interactive target. Provide buttons or menus for all drag, swipe, long-press and double-tap actions. Hardware focus uses a 2 white outer ring with 2 canvas gap. Move focus into modals and return to invoker on close. Provide list equivalents for map points and charts.
- **TalkBack.** Announce group count, checked state, parsed date after a pause, and undo availability. Respect the system accessibility timeout. Read navigation in order of next instruction, street, recommended lanes counted from physical left, remaining time, arrival, speed and actions. Announce changes of maneuver, lane recommendation and GPS status once. Avoid per-second announcements. Expose timer remaining on demand. Keep physical directions in RTL.
- **Scale.** Verify at 320, 390 and 600 dp, landscape and 200% font scale. Grow rows, wrap labels, stack actions, replace crowded segments with a labeled selector. Move timer digits above the arc when they no longer fit. Never truncate turn distances, time, lane guidance or alert actions.
- **Reduced motion.** At zero system animation scale remove translation, springs, glow changes and camera sweeps. Snap to new states, update progress in whole seconds, keep route and lane indicators static between updates. Never require motion, sound or color alone to understand a change.
