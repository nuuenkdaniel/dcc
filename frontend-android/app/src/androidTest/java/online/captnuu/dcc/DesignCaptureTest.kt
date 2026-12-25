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

class DesignCaptureTest {
    @Test fun tabBars() {
        var tab by mutableStateOf(Destination.Today)
        var dark by mutableStateOf(true)
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f, 1f)) {
                DccTheme(dark) {
                    Box(Modifier.width(390.dp).background(LocalDccColors.current.bg).testTag("capture")) {
                        TabBar(tab, {}, inset = 0.dp) {
                            Box(Modifier.padding(start=14.dp,end=14.dp,top=12.dp,bottom=6.dp)) {
                                HermesPill(androidx.compose.ui.text.input.TextFieldValue(), {}, {}, {}, Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }
        for (item in Destination.entries) for (night in listOf(true, false)) {
            compose.runOnIdle { tab = item; dark = night }
            compose.waitForIdle()
            capture(headers[item.ordinal].name + (if (night) "" else "Light") + "Bar")
        }
    }

    @Test fun tabInterrupt() {
        var tab by mutableStateOf(Destination.Today)
        compose.mainClock.autoAdvance = false
        compose.setContent { DccTheme(true) { TabBody(tab) { androidx.compose.material3.Text(it.name) } } }
        compose.runOnIdle { tab = Destination.Focus }
        compose.mainClock.advanceTimeBy(Motion.TabOut.toLong() / 2)
        compose.runOnIdle { tab = Destination.Today }
        compose.mainClock.advanceTimeBy(Motion.Standard * 3L)
        compose.onNodeWithText("Today").assertIsDisplayed()
        compose.onNodeWithText("Focus").assertDoesNotExist()
    }
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private data class Header(val name: String, val title: String, val subtitle: String)
    private val headers = listOf(
        Header("Main", "Thursday", "December 3"),
        Header("Inbox", "Inbox", "6 of 214 messages on this phone"),
        Header("Focus", "Focus", "75 minutes for the linear algebra final"),
        Header("Projects", "Projects", "4 active")
    )

    @Test fun tabHeaders() {
        var sample by mutableStateOf(headers.first())
        var dark by mutableStateOf(true)
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f, 1f)) {
                DccTheme(dark) {
                    Box(Modifier.width(390.dp).background(LocalDccColors.current.bg).testTag("capture").padding(horizontal = 20.dp)) {
                        TabHeader(sample.title, sample.subtitle, {}, if (sample.name == "Projects") ({}) else null, statusInset = 0.dp)
                    }
                }
            }
        }
        for (header in headers) for (night in listOf(true, false)) {
            compose.runOnIdle { sample = header; dark = night }
            compose.waitForIdle()
            val name = header.name + if (night) "" else "Light"
            capture(name + "Header")
        }
    }

    private fun capture(name: String) {
        val bitmap = compose.onNodeWithTag("capture").captureToImage().asAndroidBitmap()
        val dir = checkNotNull(compose.activity.getExternalFilesDir("design"))
        File(dir, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
