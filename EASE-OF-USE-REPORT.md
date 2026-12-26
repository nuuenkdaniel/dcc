# DCC ease of use · 0.4.1

The branch `feature/ease-of-use` starts at `feature/polish` commit `7dccd4d`. The first commit separates refresh and user actions and fixes phone state. The second updates the Android UI and version (25). The third contains the website work and this report. No backend, database, permission or dependency changes.

## Requirements

The seven pre-fix Android failures were source regression checks at the baseline, recorded in `.dcc-local/ease/red.log`. I did not observe any of those seven on a device before fixing them. Device and data tests below are post-fix. Website regression tests failed before the changes for 120-row refresh, typing during attachment, moving the start, missing ticket close, hour formatting and link navigation.

| Section | Status | Implementation and evidence |
|---|---|---|
| 0 | Done | Used the required base, existing design components and synthetic fixtures. |
| 1.1 | Done | Refresh has its own guard. Authentication remains single-flight. The per-entity write queue rejects duplicates and fences stale reads. A delayed planner response, two different ticks and a duplicate produced two saves. Morning and widget waits include refresh. |
| 1.2 | Done | A pinned reader survives removal. The filtered list is separate from the unfiltered briefing. Importance updates patch only the confirmed ID. Failure leaves the previous value and shows an error. |
| 1.3 | Done | A saved nullable selection follows the current day or holds an explicit date. Midnight, resume and clock changes recompute local time. A Compose test advances the date with both selections. |
| 1.4 | Done | Opening setup leaves the timer running. The editor compares the draft to its starting configuration. Device checks cover phase changes and unsaved edits. |
| 1.5 | Done | In-memory drafts use site plus key. Switching tickets retains the request ID. Success and session cleanup clear drafts. |
| 1.6 | Done | Single-top activity, one-shot launch actions, editor protection and Back. The isolated launch matrix covers all four entry points. |
| 1.7 | Done | Saved data shows the read-only banner after a failed restore. The device test covers both sides of the restore boundary. |
| 1.8 | Done | Merge by message ID and time range. Overlap preserves pagination. Gaps use the fresh cursor. A complete page replaces the list. Stale filter replies are discarded. |
| 2.1 | Done | The current day has an accessible outline when another day is selected. Today uses the header or the switch row according to available width. Both Android palettes were checked. |
| 2.2 | Done | Offline week navigation, calendar coverage and oldest refresh timestamp. Month preference is preserved. |
| 2.3 | Done | Twelve-hour labels and pickers. The end follows the start by elapsed duration. Fields stack on narrow displays. Timed values survive an all-day toggle. |
| 2.4 | Done | First and last dates are inclusive in the UI. Storage stays exclusive. Round-trip tests cover single and multiple days, including draft values. |
| 2.5 | Done | A recurrence ID or matching UID in the same calendar controls the extra delete sentence. |
| 2.6 | Done | Back dismisses overlays first, then returns other tabs to Today. Hermes handles questions, the keyboard and the chat in order. The tests retain the cursor, draft, send count and inbox checks. |
| 2.7 | Done | Sentence capitalization for prose, ordinary or secret input for identifiers, numeric estimates that can be cleared. |
| 3.1 | Done | Refresh merges into the active and persisted list, preserves the reader and keeps the legacy archive separate. Tests include a filtered and unfiltered 120-row list, gaps, deletion, and reader scroll. |
| 3.2 | Done | Upload completion uses a functional update and checks which form started it. Closing or replacing a draft invalidates the upload. |
| 3.3 | Done | The editor uses the previous valid start while typing. Tests cover an empty time, midnight and a multi-day all-day change. |
| 3.4 | Done | A dialog-only 44px close control uses the same close path as Escape. Browser checks include focus return at 320px and 390px in both themes. |
| 3.5 | Done | Inbox and Settings share Jira’s relative time formatter. |
| 3.6 | Done | Normal clicks use in-app navigation. Modified and non-primary clicks retain browser handling. |
| 4 | Done | Existing service contracts, mail safety, sign-in checks, web offline handling and midnight logic remain in place. |
| 5 | Done | All suites passed. Pre-fix phone checks used source inspection. See validation for simulation limits. |

## Visual review

Each link opens a full-resolution comparison in the local workspace. Reference on the left, app on the right. The images stay in the ignored `.dcc-local/ease` directory. I compared the changed regions at full size and checked the narrow and enlarged layouts. The event picker was corrected to 15sp semibold and a 10dp icon gap after the first review.

