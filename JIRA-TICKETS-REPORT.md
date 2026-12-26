# DCC Jira Tickets verification

Local branch `feature/jira-tickets` starts at `b5f18c1` on main. It includes `ee2d49f`. The app version is unchanged. No push, deployment, release, phone installation or real Jira access occurred.

## What works

- Backend sync reads all assigned pages, includes the last 14 days of completions, updates planner progress, preserves the last good data on failure and guards against stale syncs. The Firebase path remains in place. Synthetic tests distinguish a new assignment from the initial baseline, completion, DCC creation and reopening.
- Web Tickets and Android Projects → Tickets show grouped rows, project filters, details, dates and progress. Web adds search, a keyboard status menu and a responsive details dialog. Android remembers the selected side. Jira accounts are in Settings. Hermes has no new Jira tools.
- Status changes use Jira's transitions and required options. Pending changes show Saving, failures roll back, conflicts return current data and Undo depends on a permitted reverse transition. Creation uses the project form and tries to assign the owner. Comments remain in the editor pending confirmation.
- Create and comment requests use durable request IDs. An ambiguous response triggers a lookup using a Jira property. An unresolved result requires checking Jira before another attempt. A fresh submission with a different ID is a separate operation. Existing accounts stay read-only until their token is checked. Offline mode retains the confirmed list and disables writes.

## Choices and limits

The phone follows the specified list without a search box. The web stores the confirmed snapshot under the workspace owner, Android uses the encrypted workspace cache. Descriptions and comments load on demand, so uncached detail may be unavailable offline. The web uses a dialog below 1100 px. Public assets live at /jira-assets so that /tickets resolves to the app. Fixed-list requirements use Jira's values. Unsupported fields direct the owner to Jira. A failed notice includes a dismissal control.

## Checks

| Check | Result |
|---|---|
| npm run check:backend | 325 passed and TypeScript built. Baseline 317 passed. |
| Temporary PostgreSQL and fake providers | 12 integration tests passed. A separate overlapping Jira, push and route coverage run passed 17. Includes repeat migration, token checks, stale sync, conflict, reason, assignment fallback, replay and uncertain outcomes. |
| npm run check | 253 passed and production build succeeded. Lint warnings remain, including React effect dependencies. Baseline 253 passed on rerun. |
| npm run test:e2e | 102/102 passed with four workers. All 10 focused Jira cases passed again during capture. Baseline 89/92. Moving accounts out of Projects removed a selector conflict. Two existing tests now assert the exact current Manual, Manual · Portfolio and Manual · Completed labels. |
| Local production web preview | Both /tickets and /settings/jira loaded online and offline with synthetic authentication. The cached synthetic ticket survived offline reload. |
| Android via ./android-env | Debug and instrumented-test builds succeeded. 181 unit tests passed. Lint had 0 errors and 35 warnings, up from 32, including SharedPreferences.edit suggestions. |
| Android emulator | 92/95 passed versus 86/89 before the work. All new cases passed, including status failure, retry and Undo at font scale 1.3. An existing Projects selector now targets the navigation bar. The three baseline failures also failed on a separate rerun. |

The failures are HermesShellTest.landscapeRotationRetainsQuestionAnswerAndReservedDock (window geometry), HermesShellTest.allInboxControlsScrollAwayWhileMessagesAndDockRemainReachable (scrolling) and MotionPolishTest.outsideTapClosesFocusSetupWithoutSavingOrResetting (visibility). They remain unresolved. No live provider tests, end-to-end Firebase delivery, physical-device testing, signed release build, exhaustive touch-target audit or full 1.3-scale screen sweep was performed. Expired Android accounts were checked in the visual fixtures. Fake Jira cannot prove behavior against every live workflow.

## Screen comparisons

Each local link opens the original compare.sh output with reference, capture and difference from left to right. Captures use synthetic data dated 26 December 2026 at 1440 CSS px × 2 or 390 dp × 3. I inspected all 20 comparisons. The percentages are the script's differing-pixel fractions converted to percentages. They do not establish a one-pixel match.

The strict one-physical-pixel target remains unmet. Figtree and Bricolage Grotesque show differences in glyph width, baseline and rasterization. Several control edges, separators and label offsets differ too. Web keeps the required sidebar footer and collapse control absent from the prototype, and native date rendering. Android keeps the existing header, segment, dock, sheets, fields, choices and buttons. In particular the account action uses the shared 52 dp button and field insets differ. The failure notice has an extra dismissal affordance. The images are local verification artifacts and are excluded from Git.

| Screen | Differing pixels |
|---|---:|
| [Main-side.png](.dcc-local/jira-report/Main-side.png) | 0.901% |
| [WebMenu-side.png](.dcc-local/jira-report/WebMenu-side.png) | 1.000% |
| [WebNew-side.png](.dcc-local/jira-report/WebNew-side.png) | 0.400% |
| [WebResolve-side.png](.dcc-local/jira-report/WebResolve-side.png) | 0.306% |
| [WebAccounts-side.png](.dcc-local/jira-report/WebAccounts-side.png) | 0.597% |
| [WebFailed-side.png](.dcc-local/jira-report/WebFailed-side.png) | 0.937% |
| [Phone-side.png](.dcc-local/jira-report/Phone-side.png) | 0.790% |
| [PhoneLight-side.png](.dcc-local/jira-report/PhoneLight-side.png) | 0.755% |
| [PhoneStatus-side.png](.dcc-local/jira-report/PhoneStatus-side.png) | 0.366% |
| [PhoneStatusLight-side.png](.dcc-local/jira-report/PhoneStatusLight-side.png) | 0.598% |
| [PhoneResolve-side.png](.dcc-local/jira-report/PhoneResolve-side.png) | 0.560% |
| [PhoneResolveLight-side.png](.dcc-local/jira-report/PhoneResolveLight-side.png) | 0.793% |
| [PhoneTicket-side.png](.dcc-local/jira-report/PhoneTicket-side.png) | 1.517% |
| [PhoneTicketLight-side.png](.dcc-local/jira-report/PhoneTicketLight-side.png) | 1.475% |
| [PhoneAccounts-side.png](.dcc-local/jira-report/PhoneAccounts-side.png) | 1.698% |
| [PhoneAccountsLight-side.png](.dcc-local/jira-report/PhoneAccountsLight-side.png) | 1.744% |
| [PhoneFailed-side.png](.dcc-local/jira-report/PhoneFailed-side.png) | 1.029% |
| [PhoneFailedLight-side.png](.dcc-local/jira-report/PhoneFailedLight-side.png) | 0.992% |
| [PhoneNew-side.png](.dcc-local/jira-report/PhoneNew-side.png) | 0.893% |
| [PhoneNewLight-side.png](.dcc-local/jira-report/PhoneNewLight-side.png) | 0.798% |

## Owner setup

When this feature is available, create a new API token for each Jira site with `read:jira-work`, `write:jira-work` and `read:jira-user`. Tokens last at most 365 days. Paste each token yourself into Settings → Jira accounts and choose Check and save. Never send tokens in chat.
