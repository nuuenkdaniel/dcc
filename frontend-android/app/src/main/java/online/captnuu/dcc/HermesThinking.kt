package online.captnuu.dcc

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun HermesThinking() {
    val transition = rememberInfiniteTransition(label = "Hermes")
    val phase = transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "Orbit"
    )
    val primary = MaterialTheme.colorScheme.primary
    val accent = MaterialTheme.colorScheme.tertiary
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Canvas(Modifier.size(36.dp)) {
            val t = phase.value * 2 * PI
            val radius = size.minDimension / 2
            drawCircle(primary.copy(alpha = .09f), radius * (.87f + .12f * sin(t).toFloat()))
            repeat(12) { i ->
                val a = i * PI / 6
                val wave = (.5 + .5 * cos(a - t)).toFloat()
                val outer = radius * (.64f + .22f * wave + .06f * sin(3 * a - 2 * t).toFloat())
                rotate(i * 30f + 12f * sin(t).toFloat()) {
                    drawLine(lerp(accent, primary, wave), center - Offset(0f, radius * .32f),
                        center - Offset(radius * .14f, outer), radius * .115f, StrokeCap.Round,
                        alpha = .42f + .58f * wave)
                }
            }
        }
        Text("Thinking…", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
