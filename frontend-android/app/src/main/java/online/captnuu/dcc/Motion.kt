package online.captnuu.dcc

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

internal object Motion {
    const val Fast = 120
    const val Standard = 220
    const val Enter = 300
    const val Exit = 220
    const val TabOut = 80
    const val TabIn = 140
    const val SavedFeedback = 1800L
    const val UndoWindow = 400L
    const val Pressed = .98f
    val PageShift = 32.dp
    val DayShift = 16.dp
    val Moving = CubicBezierEasing(.2f, 0f, 0f, 1f)
    val Leaving = CubicBezierEasing(.3f, 0f, 1f, 1f)

    fun <T> move(duration: Int = Standard) = tween<T>(duration, easing = Moving)
    fun <T> leave(duration: Int = Exit) = tween<T>(duration, easing = Leaving)
    fun <T> settle() = spring<T>(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)
}

// View.performHapticFeedback respects the user's system and per-view preferences.
internal fun View.lightTick() = performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)

@Composable
internal fun Modifier.dccPress(
    shape: Shape,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    label: String? = null,
    onClick: () -> Unit
): Modifier {
    val source = remember { MutableInteractionSource() }
    return pressScale(source, enabled).graphicsLayer {
        this.shape = shape
        clip = true
    }.clickable(
        interactionSource = source, indication = ripple(color = LocalDccColors.current.ac),
        enabled = enabled, role = role, onClickLabel = label, onClick = onClick
    )
}

@Composable private fun Modifier.pressScale(source: MutableInteractionSource, enabled: Boolean): Modifier {
    val pressed = source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (enabled && pressed.value) Motion.Pressed else 1f,
        Motion.move(Motion.Fast), label = "Press"
    )
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

// Share the Material control's interaction source so there is just one click
// target and the native focus, semantics and clipped ripple stay intact.
@Composable internal fun MotionTextButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = ButtonDefaults.textShape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    TextButton(onClick, modifier.pressScale(source, enabled), enabled, shape, colors,
        interactionSource = source, contentPadding = contentPadding, content = content)
}

@Composable internal fun MotionIconButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    IconButton(onClick, modifier.pressScale(source, true), interactionSource = source, content = content)
}
