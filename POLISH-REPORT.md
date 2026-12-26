# DCC phone Jira and web polish

Local branch `feature/polish` starts at `main` 1d9f31f. Step 1 (c1ad99c) fixes the header click and shared styles. Step 2 (e091cad) changes ticket headings and Android project rows. Step 3 contains the page changes, offline fix, browser coverage and this report. Both handoffs stayed read-only. No backend, dependencies, migrations, releases, pushes, deployment, physical devices or real accounts were involved.

## Verification

| Check | Result |
|---|---|
| npm run check | TypeScript, lint, 253 tests in 24 files and production build passed |
| Playwright | 181 passed including 50 comparisons with synthetic data |
| Production preview | 2 passed |
| Android debug app and test APKs | Both assembled |
| Android debug unit tests | 190 passed |
| Android lintDebug | 0 errors, 35 warnings |
| TicketProjectTest, TicketReadingTest and TicketEditorTest | 6 passed on an isolated Android emulator, including dark and light captures and doubled font size |

The project test exercises the route arguments and renders the existing status sheet with synthetic choices. It checks that opening it needs no mutation. The production route consumes the request once and the sheet itself is transient. Rotation, back navigation, browser fallback and bulk removal were checked in code, without a separate end-to-end device run for those paths. No live Jira calls were made.

Offline Today had two problems. The app withheld mail from Today when offline, and the comparison fixture lacked the saved mail page. Today can now use the saved briefing while refresh is disabled. The hook keeps initial cache hydration valid through development effect cleanup. The fixture populates the existing cache and the test checks for two entries. Inbox restrictions and the storage format stay unchanged.

## Handoff checklist

