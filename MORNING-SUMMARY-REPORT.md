# DCC morning summary

Implemented locally on `feature/morning-summary` in three steps. I used `4c03d36` as the starting point because all eight web steps and the report were committed and the tracked tree was clean. The web report still flags visual acceptance differences. Nothing in the web or backend projects changed.

## How to use it

Open Settings → Notifications with push enabled. Turn on **Morning summary** and tap **Every day at 07:30** to change the time. It starts off. The setting stays on this installation, saves immediately offline, and survives a failed push sync. The master switch suspends it and removes the alert. Signing out or switching accounts clears the choice, timestamps, alarm and alert.

The phone schedules the next local day before reading the workspace. It uses an exact alarm when already permitted and an inexact alarm otherwise. The summary waits up to eight seconds for refresh, then uses available snapshots. Empty days stay quiet. The alert is private, expires at local midnight and opens Today. No summary content goes through Firebase. No real accounts, physical devices, release builds, deployments, version changes or pushes were used.

## Visual checks

I inspected both 390 × 844 dp comparisons at 3×. Reference on the left, emulator on the right. The existing toggles, time buttons and 12 dp gaps line up. The shared Android sheet is slightly taller near its header. The dimmed Settings heading, visible edge of Appearance and outer display corners differ. The capture hides the Android navigation bar. With it visible the shared sheet reserves about 8 dp more at the bottom. I left its inset handling unchanged. At 200% font size I scrolled to Send test notification and back to Morning summary.

![Dark sheet](frontend-android/morning-report/Setting-pair.png)
![Light sheet](frontend-android/morning-report/SettingLight-pair.png)

Android controls notification shape and text layout. I inspected the actual collapsed and expanded notifications and separately posted the alert's own public version in the shade to check its rendering. Only the generic title and unlock instruction appear there.

| Closed | Open | Public content |
|---|---|---|
| ![Closed](frontend-android/morning-report/Closed.png) | ![Open](frontend-android/morning-report/Open.png) | ![Public](frontend-android/morning-report/Private.png) |

The [cold tap](frontend-android/morning-report/Cold.png) opened the current local date. With [an unsaved Focus step](frontend-android/morning-report/Draft.png), a tap opened [Today](frontend-android/morning-report/Warm.png). [Back](frontend-android/morning-report/Back.png) restored “Sketch” and the keyboard. The notification cleared on both taps.

## Verification

I used the local API 35 emulator with networking disabled, synthetic encrypted snapshots and a fake token provider. The Android build command was `./android-env gradle :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`. I also built the instrumented APK and ran selected classes with AndroidJUnitRunner.

| Check | Baseline | Final |
|---|---|---|
| Debug build | Passed | Passed |
| JVM tests | 181 passed | 190 passed, zero failed or skipped |
| Debug lint | 0 errors, 35 warnings | 0 errors, 35 warnings |
| PushNotificationTest and TimerAlarmTest | 2 passed | 2 passed |
| TodayTasksWidgetTest | Passed in JVM suite | Passed in JVM suite |

The nine new JVM tests cover event order and time boundaries, widget task eligibility, Jira exclusion, shared Inbox filtering and sender deduplication, wording, limits, missing titles, stale sources, empty and signed-out cases, both daylight-saving transitions, changing zones, duplicate suppression, changing the time and the three-hour boot cutoff.

MorningDeviceTest exercised delivery, offline settings and the sheet. The fourth method is an opt-in fixture for separate processes. The tests checked a delayed failing push sync, disabled and signed-out delivery, empty data, an eight-second timeout against a 20-second simulated refresh, offline fallback, duplicate suppression, replacement after changing the time, public extras, master disable and restore, sign-out and account change cleanup. I checked that the scheduled alarm disappeared after cleanup with Android's alarm dump.

## Implementation choices and limits

- A timed event starting exactly now is under way. All-day events keep their source order. The first future event takes precedence over an ongoing one.
- Mail uses the Inbox's Eastern received date. Refresh freshness uses the device calendar. Unknown pre-upgrade timestamps are omitted from the oldest-known calculation. If no time is known there is no invented “Last updated” line. Mail requires a known refresh today.
- Quiet hours apply to the existing push alerts. They do not suppress this user-scheduled alarm. A fresh Today activity preserves the previous editor on the back stack.
- I exercised the boot action through the receiver's scheduling and delivery handler on the emulator. I did not reboot the operating system, configure a secure lock screen, wait for midnight, change the system time zone, revoke precise alarm permission, or run the full unrelated instrumentation suite. Clock transitions and the boot window were tested with controlled times. Android controls inexact alarm delay and lock-screen redaction policy.

## Alarm and restart observations

With the DCC process absent, the emulator fired the exact 02:40 test alarm, posted one private notification with ID 731 and scheduled 02:40 the following day. Reinstalling the debug APK over itself preserved a pending morning alarm. A separate run without precise scheduling showed an inexact wakeup alarm with a one-hour window. I verified its registration only.

Two manual fixture attempts needed a retry. Tapping twice at fixed coordinates missed the switch when the sheet shrank. I checked the [off](frontend-android/morning-report/Off.png) and [on](frontend-android/morning-report/On.png) positions individually and verified the setting after another process start. On the second emulator startup the guest network came up again and the synthetic session was lost. That run produced no notification. I disabled both guest radios again, verified there was no route, reseeded the fake session and repeated the boot handler successfully. No real credentials were used. The synthetic fixture was cleared and the disposable emulator stopped.
