package online.captnuu.dcc

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class PushNotificationTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val app=instrumentation.targetContext.applicationContext as Application

    @Test fun privateAlertsAndLogout()=runBlocking {
        assumeTrue(Build.FINGERPRINT.contains("emu")||Build.MODEL.contains("sdk"))
        val prefs=app.getSharedPreferences("push-v1",Context.MODE_PRIVATE)
        assumeTrue(!prefs.contains("owner"))
        val nm=app.getSystemService(NotificationManager::class.java)
        val owner="a".repeat(64)
        var device=""
        val operations=mutableListOf<String>()
        val controller=PushController(app,this,{"synthetic-token-for-device"}){
            operations.add(it.getString("op"))
            device=it.getString("device")
        }
        fun alerts()=nm.activeNotifications.filter{it.tag=="dcc-push"}
        fun alert(category:String)=mapOf("event" to UUID.randomUUID().toString(),"device" to device,"category" to category)
        try{
            controller.bind(owner)
            controller.update(PushOptions(enabled=true))
            withTimeout(5000){controller.options.first{!it.busy&&it.enabled}}
            assertEquals(listOf("register"),operations)
            val jira=alert("jira")
            app.displayPush(jira+("title" to "Private ticket"))
            withTimeout(5000){while(alerts().isEmpty())delay(100)}
            val n=alerts().single().notification
            assertEquals("jira-assignments",n.channelId)
            assertFalse(n.extras.toString().contains("Private ticket"))
            assertNotNull(n.contentIntent)
            nm.cancel("dcc-push",1)
            app.displayPush(jira)
            app.displayPush(alert("test")+("device" to "other"))
            delay(400)
            assertTrue(alerts().isEmpty())
            app.displayPush(alert("test"))
            withTimeout(5000){while(alerts().isEmpty())delay(100)}
            assertEquals("push-tests",alerts().single().notification.channelId)
            controller.clear()
            app.displayPush(alert("test"))
            delay(400)
            assertTrue(alerts().isEmpty())
        }finally{controller.clear()}
    }
}
