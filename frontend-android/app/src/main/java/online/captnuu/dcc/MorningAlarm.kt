package online.captnuu.dcc

import androidx.core.content.edit

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.*
import java.time.*

internal const val OPEN_MORNING = "online.captnuu.dcc.OPEN_MORNING"
private const val FIRE = "online.captnuu.dcc.MORNING_ALARM"
internal const val MORNING_CHANNEL = "morning-summary"
private const val ID = 731
internal const val DEFAULT_MORNING = 450

internal fun morningTime(day: LocalDate, minute: Int, zone: ZoneId): ZonedDateTime =
    day.atTime(minute / 60, minute % 60).atZone(zone)

internal fun nextMorning(now: ZonedDateTime, minute: Int): ZonedDateTime {
    val today = morningTime(now.toLocalDate(), minute, now.zone)
    return if (today > now) today else morningTime(now.toLocalDate().plusDays(1), minute, now.zone)
}

internal fun morningDue(now: ZonedDateTime, minute: Int, shown: String?, boot: Boolean): Boolean {
    if (shown == now.toLocalDate().toString()) return false
    val late = Duration.between(morningTime(now.toLocalDate(), minute, now.zone), now)
    return !late.isNegative && (!boot || late <= Duration.ofHours(3))
}

internal object MorningAlarm {
    private fun pending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, ID, Intent(context, MorningReceiver::class.java).setAction(FIRE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun dismiss(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(MORNING_CHANNEL, ID)
    }

    fun stop(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(pending(context))
        dismiss(context)
    }

    private fun owner(context: Context): String? {
        val push = context.getSharedPreferences("push-v1", Context.MODE_PRIVATE)
        return push.getString("owner", null)?.takeIf {
            push.getBoolean("enabled", false) && context.morningPrefs().getBoolean("enabled", false)
        }
    }

    fun schedule(context: Context, now: ZonedDateTime = ZonedDateTime.now()) {
        if (owner(context) == null) return
        val minute = context.morningPrefs().getInt("minute", DEFAULT_MORNING)
        val at = nextMorning(now, minute).toInstant().toEpochMilli()
        val alarms = context.getSystemService(AlarmManager::class.java)
        val operation = pending(context)
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
                return
            } catch (_: SecurityException) {
                // Permission can be revoked between checking and setting the alarm.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
    }

    internal fun notification(context: Context, summary: MorningSummary, now: ZonedDateTime): Notification {
        val timeout = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(now.zone)).toMillis()
        fun builder() = Notification.Builder(context, MORNING_CHANNEL)
            .setSmallIcon(R.drawable.dcc_bell).setColor(0xff5f4b9e.toInt()).setTimeoutAfter(timeout)
        val public = builder().setContentTitle("Morning summary").setContentText("Unlock to see your day")
            .setVisibility(Notification.VISIBILITY_PUBLIC).build()
        // Standard launch mode keeps the previous activity and its editor intact underneath.
        val tap = PendingIntent.getActivity(context, ID,
            Intent(context, MainActivity::class.java).setAction(OPEN_MORNING),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return builder().setContentTitle(summary.title).setContentText(summary.line)
            .setStyle(Notification.BigTextStyle().bigText(summary.expanded))
            .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(public)
            .setAutoCancel(true).setContentIntent(tap).build()
    }

    // All publication and duplicate checks run together on the main dispatcher.
    @SuppressLint("MissingPermission")
    internal suspend fun deliver(
        context: Context, boot: Boolean, session: () -> String?,
        snapshot: () -> WorkspaceState, refresh: suspend () -> Unit,
        clock: () -> ZonedDateTime = { ZonedDateTime.now() }
    ) {
        val account = owner(context) ?: return
        val prefs = context.morningPrefs()
        val minute = prefs.getInt("minute", DEFAULT_MORNING)
        fun due(now: ZonedDateTime) = morningDue(now, minute, prefs.getString("shown", null), boot)
        val start = clock()
        if (!due(start)) return
        withTimeoutOrNull(8_000L) {
            try { refresh() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Use previously confirmed data. */ }
        }
        if (session() != account) return
        val now = clock()
        if (now.toLocalDate() != start.toLocalDate()) return
        val data = snapshot()
        val times = context.morningRefreshTimes()
        val summary = withContext(Dispatchers.Default) {
            morningSummary(data, now.toInstant(), now.zone, times)
        } ?: return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel(MORNING_CHANNEL, "Morning summary", NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(MORNING_CHANNEL).importance == NotificationManager.IMPORTANCE_NONE) return
        if (owner(context) != account || session() != account ||
            prefs.getInt("minute", DEFAULT_MORNING) != minute || !due(start)) return
        manager.notify(MORNING_CHANNEL, ID, notification(context, summary, now))
        prefs.edit { putString("shown", now.toLocalDate().toString()) }
    }

    suspend fun receive(app: DccApplication, action: String?) {
        if (owner(app) == null) return
        schedule(app)
        if (action != FIRE && action != Intent.ACTION_BOOT_COMPLETED) return
        val model = app.workspace
        if (!model.state.value.restoring && model.morningOwner() == null) {
            stop(app)
            return
        }
        deliver(app, action == Intent.ACTION_BOOT_COMPLETED, model::morningOwner,
            { model.state.value.copy(signedIn = model.morningOwner() != null) },
            { model.refreshMorning() })
        if (model.morningOwner() == null && !model.state.value.restoring) stop(app)
    }
}

class MorningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try { MorningAlarm.receive(context.applicationContext as DccApplication, intent.action) }
            catch (_: Exception) { /* Never log workspace data. */ }
            finally { result.finish() }
        }
    }
}
