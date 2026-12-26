package online.captnuu.dcc

import android.view.WindowManager
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import kotlinx.coroutines.*

@Composable internal fun EditorOverlay(
    sheet:Boolean, dirty:Boolean, dismiss:()->Unit, busy:Boolean=false, onClosing:()->Unit={},
    content:@Composable (close:()->Unit)->Unit
){
    ProtectEditor()
    val scope=rememberCoroutineScope()
    val progress=remember { Animatable(0f) }
    var height by remember { mutableFloatStateOf(1f) }
    var confirm by remember { mutableStateOf(false) }
    val latestDismiss by rememberUpdatedState(dismiss)
    var closing by remember { mutableStateOf(false) }
    val leave:()->Unit={
        if(!closing){
            closing=true
            onClosing()
            scope.launch {progress.animateTo(0f,Motion.leave());latestDismiss()}
        }
    }
    val close:()->Unit={
        if(!busy&&!closing){
            if(dirty){confirm=true;scope.launch{progress.animateTo(1f,Motion.settle())}}
            else leave()
        }
    }
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false,dismissOnBackPress=false)){
        val window=(LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND) }
        LaunchedEffect(Unit){progress.animateTo(1f,Motion.move(Motion.Enter))}
        PredictiveBackHandler(!busy&&!confirm&&!closing){ events->
            try{
                val start = progress.value
                events.collect {progress.snapTo(start*(1f-it.progress))}
                close()
            }catch(cancel:CancellationException){scope.launch{progress.animateTo(1f,Motion.settle())}}
        }
        Box(Modifier.fillMaxSize().imePadding(),contentAlignment=Alignment.BottomCenter){
            if(sheet)Box(Modifier.fillMaxSize().testTag("sheet-scrim").graphicsLayer{alpha=progress.value}.background(LocalDccColors.current.scrim)
                .clickable(remember{MutableInteractionSource()},indication=null,onClick=close))
            val drag=rememberDraggableState{delta->scope.launch{progress.snapTo((progress.value-delta/height).coerceIn(0f,1f))}}
            Box(Modifier.onSizeChanged{height=it.height.coerceAtLeast(1).toFloat()}.graphicsLayer {
                if(sheet)translationY=(1f-progress.value)*size.height
                else {translationX=(1f-progress.value)*Motion.PageShift.toPx();alpha=progress.value}
            }.then(if(sheet)Modifier.draggable(drag,Orientation.Vertical,enabled=!busy&&!closing,onDragStopped={ velocity->
                if(progress.value<.7f||velocity>height)close() else progress.animateTo(1f,Motion.settle())
            })else Modifier)){content(close)}
        }
        if(confirm) DecisionSheet(
            title = "Discard changes?",
            message = "Your unsaved edits will be lost.",
            cancel = "Keep editing", accept = "Discard",
            dismiss = { confirm=false }, destructive = true
        ) { confirm=false; leave() }
    }
}

@Composable internal fun DecisionSheet(
    title:String, message:String, cancel:String, accept:String,
    dismiss:()->Unit, destructive:Boolean=false, enabled:Boolean=true, confirm:()->Unit
) {
    // Back, drag, the scrim and the close icon always take the safe path.
    var accepted by remember { mutableStateOf<Boolean?>(null) }
    val latestConfirm by rememberUpdatedState(confirm)
    val latestCancel by rememberUpdatedState(dismiss)
    val currentEnabled by rememberUpdatedState(enabled)
    EditorOverlay(true, false, {
        if(accepted==true && currentEnabled) latestConfirm() else latestCancel()
    }, onClosing = { if(accepted==null) accepted=false }) { close ->
        SheetBody(title, close) {
            Text(message, style=fig(15), color=LocalDccColors.current.ink)
            val stacked = cancel.length + accept.length > 24 || LocalDensity.current.fontScale > 1.15f
            @Composable fun actions(modifier:Modifier) {
                ActionButton(cancel, modifier, primary=false, click=close)
                ActionButton(accept, modifier, enabled=enabled, danger=destructive) {
                    if(accepted==null){ accepted=true; close() }
                }
            }
            if(stacked) Column(verticalArrangement=Arrangement.spacedBy(8.dp)) { actions(Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) { actions(Modifier.weight(1f)) }
        }
    }
}

@Composable internal fun SheetBody(title:String,close:()->Unit,subtitle:String="",inset:Dp=WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    action:(@Composable ()->Unit)?=null,body:@Composable ColumnScope.()->Unit){
    val c=LocalDccColors.current
    // Cap tall sheets without stretching the draggable hit area over the scrim.
    Column(Modifier.fillMaxWidth().layout { measurable, bounds ->
        val limit=if(bounds.hasBoundedHeight)(bounds.maxHeight*.92f).toInt().coerceAtLeast(bounds.minHeight) else bounds.maxHeight
        val sheet=measurable.measure(bounds.copy(maxHeight=limit))
        layout(sheet.width,sheet.height){sheet.placeRelative(0,0)}
    }
        .background(c.sf,RoundedCornerShape(topStart=28.dp,topEnd=28.dp)).verticalScroll(rememberScrollState())
        .padding(start=20.dp,end=20.dp,top=10.dp,bottom=maxOf(inset,16.dp)),Arrangement.spacedBy(12.dp)){
        Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp,4.dp).background(c.ln,CircleShape))
        Row(Modifier.fillMaxWidth(),Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
            Column(Modifier.weight(1f),Arrangement.spacedBy(4.dp)){
                Text(title,color=c.ink,style=DccType.sheet)
                if(subtitle.isNotBlank())Text(subtitle,color=c.mu,style=fig(14))
            }
            action?.invoke()
            Box(Modifier.size(44.dp).dccPress(CircleShape,onClick=close).background(c.sf2),Alignment.Center){Glyph(R.drawable.dcc_x,22,c.ink,"Close")}
        }
        body()
    }
}

@Composable internal fun FullPage(title:String,close:()->Unit,back:Boolean=false,top:Dp=WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
    bottom:Dp=WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),footer:(@Composable ()->Unit)?=null,
    body:@Composable ColumnScope.()->Unit){
    val c=LocalDccColors.current
    Column(Modifier.fillMaxSize().background(c.bg)){
        Row(Modifier.fillMaxWidth().padding(start=16.dp,end=16.dp,top=maxOf(32.dp,top+6.dp),bottom=8.dp),
            Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
            RoundAction(if(back)R.drawable.dcc_back else R.drawable.dcc_x,if(back)"Back" else "Close",onClick=close)
            Text(title,color=c.ink,style=DccType.page)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start=20.dp,end=20.dp,top=8.dp,
            bottom=if(footer==null)maxOf(bottom,20.dp) else 20.dp),Arrangement.spacedBy(18.dp),content=body)
        if(footer!=null)Box(Modifier.fillMaxWidth().padding(start=20.dp,end=20.dp,top=12.dp,bottom=maxOf(24.dp,bottom))){footer()}
    }
}

@Composable internal fun ProtectEditor(){
    val editors=LocalEditors.current
    DisposableEffect(editors) {
        val owner=Any()
        editors?.add(owner)
        onDispose { editors?.remove(owner) }
    }
}
