package online.captnuu.dcc

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class DesignFoundationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun themeChangesWhileDeviceAppearanceStaysFixed() {
        val dark = mutableStateOf(true)
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f, 1f)) {
                DccTheme(dark.value) { FoundationSamples() }
            }
        }
        for (night in listOf(true, false)) {
            compose.runOnIdle { dark.value = night }
            compose.waitForIdle()
            compose.runOnIdle {
                val window = compose.activity.window
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                assertEquals(!night, bars.isAppearanceLightStatusBars)
                assertEquals(!night, bars.isAppearanceLightNavigationBars)
            }
            val image = compose.onNodeWithTag("sample").captureToImage().asAndroidBitmap()
            assertEquals(if (night) 0xff10111d.toInt() else 0xfff5f4fa.toInt(), image.getPixel(1, 1))
            val dir = checkNotNull(compose.activity.getExternalFilesDir("design"))
            val name = if (night) "Foundation" else "FoundationLight"
            File(dir, "$name.png").outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        }
    }

    @Test fun pressDoesNotDelayOrLoseATap() {
        var taps = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            DccTheme(true) {
                Box(Modifier.size(48.dp).testTag("press").dccPress(CircleShape) { taps++ })
            }
        }
        val target = compose.onNodeWithTag("press")
        repeat(2) {
            target.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(48)
            target.performTouchInput { up() }
            compose.mainClock.advanceTimeByFrame()
        }
        compose.mainClock.advanceTimeBy(Motion.Fast.toLong() + 32)
        compose.runOnIdle { assertEquals(2, taps) }
        target.assertWidthIsEqualTo(48.dp)
    }
}

@Composable
private fun FoundationSamples() {
    val c = LocalDccColors.current
    val icons = listOf(
        R.drawable.dcc_archive, R.drawable.dcc_back, R.drawable.dcc_bell,
        R.drawable.dcc_book, R.drawable.dcc_cal, R.drawable.dcc_check,
        R.drawable.dcc_clip, R.drawable.dcc_cloud, R.drawable.dcc_down,
        R.drawable.dcc_edit, R.drawable.dcc_filter, R.drawable.dcc_folder,
        R.drawable.dcc_gear, R.drawable.dcc_grip, R.drawable.dcc_list,
        R.drawable.dcc_mail, R.drawable.dcc_more, R.drawable.dcc_next,
        R.drawable.dcc_pause, R.drawable.dcc_pin, R.drawable.dcc_play,
        R.drawable.dcc_plus, R.drawable.dcc_refresh, R.drawable.dcc_reset,
        R.drawable.dcc_search, R.drawable.dcc_send, R.drawable.dcc_shield,
        R.drawable.dcc_star, R.drawable.dcc_sun, R.drawable.dcc_timer,
        R.drawable.dcc_trash, R.drawable.dcc_up, R.drawable.dcc_x,
    )
    Column(Modifier.width(390.dp).height(510.dp).testTag("sample").background(c.bg).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(44.dp))
        Text("Thursday", Modifier.lineBox(DccType.tab, 28f), style = DccType.tab, color = c.ink)
        Spacer(Modifier.height(4.dp))
        val subtitle = DccType.fig(14, 19.6f, 400)
        Text("December 3", Modifier.lineBox(subtitle, 14f), style = subtitle, color = c.mu)
        Spacer(Modifier.height(16.dp))
        Text("30:00", style = DccType.timer, color = c.ink)
        Spacer(Modifier.height(12.dp))
        Text("Tasks", style = DccType.section, color = c.ink)
        Text("2 of 8 done", style = DccType.detail, color = c.mu)
        Spacer(Modifier.height(16.dp))
        listOf(c.sf,c.sf2,c.ln,c.ink,c.mu,c.ac,c.onac,c.acs,c.bad,c.bads,c.school,c.work,c.personal,c.club).chunked(7).forEach { row ->
            Row(Modifier.fillMaxWidth().height(38.dp),horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { Box(Modifier.size(30.dp).background(it,CircleShape)) }
            }
        }
        Spacer(Modifier.height(10.dp))
        icons.chunked(9).forEach { row ->
            Row(Modifier.fillMaxWidth().height(38.dp),horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { Icon(painterResource(it),null,Modifier.size(24.dp),tint = c.ink) }
                if (row.size < 9) Icon(painterResource(if(c.dark) R.drawable.dcc_hermes_mark_dark else R.drawable.dcc_hermes_mark_light),null,Modifier.size(36.dp),tint = Color.Unspecified)
            }
        }
    }
}
