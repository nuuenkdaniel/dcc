package online.captnuu.dcc

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.clearAndSetSemantics

/** Keep exiting rows until their transition settles. Reusing the same key
 * reverses an interrupted exit instead of creating a second copy. */
@Composable internal fun <T> MovingRows(
    rows:List<T>, id:(T)->String, animate:Boolean=true, spacing:Dp=0.dp,
    content:@Composable (T,Boolean)->Unit
) {
    val active=rows.associateBy(id)
    var retained by remember { mutableStateOf(rows) }
    var loaded by remember { mutableStateOf(rows.isNotEmpty()) }
    val order=rows.toMutableList()
    val previous=retained.mapTo(mutableSetOf(),id)
    if(animate) retained.forEachIndexed { index,old ->
        if(id(old) !in active) order.add(index.coerceAtMost(order.size),old)
    }
    SideEffect {
        if(rows.isNotEmpty()) loaded=true
        if(retained!=order) retained=order
    }
    val ids=order.map(id)
    val reordered=remember(ids,animate) {
        animate && ids.toSet()==previous && ids!=retained.map(id)
    }
    if(order.isEmpty()) return
    Column(verticalArrangement=Arrangement.spacedBy(spacing)) {
        for (item in order) {
            val rowId = id(item)
            key(rowId) {
                MovingRow(
                    present = rowId in active,
                    initiallyVisible = !animate || !loaded || rowId in previous,
                    reordered = reordered,
                    onExited = { retained = retained.filterNot { id(it) == rowId } }
                ) { present -> content(item, present) }
            }
        }
    }
}

@Composable private fun MovingRow(
    present: Boolean, initiallyVisible: Boolean, reordered: Boolean,
    onExited: () -> Unit, content: @Composable (Boolean) -> Unit
) {
    val visibility = remember { MutableTransitionState(initiallyVisible) }
    visibility.targetState = present
    val exited = !present && visibility.isIdle && !visibility.currentState
    LaunchedEffect(exited) { if (exited) onExited() }
    val semantics = if (present) Modifier else Modifier.clearAndSetSemantics {}
    AnimatedVisibility(
        visibleState = visibility,
        modifier = Modifier.rowPlacement(reordered).then(semantics),
        enter = fadeIn(Motion.move()) + expandVertically(Motion.move()),
        exit = fadeOut(Motion.leave()) + shrinkVertically(Motion.leave())
    ) { content(present) }
}

/** Animate a change of slot relative to the list, never relative to the window.
 * The parent may scroll without restarting this transition. */
@Composable internal fun Modifier.rowPlacement(enabled:Boolean):Modifier {
    var y by remember { mutableStateOf<Float?>(null) }
    val top=y
    val animated=if(top!=null) animateFloatAsState(top,if(enabled) Motion.move() else snap(),label="Row position") else null
    return onPlaced { y=it.positionInParent().y }.graphicsLayer {
        translationY=if(!enabled || animated==null)0f else animated.value-(y?:0f)
    }
}