| Screen | Dark | Light | Remaining differences |
|---|---|---|---|
| Day | [Dark](.dcc-local/ease/comparisons/Day.png) | [Light](.dcc-local/ease/comparisons/DayLight.png) | Header pill matches to rounding. Existing spacing places the switch about 10dp and the week about 18dp higher. The existing empty list displays a count and omits the sample empty sentence. |
| Month | [Dark](.dcc-local/ease/comparisons/Month.png) | [Light](.dcc-local/ease/comparisons/MonthLight.png) | The same vertical offset carries through the grid. The schedule begins about 26dp higher. Button spacing, active fill and outline follow the brief. |
| Offline | [Dark](.dcc-local/ease/comparisons/OfflineDay.png) | [Light](.dcc-local/ease/comparisons/OfflineDayLight.png) | Banner sits higher, the week aligns closely and the schedule follows with a smaller gap. Find a task remains available. |
| Timed | [Dark](.dcc-local/ease/comparisons/Timed.png) | [Light](.dcc-local/ease/comparisons/TimedLight.png) | Fields begin about 3dp higher. Native font metrics and chip widths differ slightly. |
| All day | [Dark](.dcc-local/ease/comparisons/AllDay.png) | [Light](.dcc-local/ease/comparisons/AllDayLight.png) | Same field offset. First and last days use the full width. |
| Delete | [Dark](.dcc-local/ease/comparisons/Delete.png) | [Light](.dcc-local/ease/comparisons/DeleteLight.png) | Shared sheet is about 21dp shorter. Its padding and handle reveal slightly more of the underlying editor. |
| Ticket | [Dark](.dcc-local/ease/comparisons/Ticket.png) | [Light](.dcc-local/ease/comparisons/TicketLight.png) | The focused dialog shows the existing focus ring. The synthetic page behind the scrim differs. The number and site wrap at 320px while both controls stay together. |

Unspecified spacing, shared components and navigation were left in place. The app retains minor differences in glyph antialiasing, icon strokes and tab-label baselines. At 320, 360 and 390dp, the event form stacks its pickers if needed and scrolls. At 200% text, long month names, task counts and navigation labels can wrap, the Projects label can clip and schedule titles can truncate. These are existing constraints outside the specified controls. The Today button drops out of the header when necessary. Android has two palettes. System mode selects one of them.

## Validation

- Frontend TypeScript, lint, 264 tests in 25 files and production build passed. Playwright passed 135/135 with two workers and 2/2 in production preview. An earlier four-worker run lost one worker to SIGKILL while building Android. No timeouts or assertions were relaxed.
- Android debug APK and instrumentation APK assembled. All 202 JVM tests passed. Android lint found 0 errors and 27 warnings.
- API 35 read-only emulator, airplane mode with Wi-Fi and mobile data off. The final full suite passed 107 of 107 tests in 339 seconds after 11 targeted passes. The initial 103-test suite had six failures. Follow-up runs used the same assertions except for the handoff’s intentional changes to Back and AM/PM. The second Hermes Back test and morning time label also needed those expectations. I fixed stale question rendering, Focus’s dirty check retained keyboard ownership during landscape recreation and rechecked selection after keyboard dismissal.
- Launch checks used explicit Android intents for the widget, morning, Jira and timer, each cold, open and backgrounded, followed by Back. All 12 cases showed one MainActivity. Back backgrounded the task or returned from Projects. These used the signed-out app. A separate synthetic signed-in Compose test checked destinations, Tasks and Back. These tests did not use real notification deliveries from Jira or accounts.
- Calendar tests advance an injected local day and check date/time changes via the Android receiver wiring. They did not wait overnight or kill and restore a signed-in production process. Calendar calculations covered the spring clock change and overnight duration. Saved all-day dates were checked by round-trip conversion without contacting a calendar.
- Visual captures used the real components and synthetic data. Device captures and logs are local under `.dcc-local/ease`. No phone installation or deployment. The final publication instruction authorizes the feature branch and APK tag only. Main stays unchanged.

## Release artifact

The signed APK for `online.captnuu.dcc` is version 0.4.1 (25). Its signing certificate matches 0.4.0 (24). The SHA-256 of `dcc-0.4.1.apk` is `dd9f3c859927be573c778a571232c9e965c0ac825dee517b96bdd4b8246ce694`.