| Item | Status | Implementation or evidence |
|---|---|---|
| 0 Repository | Done | Started at the specified local main commit |
| 0 Approved web design | Done | Used the existing spec and comparison setup |
| 0 Phone headings | Done | Dark and light 390 dp captures |
| 0 Phone project | Done | Compared task area only, kept header and stats |
| 0 Web headings | Done | Both new 1300 px references replace the original Tickets captures |
| 0 Previous comparisons | Done | Separate output directory preserves the earlier run |
| 1.1 Hidden link | Done | Jira header respects the 560 px cutoff on both routes. Browser clicks 10 px from the right at 1440 and checks disjoint controls at 390 |
| 1.2 Field cascade | Done | Lower specificity restores 12 × 14 px padding and 88 px textarea minimum. Rechecked add, search, message and topic fields |
| 1.3 Current status | Done | Full opacity, ink 15/700 with accent check |
| 1.3 Focus arrows | Done | Unavailable arrows at 0.3 |
| 1.3 Empty forms | Done | Disabled Save remains dim |
| 1.4 Numbers | Done | Tabular counts, durations, schedule and mail times |
| 1.5 Titles | Done | Bricolage 24/600 including event dialogs |
| 1.5 Delete | Done | 20 px horizontal padding |
| 1.5 Field text | Done | 16 px shared text with separate compact controls |
| 2.1 Heading | Done | Figtree 22/28 sp bold, updated baseline and heading semantics |
| 2.1 Space | Done | 28 dp above groups |
| 2.1 Row | Done | Minimum 44 dp |
| 2.1 Other content | Done | Counts, qualifier, switches, dividers and tickets retained. Tested Hide and qualifier at 200% |
| 2.2 Circle and title | Done | Shared CheckRow with normal completion styling and minimum height |
| 2.2 Jira badge | Done | Optional 18 dp badge, 6 dp inset and radius, 12 sp semibold with accent colours |
| 2.2 Finished badge | Done | Muted on secondary surface |
| 2.2 Metadata | Done | 6 dp gap, muted tabular 13 sp, separate badge allows text wrapping |
| 2.2 Finished line | Done | Key and finished date |
| 2.2 Due dates | Done | Saved site and key lookup, shared due labels and tones, absent dates omitted |
| 2.2 Groups | Done | Open sorted by due date then undated, This week, Later and shared Done |
| 2.2 Title and metadata tap | Done | Opens ticket normally |
| 2.2 Circle tap | Done | One-shot route to StatusSheet, no automatic transition |
| 2.2 Confirmation and offline | Done | Completion follows saved Jira state, offline circle disabled |
| 2.2 Accessibility | Done | Jira row identity and ticket-specific change-status label |
| 2.2 Missing route | Done | Existing external browser fallback retained |
| 2.2 Remove all tasks | Done | Existing Jira exclusion preserved |
| 2.2 Tests | Done | Mixed rows, finished, due, undated, missing snapshot, sorting, status request, offline, long text and 200% |
| 2.3 Heading | Done | Real h2 with Figtree 20/28 px 700. Browser verifies x 268.66 and y 336.17, 658.17 and 980.17 within 0.5 px |
| 2.3 Count and actions | Done | Kept at 14 px |
| 2.3 Row | Done | 44 px minimum, 12 px sides and extra top gap |
| 2.3 First ticket | Done | 4 px gap |
| 3 Settings sign out | Done | Scoped 48 px red pill, 20 px sides, 15/700, separate error |
| Settings Jira | Done | Single row button, 44 px Manage span, red attention text |
| Settings connections | Done | Accent icons and no dividers |
| Settings colour | Done | 16 px dots and 13/600 label |
| Settings name | Done | What should we call you? |
| Projects Hermes | Done | 52 px soft accent pill with ink text |
| Projects files | Done | 52 px soft row, 14 px radius, 16 px inset, accent clip and 15/600 filename |
| Projects details | Done | Muted 16 px description and adjusted stats and gaps |
| Projects headings | Done | Retained large bold group names |
| Projects Jira | Done | Marks, muted completed titles and plain 14/600 Open Tickets link |
| Projects categories | Done | Ink labels with coloured dots |
| Projects suggestions | Done | 60 px soft rows, round native checkboxes, muted intro and Hermes mark |
| Projects placeholders | Done | What are you working on? and Optional |
| Inbox stars | Done | Work colour and soft accent selected button |
| Inbox selection and summary | Done | Secondary surface, summary radius and padding 16 px, gap 12 px |
| Inbox sender | Done | Dot and coloured initial, 13 px address, muted inactive Text |
| Inbox attachment | Done | Shared file styling with plain 14/600 Save |
| Inbox brief | Done | Sender account dots |
| Inbox HTML | Done | Default body 16 px at 1.5, 24 px margin or 16 through 560. Existing fonts, sanitizer, sandbox and sender overrides retained |
| Inbox details | Done | Muted 13 px labels, 15 px values and 14 px privacy facts |
| Focus names | Done | 15 px, 700 active and 500 otherwise, finished muted |
| Focus controls | Done | 36 × 44 px, 16 px icons, 4 px gaps |
| Focus lengths | Done | Fixed centred 15/600 value and 18/400 controls |
| Focus spacing | Done | Adjusted cards and removed empty step gap |
| Today undated | Done | Muted 13 px second line with space for Do today |
| Today narrow | Done | Task metadata starts at title edge |
| Today study | Done | Raised track and muted arrow |
| Today month | Done | Bold 15 px days, muted adjacent months |
| Today Planning | Done | Accent 14/600 and app chevron |
| Today deletion | Done | Flexible Delete event and adjacent Keep it pill, both 52 px |
| Today exam | Done | Content-width study action with book |
| Study topics | Done | Round badges and semibold names |
| Study removal | Done | Trash icon |
| Study confirmation | Done | Round native checkbox |
| Study suggestion | Done | Hermes mark |
| Study disclosures | Done | History and rescheduling use Planning styling |
| Hermes prompt | Done | Bricolage 32/600 |
| Hermes placeholder | Done | Ask Hermes to plan, move or add… |
| Hermes receipts | Done | Green check only for confirmed saves, semibold Saved |
| Hermes details | Done | Planning link style |
| Offline navigation | Done | Hermes label, same route |
| Offline workspace | Done | Orange offline state |
| Offline banner | Done | Orange cloud and 44 px retry pill |
| Offline mail | Done | Restored cached Today briefing and added offline regression coverage |
| 4 Retained controls | Done | Planning, Run details, Study history, status list and More options arrows stay |
| 4 Data and safety | Done | No API, sync protocol, permission, write or mail policy changes |
| 4 Fixture differences | Done | Excluded event choices and relative times from visual defects |
| 5.1 Checks | Done | Results above |
| 5.2 Captures | Done | 50 new web comparisons in .dcc-local/polish/final |
| 5.3 Full-size pair review | Done | Visually inspected the 50 uncropped pairs at full CSS dimensions (one displayed pixel per CSS px), with additional detail crops. The archive retains the original 2× captures |
| 5.4 Jira comparisons | Done | Web Tickets, Android Tickets and Android project in both modes |
| 5.5 Responsive checks | Done | 320, 390, 560, 561, 800, 1080 and 1440 px. Checked document width, selected controls for overlap and banner clearance |
| 5.6 Themes | Done | Tickets, Settings and Focus across dark and light violet, blue and sage at all seven widths |

