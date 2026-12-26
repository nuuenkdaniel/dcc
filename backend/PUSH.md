# DCC Android push notifications

Push is opt-in and disabled on the server unless `DCC_FCM_PROJECT` is set. DCC API owns the queue. Web and Android clients do not receive server credentials. No Google Analytics setup is needed.

## Setup

1. Use a Firebase project with the Android app ID `online.captnuu.dcc`. Place the client configuration in the ignored `frontend-android/app/google-services.json` before building. The benchmark app has a different ID and skips Google Services processing.
2. Enable the Firebase Cloud Messaging HTTP v1 API. Assign the sender service account a custom role containing only `cloudmessaging.messages.create`.
3. On approved deployment install the updated backend dependencies with the lockfile. Configure Google Application Default Credentials for the API service only. If a service account file is used, keep it outside the checkout and backups of source, for example `/etc/dcc/dcc-fcm.json` owned by root with group dcc and mode 0640. Set `GOOGLE_APPLICATION_CREDENTIALS` to this path and `DCC_FCM_PROJECT` to the Firebase project ID. Never put the key in the Android app, environment variable contents or Git.
4. Sign in, open Settings → Notifications, grant notification access and enable push. Send a test with the app open and again with it in the background. The test skips quiet hours. “Test queued” only confirms a database write. Confirm delivery on the device. Check the Jira channel and Projects navigation separately.

## Behavior

- POST `/api/v1/push` requires the normal authenticated session, origin and matching workspace owner. Operations are register, unregister and test. Each registration belongs to the current device and session. Session deletion cascades to devices and unsent jobs. Offline logout drops the local binding immediately, so late messages are ignored. Server cleanup removes expired sessions and stale registrations.
- A successful Jira sync compares site-qualified ticket IDs with the last successful snapshot. Initial connection and reconnection are silent. At most one generic notification per changed site is queued for each subscribed device per sync. No Jira writes or ticket content are sent to Google.
- The API claims due jobs every five seconds with a two-minute lease. Retries reuse the event ID with exponential backoff and jitter. Each job gets at most seven attempts. Test jobs expire after two minutes, assignment jobs after 24 hours. Unregistered tokens are removed. The device suppresses duplicates, unrecognized categories and quiet-hour assignments. Android force-stop and OS delivery restrictions may prevent receipt.
- The synthetic database test requires an isolated `DCC_WORKSPACE_TEST_DB`. No Firebase credentials are needed to run the automated tests.
