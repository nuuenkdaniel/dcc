package online.captnuu.dcc

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

@Composable
internal fun TabBody(destination: Destination, content: @Composable (Destination) -> Unit) {
    AnimatedContent(destination, Modifier.fillMaxSize(), transitionSpec = {
        (fadeIn(tween(Motion.TabIn, Motion.TabOut, Motion.Moving)) togetherWith
            fadeOut(Motion.leave(Motion.TabOut))).using(null)
    }, label = "Tab") { tab -> content(tab) }
}

@Composable
internal fun TabBar(
    destination: Destination, select: (Destination) -> Unit,
    keyboardVisible: Boolean = false,
    inset: Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    dock: @Composable () -> Unit
) {
    // Workspace excludes keyboards owned by the Hermes and mail dialogs.
    // Keep the draft selection, but leave no dock or tap target above other fields.
    val dockState = rememberSaveableStateHolder()
    if (keyboardVisible) return
    val c = LocalDccColors.current
    Column(Modifier.fillMaxWidth().background(c.sf, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))) {
        dockState.SaveableStateProvider("dock") { dock() }
        Row(Modifier.fillMaxWidth().testTag("main-navigation").windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(start=14.dp,end=14.dp,bottom=maxOf(inset,20.dp))) {
            Destination.entries.forEach { tab ->
                val active = destination == tab
                val icon = when (tab) {
                    Destination.Today -> R.drawable.dcc_sun
                    Destination.Inbox -> R.drawable.dcc_mail
                    Destination.Focus -> R.drawable.dcc_timer
                    Destination.Projects -> R.drawable.dcc_folder
                }
                val tint by animateColorAsState(if (active) c.ac else c.mu, Motion.move(Motion.Fast), label = "Icon")
                val ink by animateColorAsState(if (active) c.ink else c.mu, Motion.move(Motion.Fast), label = "Label")
                Column(Modifier.weight(1f).heightIn(min = 52.dp).semantics { selected = active }
                    .dccPress(CircleShape, role = Role.Tab) { select(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                    Icon(painterResource(icon), null, Modifier.size(24.dp), tint)
                    val style = DccType.fig(12, 16.8f, if (active) 700 else 500).copy(textMotion = TextMotion.Animated)
                    Text(tab.label, Modifier.lineBox(style, 12f), ink, style = style)
                }
            }
        }
    }
}

@Composable
internal fun HermesPill(
    value: TextFieldValue, change: (TextFieldValue) -> Unit, showChat: () -> Unit,
    send: () -> Unit, modifier: Modifier, status: String? = null
) {
    val c = LocalDccColors.current
    val style = DccType.body.copy(color = c.ink, textMotion = TextMotion.Animated)
    BasicTextField(value, change, modifier.height(52.dp).background(c.sf2, CircleShape)
        .testTag("hermes-editor").onFocusChanged { if (it.isFocused) showChat() }
        .semantics { contentDescription = "Hermes" },
        singleLine = true, textStyle = style, cursorBrush = SolidColor(c.ac),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { send() }),
        decorationBox = { editor ->
            Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Icon(painterResource(if (c.dark) R.drawable.dcc_hermes_mark_dark else R.drawable.dcc_hermes_mark_light),
                    status, Modifier.size(26.dp), tint = Color.Unspecified)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.text.isEmpty()) Text("Ask Hermes to plan, move or add…", Modifier.lineBox(style, 15f),
                        c.mu, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
                    editor()
                }
                Box(Modifier.size(32.dp).dccPress(CircleShape) {
                    if (value.text.isBlank()) showChat() else send()
                }.background(c.acs), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.dcc_send), if (value.text.isBlank()) "Open Hermes" else "Send to Hermes",
                        Modifier.size(18.dp), c.ac)
                }
            }
        })
}