## Remaining visible differences

The links below open local comparisons. Web panels show reference, build and difference from left to right. Android pairs show reference then emulator. The images are local artifacts, packaged separately with this report. The checklist records implementation and checks, without implying pixel identity.

- **Android Tickets** retains “in the last 14 days” per the written requirement. The mock omits it. Compose text baselines differ slightly.
- **Android project** keeps the existing smaller header, stats, progress bar and section spacing. The task list starts roughly 20 dp higher and Done roughly 38 dp higher. Matching the absolute positions would change the surrounding project layout.
- **Web Tickets and accounts** show slight differences in glyphs, icon alignment, counter gaps and pill widths. Empty comment send stays dim. The new headings appear behind the New ticket dialog, whose older reference has smaller headings. Browser textareas retain the resize grip.
- **Today and Month** retain Planning below mail, sometimes just beyond the captured viewport. Study progress is within a few pixels of the target. Search widths, row baselines, star sizes and the weight of the study title and email summaries vary slightly. Narrow week numbers are smaller and schedule rows a little closer together. Narrow Settings buttons use the existing brighter background.
- **Notice and Offline** retain the schedule status line, shifting the timeline down. Notice shows the synthetic temporary event and its location line is partially clipped inside a one-hour block. Event block layout was outside this pass. Offline edit controls remain dimmed.
- **Event and task dialogs** keep native date and time rendering, slightly different field widths and gaps, option chevrons and disabled empty-form actions. The narrow event dialog has smaller insets. Delete confirmation hides More options and uses a heavier warning, leaving a shorter dialog.
- **Projects** keeps stronger section headings. The detail progress track is thinner, the planning pill slightly narrower and task groups more compact, placing the attachment about 28 px higher. Narrow New project is shorter horizontally. Edit project keeps the status list, existing labels and attached filename, increasing dialog height. Plan retains the chevron and calendar date format. Jira status marks rely on available task status names and completion, so custom workflow names can be ambiguous.
- **Inbox** has minor differences in segmented widths, icon size, brief height and list baselines. Formatted mail retains the system font, darker text, smaller corner radius and 16 px narrow margin, changing line breaks. The margin is chosen when formatting, so resizing an already cached message can retain its initial margin. The details dialog is taller because it keeps the full privacy explanation and timestamp.
- **Focus** has small alignment differences in icons, labels, progress and button positions. The empty card gap now matches. **Hermes** keeps Run details. Confirmed side-panel checks make the longer title wrap. Bubble widths, receipt gaps, disabled send colour and starter chip spacing differ slightly.
- **Study** keeps the solid upload outline, smaller clip, validation help, session controls and Study history. Expanded content extends below the reference frame and scrolls. **Settings** uses the required red Jira warning. Light swatches follow active theme colours. The shield is smaller and mail guidance wraps, pushing Save rules down one line.
- **Sign-in** has no material layout difference. Across screens, font rasterization and fractional placement produce small edge differences. Test values such as selected calendar, relative time, populated fields and message addresses differ between fixtures.

