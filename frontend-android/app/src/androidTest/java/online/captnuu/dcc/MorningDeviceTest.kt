package online.captnuu.dcc

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject

class MorningDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app get() = compose.activity.application as DccApplication
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    private val owner = "a".repeat(64)
    private fun guard() {
        assumeTrue(Build.MODEL.contains("sdk"))
        assumeTrue(app.getSharedPreferences("push-v1",0).getString("owner",null) in listOf(null,owner))
        assumeTrue(EncryptedSessionStorage(app).read()?.contains("synthetic-only") != false)
    }

    private fun state(): WorkspaceState {
        val day = LocalDate.now()
        return WorkspaceState(signedIn=true,snapshots=mapOf(
            "calendar" to """{"events":[{"title":"Reading week","allDay":true,"start":"$day","end":"${day.plusDays(1)}"},{"title":"Study group","start":"${day}T10:00","end":"${day}T11:00"}]}""",
            "task" to """{"version":1,"data":{"tasks":[{"id":"1","title":"Return library books","date":"$day"}]}}""",
            "planner" to """{"actions":[]}""",
            "mail" to """{"briefing":[{"override":true,"data":{"sender":"Sam Ortiz","receivedAt":"${Instant.now()}"}}]}"""
        ))
    }

    private suspend fun CoroutineScope.setup(): PushController {
        guard()
        val push = PushController(app,this,{"fake"}){}
        push.bind(owner)
        push.options.first { !it.busy }
        push.update(PushOptions(enabled=true,quiet=true))
        push.options.first { !it.busy }
        return push
    }

    @Test fun sheet() = runBlocking {
        val push = setup()
        val restored=PushController(app,this,{"fake"}){error("unexpected registration")}
        restored.restoreLocal(owner)
        assertTrue(restored.options.value.enabled)
        assertFalse(restored.options.value.busy)
        try {
            push.setMorning(MorningOptions(true))
            var dark by mutableStateOf(true)
            var scale by mutableFloatStateOf(1f)
            compose.activityRule.scenario.onActivity {
                it.enableEdgeToEdge()
                androidx.core.view.WindowCompat.getInsetsController(it.window,it.window.decorView)
                    .hide(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
            }
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(3f,scale)){
                    DccTheme(dark){
                        val c=LocalDccColors.current
                        Box(Modifier.requiredSize(390.dp,844.dp).background(c.bg).testTag("capture"),
                            contentAlignment=androidx.compose.ui.Alignment.BottomCenter){
                            SettingsPage(state(),null,{},TimerAlerts(true,true),if(dark)"dark" else "light",{}){}
                            Box(Modifier.fillMaxSize().background(c.scrim))
                            PushSettings(push){}
                        }
                    }
                }
            }
            for (name in listOf("Setting","SettingLight")) {
                compose.runOnIdle { dark = name=="Setting" }
                compose.onNodeWithText("Every day at 7:30 AM").assertIsDisplayed()
                val image=compose.onNodeWithTag("capture").captureToImage().asAndroidBitmap()
                File(compose.activity.filesDir,"$name.png").outputStream().use {
                    image.compress(Bitmap.CompressFormat.PNG,100,it)
                }
            }
            compose.runOnIdle { scale=2f }
            compose.onNodeWithText("Send test notification").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Morning summary").performScrollTo().assertIsDisplayed()
        } finally { push.clear() }
        Unit
    }

    private fun alerts() = manager.activeNotifications.filter { it.tag==MORNING_CHANNEL }

    @Test fun delivery() = runBlocking {
        val push=setup()
        try {
            assertEquals(MorningOptions(),push.morning.value)
            val now=ZonedDateTime.now().withHour(8)
            var reads=0
            suspend fun fire(user:String?=owner,data:WorkspaceState=state(),slow:Boolean=false) {
                MorningAlarm.deliver(app,false,{user},{data},{
                    reads++
                    if(slow)delay(20000)
                    error("offline")
                },{now})
                delay(450)
            }
            fire()
            assertEquals(0,reads)
            push.setMorning(MorningOptions(true))
            fire(null)
            fire(data=WorkspaceState(signedIn=true))
            assertTrue(alerts().isEmpty())
            val start=System.nanoTime()
            fire(slow=true)
            assertTrue((System.nanoTime()-start)/1000000 in 8000..11500)
            val alert=alerts().single().notification
            assertTrue(alert.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)!!.contains("Reading week"))
            assertEquals(Notification.VISIBILITY_PRIVATE,alert.visibility)
            val safe=alert.publicVersion.extras
            assertEquals("Morning summary",safe.getCharSequence(Notification.EXTRA_TITLE))
            assertEquals("Unlock to see your day",safe.getCharSequence(Notification.EXTRA_TEXT))
            assertNull(safe.getCharSequence(Notification.EXTRA_BIG_TEXT))
            val count=reads
            fire()
            assertEquals(count,reads)
            push.setMorning(MorningOptions(true,451))
            fire(data=state().copy(snapshots=state().snapshots.filterKeys { it=="task" }))
            assertEquals("1 task due",alerts().single().notification.extras.getCharSequence(Notification.EXTRA_TITLE))
            push.update(PushOptions())
            push.options.first { !it.busy }
            delay(400)
            assertTrue(alerts().isEmpty())
            assertTrue(push.morning.value.enabled)
            push.update(PushOptions(enabled=true))
            push.options.first { !it.busy }
            for (switch in listOf(false,true)) {
                push.bind(owner)
                push.options.first { !it.busy }
                push.update(PushOptions(enabled=true))
                push.options.first { !it.busy }
                push.setMorning(MorningOptions(true,452))
                app.morningPrefs().edit().putLong("refresh-calendar",1L).apply()
                fire()
                assertEquals(1,alerts().size)
                if(switch)push.bind("b".repeat(64)) else push.clear()
                delay(400)
                assertTrue(alerts().isEmpty())
                assertTrue(app.morningPrefs().all.isEmpty())
                assertEquals(MorningOptions(),push.morning.value)
            }
        } finally { push.clear() }
    }

    @Test fun independent() = runBlocking {
        guard()
        val gate=CompletableDeferred<Unit>()
        var calls=0
        val push=PushController(app,this,{"fake"}) {
            calls++
            gate.await()
            error("offline")
        }
        try {
            push.bind(owner)
            push.update(PushOptions(enabled=true))
            yield()
            push.setMorning(MorningOptions(true,510))
            gate.complete(Unit)
            push.options.first { !it.busy }
            assertEquals(1,calls)
            assertEquals(MorningOptions(true,510),PushController(app,this,{"fake"}){}.morning.value)
        } finally { push.clear() }
    }

    // Explicit opt-in for a disposable, network-disabled emulator. Retain the fixture
    // across process restarts so the notification shade and launch intent can be inspected.
    @Test fun fixture() = runBlocking {
        val mode=InstrumentationRegistry.getArguments().getString("morningFixture")
        assumeTrue(mode!=null)
        guard()
        val context=app
        val storage=EncryptedSessionStorage(context)
        val authority=EncryptedSessionStorage(context,MAIL_CACHE_AUTHORITY_FILE)
        val cache=EncryptedSessionStorage(context,"workspace.enc")
        val push=PushController(context,this,{"fake"}){}
        if(mode=="clean"){
            assumeTrue(storage.read()?.contains("synthetic-only")==true)
            push.clear()
            storage.clear()
            cache.clear()
            authority.clear()
            return@runBlocking
        }
        if(mode=="seed" || mode=="alarm"){
            assumeTrue(storage.read()==null && cache.read()==null)
            storage.write("daymark_session=synthetic-only; path=/; secure; httponly; max-age=86400")
            authority.write(JSONObject().put("owner",owner).toString())
            cache.write(JSONObject(state().snapshots).toString())
            val controller=setup()
            morningSources.forEach {
                context.morningPrefs().edit().putLong("refresh-$it",System.currentTimeMillis()).apply()
            }
            val time=if(mode=="alarm")LocalTime.now().plusMinutes(1) else LocalTime.now()
            controller.setMorning(MorningOptions(true,time.toSecondOfDay()/60))
            return@runBlocking
        }
        assertTrue(push.morning.value.enabled)
        if(mode=="public"){
            val safe=alerts().single().notification.publicVersion
            manager.notify(MORNING_CHANNEL,731,safe)
        }else{
            context.morningPrefs().edit().remove("shown").apply()
            withContext(Dispatchers.Main) {
                MorningAlarm.stop(context)
                MorningAlarm.receive(context,Intent.ACTION_BOOT_COMPLETED)
            }
            delay(600)
            assertEquals(1,alerts().size)
        }
    }
}
