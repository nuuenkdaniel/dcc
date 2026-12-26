package online.captnuu.dcc

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun RoundAction(
    @DrawableRes icon: Int, label: String, enabled: Boolean = true, onClick: () -> Unit
) {
    val c = LocalDccColors.current
    Box(
        Modifier.size(44.dp).dccPress(CircleShape, enabled, onClick = onClick).background(c.sf),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(icon), label, Modifier.size(22.dp), tint = if (enabled) c.ink else c.mu)
    }
}

/** Horizontal margins are supplied by the tab's scrolling content. */
@Composable
internal fun TabHeader(
    title: String,
    subtitle: String,
    onSettings: () -> Unit,
    newProject: (() -> Unit)? = null,
    canCreate: Boolean = true,
    statusInset: Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
    changeMonth: ((Long) -> Unit)? = null,
    createLabel:String="New project",sync:(()->Unit)?=null, todayAction:(()->Unit)?=null
) {
    val c = LocalDccColors.current
    Row(
        Modifier.fillMaxWidth().testTag("tab-header")
            .padding(top = maxOf(32.dp, statusInset + 6.dp), bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, Modifier.lineBox(DccType.tab, 28f, roundDown = true).semantics { heading() }, c.ink, style = DccType.tab)
            if (subtitle.isNotBlank()) {
                val style = DccType.fig(14, 19.6f, 400).copy(
                    textMotion = androidx.compose.ui.text.style.TextMotion.Animated
                )
                if(sync==null)Text(subtitle, Modifier.lineBox(style, 14f), c.mu, style = style)
                else Row(Modifier.dccPress(CircleShape,onClick=sync),Arrangement.spacedBy(6.dp),Alignment.CenterVertically){
                    Text(subtitle, Modifier.lineBox(style,14f),c.mu,style=style)
                    Glyph(R.drawable.dcc_refresh,16,c.mu)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if(todayAction!=null)TodayButton(todayAction)
            if (changeMonth != null) {
                RoundAction(R.drawable.dcc_back, "Previous month") { changeMonth(-1) }
                RoundAction(R.drawable.dcc_next, "Next month") { changeMonth(1) }
            }
            if (newProject != null) RoundAction(R.drawable.dcc_plus, createLabel, canCreate, newProject)
            RoundAction(R.drawable.dcc_gear, "Settings", onClick = onSettings)
        }
    }
}

@Composable internal fun TodayButton(click:()->Unit) {
    val c=LocalDccColors.current
    Box(Modifier.heightIn(min=44.dp).background(c.acs,CircleShape).dccPress(CircleShape,onClick=click)
        .padding(horizontal=16.dp),Alignment.Center) {
        Text("Today",Modifier.lineBox(fig(14,700),14f),c.ink,style=fig(14,700))
    }
}