## Comparison index

### Android

- [JiraProject](.dcc-local/polish/phone/JiraProject-pair.png)
- [JiraProjectLight](.dcc-local/polish/phone/JiraProjectLight-pair.png)
- [Phone](.dcc-local/polish/phone/Phone-pair.png)
- [PhoneLight](.dcc-local/polish/phone/PhoneLight-pair.png)

### Web

- [Blue](.dcc-local/polish/final/Blue-side.png)
- [DeleteEvent](.dcc-local/polish/final/DeleteEvent-side.png)
- [EditEvent](.dcc-local/polish/final/EditEvent-side.png)
- [EditProject](.dcc-local/polish/final/EditProject-side.png)
- [EditTask](.dcc-local/polish/final/EditTask-side.png)
- [Event](.dcc-local/polish/final/Event-side.png)
- [Focus](.dcc-local/polish/final/Focus-side.png)
- [FocusEmpty](.dcc-local/polish/final/FocusEmpty-side.png)
- [Folded](.dcc-local/polish/final/Folded-side.png)
- [Hermes](.dcc-local/polish/final/Hermes-side.png)
- [HermesNew](.dcc-local/polish/final/HermesNew-side.png)
- [Inbox](.dcc-local/polish/final/Inbox-side.png)
- [JiraProject](.dcc-local/polish/final/JiraProject-side.png)
- [LAccounts](.dcc-local/polish/final/LAccounts-side.png)
- [LEvent](.dcc-local/polish/final/LEvent-side.png)
- [LFocus](.dcc-local/polish/final/LFocus-side.png)
- [LHermes](.dcc-local/polish/final/LHermes-side.png)
- [LInbox](.dcc-local/polish/final/LInbox-side.png)
- [LNewTicket](.dcc-local/polish/final/LNewTicket-side.png)
- [LProjects](.dcc-local/polish/final/LProjects-side.png)
- [LSettings](.dcc-local/polish/final/LSettings-side.png)
- [LSignIn](.dcc-local/polish/final/LSignIn-side.png)
- [LTickets](.dcc-local/polish/final/LTickets-side.png)
- [LToday](.dcc-local/polish/final/LToday-side.png)
- [MInbox](.dcc-local/polish/final/MInbox-side.png)
- [MProjects](.dcc-local/polish/final/MProjects-side.png)
- [MToday](.dcc-local/polish/final/MToday-side.png)
- [MailDetails](.dcc-local/polish/final/MailDetails-side.png)
- [Main](.dcc-local/polish/final/Main-side.png)
- [Message](.dcc-local/polish/final/Message-side.png)
- [Month](.dcc-local/polish/final/Month-side.png)
- [NEvent](.dcc-local/polish/final/NEvent-side.png)
- [NFocus](.dcc-local/polish/final/NFocus-side.png)
- [NHermes](.dcc-local/polish/final/NHermes-side.png)
- [NInbox](.dcc-local/polish/final/NInbox-side.png)
- [NMessage](.dcc-local/polish/final/NMessage-side.png)
- [NProjects](.dcc-local/polish/final/NProjects-side.png)
- [NToday](.dcc-local/polish/final/NToday-side.png)
- [NewProject](.dcc-local/polish/final/NewProject-side.png)
- [Notice](.dcc-local/polish/final/Notice-side.png)
- [Offline](.dcc-local/polish/final/Offline-side.png)
- [Plan](.dcc-local/polish/final/Plan-side.png)
- [Prepare](.dcc-local/polish/final/Prepare-side.png)
- [PrepareMore](.dcc-local/polish/final/PrepareMore-side.png)
- [Projects](.dcc-local/polish/final/Projects-side.png)
- [Sage](.dcc-local/polish/final/Sage-side.png)
- [Settings](.dcc-local/polish/final/Settings-side.png)
- [SignIn](.dcc-local/polish/final/SignIn-side.png)
- [TToday](.dcc-local/polish/final/TToday-side.png)
- [Tickets](.dcc-local/polish/final/Tickets-side.png)
