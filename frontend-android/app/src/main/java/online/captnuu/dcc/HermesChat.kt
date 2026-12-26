package online.captnuu.dcc

import android.os.Build
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.input.key.*
import org.json.JSONObject

internal val HermesChatImeBottom=SemanticsPropertyKey<Int>("HermesChatImeBottom")
internal val HermesChatMenuState=SemanticsPropertyKey<String>("HermesChatMenuState")
// Workspace provides this around both production and fixture hosts. Claim IME
// ownership in the opening event, before the Dialog can show its keyboard.
internal val LocalHermesModalVisibility=staticCompositionLocalOf<(Boolean)->Unit>{{}}

/** Modal window, not a replacement composition for the workspace. Dismissal is
 * deliberately presentation-only: no controller close, abort, edit or network. */
@OptIn(ExperimentalComposeUiApi::class,ExperimentalLayoutApi::class)
@Composable internal fun HermesChatHost(state:HermesState,onEdit:(String)->Unit,onSend:()->Unit,onNew:()->Unit,onRead:()->Unit,onClearChat:()->Unit,modifier:Modifier,onRecover:()->Unit){
    val modalVisibility=LocalHermesModalVisibility.current
    key(state.ownerKey){
        var open by rememberSaveable{mutableStateOf(false)}
        // Restoring a visible chat after rotation is not a new entrance.
        var entering by remember{mutableStateOf(false)}
        var continueChoice by remember{mutableStateOf(false)}
        var legacyDetails by remember{mutableStateOf(false)}
        // Covers restored-open composition, owner changes and host disposal in
        // addition to the synchronous input/close paths. No controller operation.
        SideEffect{modalVisibility(open)}
        DisposableEffect(modalVisibility){onDispose{modalVisibility(false)}}
        val closing=remember{mutableStateOf(false)}
        val text=if(answering(state))state.answer else state.draft
        var start by rememberSaveable{mutableStateOf(text.length)};var end by rememberSaveable{mutableStateOf(text.length)}
        var composition by remember{mutableStateOf<TextRange?>(null)}
        var compositionText by remember{mutableStateOf(text)}
        val value=TextFieldValue(text,TextRange(start.coerceIn(0,text.length),end.coerceIn(0,text.length)),composition?.takeIf{text==compositionText&&it.max<=text.length})
        val change:(TextFieldValue)->Unit={v->if(!closing.value){start=v.selection.start;end=v.selection.end;composition=v.composition;compositionText=v.text;if(v.text!=text)onEdit(v.text)}}
        val workspaceFocus=LocalFocusManager.current;val keyboard=LocalSoftwareKeyboardController.current
        val list=rememberLazyListState();var displayed by rememberSaveable{mutableStateOf("")}
        val showChat={if(!open){displayed="";entering=true};modalVisibility(true);closing.value=false;open=true}
        val close={closing.value=true;workspaceFocus.clearFocus(force=true);keyboard?.hide();open=false;modalVisibility(false)}
        val canSend=state.storageReady&&!state.busy&&!state.receiptChecking&&text.isNotBlank()
        val send={if(canSend){showChat();if(!state.conversationFirst&&state.available&&(needsHermesClose(state)||repeatsUnconfirmedHermesRequest(state)))continueChoice=true else onSend()}}
        // This is a typeable entrance, not a second selection owner. Focus/click
        // and blur may collapse its cursor without editing text; those callbacks
        // must not replace the chat's saved range or reopen a dismissed window.
        HermesPill(value, { v -> if (v.text != text) { showChat(); change(v) } }, showChat, send, modifier,
            when {
                state.busy -> "Chat request pending"
                state.rootKey != null || state.timeline.isNotEmpty() || state.archive.isNotEmpty() || state.receipt != null -> "Resume local chat"
                else -> null
            })
        LaunchedEffect(open){if(open)workspaceFocus.clearFocus(force=true)}
        // Reuse the transcript across dialog openings and IME animation frames.
        val cachedHistory = remember(state.timeline,state.archive,state.receipt,state.conversationFirst,state.historyReady,state.view,state.submitted) {
            lazy { transcript(state) }
        }
        if(open)Dialog(onDismissRequest={},properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false,dismissOnClickOutside=false,dismissOnBackPress=false)){
            // Menu ownership must outlive either adaptive trigger/editor node.
            var menuOpen by remember{mutableStateOf(false)}
            val imeInsets=WindowInsets.ime
            val imeBottom=imeInsets.getBottom(LocalDensity.current)
            val windowFocused=LocalWindowInfo.current.isWindowFocused
            var menuHadKeyboard by remember{mutableStateOf(false)}
            var restoreMenuKeyboard by remember{mutableStateOf(false)}
            var editorFocusAllowed by remember{mutableStateOf(true)}
            var keyboardDismissed by remember{mutableStateOf(false)}
            var keyboardHidePending by remember{mutableStateOf(false)}
            var hadEditorIme by remember{mutableStateOf(false)}
            var confirmClose by remember{mutableStateOf(false)}
            var confirmRecovery by remember{mutableStateOf(false)}
            var menuSelection by remember{mutableStateOf(value.selection)}
            var menuSelectionFenced by remember{mutableStateOf(false)}
            var editorLayoutIme by remember{mutableStateOf(-1)}
            val density=LocalDensity.current
            val imeTarget=WindowInsets.imeAnimationTarget.getBottom(density)
            var menuViewport by remember{mutableStateOf(Rect.Zero)}
            var menuAnchor by remember{mutableStateOf(Rect.Zero)}
            var editorFocused by remember{mutableStateOf(false)}
            var menuEvents by remember{mutableStateOf(listOf<String>())}
            // Bounded geometry/lifecycle evidence only; never draft/message text.
            val menuEvent:(String)->Unit={event->menuEvents=(menuEvents+event).takeLast(12)}
            val dismissMenu:(String)->Unit={reason->
                menuEvent("dismiss:$reason")
                restoreMenuKeyboard=menuHadKeyboard&&reason!="close-request"&&reason!="new"&&reason!="recover"&&!closing.value
                editorFocusAllowed=restoreMenuKeyboard
                menuOpen=false
            }
            val openMenu={
                menuHadKeyboard=imeBottom>0;menuSelection=value.selection
                menuSelectionFenced=true
                restoreMenuKeyboard=false;editorFocusAllowed=false
                menuEvent("trigger:open ime=$menuHadKeyboard");menuOpen=true
            }
            val chatFocus=LocalFocusManager.current;val chatKeyboard=LocalSoftwareKeyboardController.current
            // Fence synchronous selection-collapse callbacks before clearing focus.
            val rise = remember { Animatable(if(entering)0f else 1f) }
            val closeDialog: () -> Unit = {
                if (!closing.value) {
                    closing.value = true
                    restoreMenuKeyboard = false
                    editorFocusAllowed = false
                    chatFocus.clearFocus(force = true)
                    chatKeyboard?.hide()
                }
            }
            val hideEditorKeyboard={
                if(!menuSelectionFenced)menuSelection=value.selection
                menuHadKeyboard=false;menuSelectionFenced=true
                keyboardDismissed=true;keyboardHidePending=imeBottom>0||imeTarget>0;restoreMenuKeyboard=false;editorFocusAllowed=false
                chatKeyboard?.hide()
            }
            val backDialog={when{legacyDetails->legacyDetails=false;continueChoice->continueChoice=false;confirmRecovery->confirmRecovery=false;confirmClose->confirmClose=false;menuOpen->dismissMenu("back");imeBottom>0||imeTarget>0->hideEditorKeyboard();else->closeDialog()}}
            val latestClose by rememberUpdatedState(backDialog)
            val dialogView=LocalView.current
            // Back dismisses transient controls before the IME, then chat.
            // The overlay-priority
            // callback precedes the IME on gesture-back platforms; pre-IME key
            // handling below covers older Android/hardware Back.
            DisposableEffect(dialogView){
                var dispatcher:OnBackInvokedDispatcher?=null
                val callback=if(Build.VERSION.SDK_INT>=33)OnBackInvokedCallback{latestClose()} else null
                // Wait for the Dialog view to attach to its own window.
                val register=Runnable{
                    if(Build.VERSION.SDK_INT>=33&&callback!=null){
                        dispatcher=dialogView.findOnBackInvokedDispatcher()
                        dispatcher?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY,callback)
                    }
                }
                dialogView.post(register)
                onDispose{
                    dialogView.removeCallbacks(register)
                    if(Build.VERSION.SDK_INT>=33&&callback!=null)dispatcher?.unregisterOnBackInvokedCallback(callback)
                }
            }
            val focus=remember{FocusRequester()}
            var limit by rememberSaveable(state.ownerKey){mutableIntStateOf(20)}
            val history=cachedHistory.value
            val entries=remember(history,limit){ history.takeLast(limit) }
            val more=history.size>limit
            var requestedKeyboard by remember{mutableStateOf(false)}
            LaunchedEffect(continueChoice,legacyDetails){
                if(continueChoice||legacyDetails){menuSelection=value.selection;menuSelectionFenced=true;menuHadKeyboard=imeBottom>0;restoreMenuKeyboard=false;editorFocusAllowed=false}
            }
            LaunchedEffect(imeBottom,imeTarget,editorFocused,menuOpen,confirmClose,confirmRecovery,continueChoice,legacyDetails,windowFocused){
                if(!menuOpen&&!confirmClose&&!confirmRecovery&&!continueChoice&&!legacyDetails&&windowFocused){
                    if(keyboardDismissed&&imeBottom==0&&imeTarget==0)keyboardHidePending=false
                    if(keyboardDismissed&&!keyboardHidePending&&imeTarget>0){
                        // An editor tap requested IME again. Preserve the saved
                        // range through that tap/focus/layout transition.
                        keyboardDismissed=false;menuHadKeyboard=true;restoreMenuKeyboard=true;editorFocusAllowed=true
                    }else if(hadEditorIme&&imeTarget==0&&!restoreMenuKeyboard&&!keyboardDismissed){
                        menuSelection=value.selection;menuSelectionFenced=true;menuHadKeyboard=false
                        keyboardDismissed=true;keyboardHidePending=imeBottom>0;editorFocusAllowed=false
                    }
                    // Ignore an outgoing window's transient IME insets during rotation.
                    if(editorFocused && imeBottom>0 && imeTarget==imeBottom){
                        withFrameNanos {}
                        hadEditorIme=true
                    }
                }
            }
            val editorChange:(TextFieldValue)->Unit={v->
                if(v.text!=text){
                    // Genuine edits supersede the snapshot, even during focus
                    // restoration. Never replay a stale selection over new text.
                    menuSelectionFenced=false;restoreMenuKeyboard=false;menuSelection=v.selection
                    change(v)
                }else if(!legacyDetails&&!continueChoice&&!confirmClose&&!confirmRecovery&&!menuOpen&&!menuSelectionFenced&&!keyboardDismissed&&!(hadEditorIme&&imeTarget==0))change(v)
            }
            LaunchedEffect(menuSelectionFenced,menuOpen,confirmClose,windowFocused,editorFocused,imeBottom,imeTarget,editorLayoutIme){
                if(menuSelectionFenced&&!keyboardDismissed&&!menuOpen&&!confirmClose&&!confirmRecovery&&!continueChoice&&!legacyDetails&&!closing.value&&windowFocused&&
                    (!menuHadKeyboard||editorFocused&&imeBottom>0)&&imeBottom==imeTarget&&editorLayoutIme==imeBottom){
                    // The same editor has regained focus and has been laid out
                    // at the final IME inset, not merely requested focus/show.
                    menuEvent("selection:release ime=$imeBottom")
                    menuSelectionFenced=false
                }
            }
            // Use one transition instead of stacking Android's dialog animation
            // and dim layer on top of the Compose surface.
            DisposableEffect(dialogView) {
                val window = (dialogView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
                window?.setWindowAnimations(0)
                window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                onDispose {}
            }
            LaunchedEffect(closing.value) {
                if (closing.value) {
                    rise.animateTo(0f, Motion.leave())
                    close()
                } else rise.animateTo(1f, Motion.move(Motion.Enter))
            }
            Surface(Modifier.fillMaxSize().graphicsLayer{translationY=(1f-rise.value)*size.height}.testTag("hermes-chat").semantics{
                this[HermesChatImeBottom]=imeBottom
                this[HermesChatMenuState]="open=$menuOpen editorFocused=$editorFocused keyboardDismissed=$keyboardDismissed hidePending=$keyboardHidePending restoreIme=$restoreMenuKeyboard selectionFenced=$menuSelectionFenced layoutIme=$editorLayoutIme imeTarget=$imeTarget windowFocused=$windowFocused viewport=$menuViewport anchor=$menuAnchor events=${menuEvents.joinToString(" > ")}"
            },color=MaterialTheme.colorScheme.background){
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars).imePadding()){
                BoxWithConstraints(Modifier.fillMaxSize().testTag("hermes-chat-content").onGloballyPositioned{menuViewport=it.boundsInWindow()}){
                val shortViewport=maxHeight<320.dp
                // The editor node survives short/normal layout transitions.
                // Never steal focus from an intentionally open menu.
                LaunchedEffect(shortViewport,menuOpen,confirmClose,confirmRecovery,continueChoice,legacyDetails,windowFocused,restoreMenuKeyboard,keyboardDismissed){
                    menuEvent("layout:short=$shortViewport menu=$menuOpen ime=$imeBottom")
                    // Wait for the Dialog's actual window focus after popup
                    // removal; showing IME in the popup window is ineffective.
                    if(!menuOpen&&!confirmClose&&!confirmRecovery&&!continueChoice&&!legacyDetails&&!keyboardDismissed&&!(hadEditorIme&&imeTarget==0&&!restoreMenuKeyboard)&&!closing.value&&windowFocused&&editorFocusAllowed){
                        if(restoreMenuKeyboard&&menuSelectionFenced){start=menuSelection.start;end=menuSelection.end}
                        focus.requestFocus()
                        if(!requestedKeyboard||restoreMenuKeyboard){
                            chatKeyboard?.show()
                            requestedKeyboard=true
                        }
                        restoreMenuKeyboard=false
                    }
                }
                val latest=entries.lastOrNull()
                val signature=latest?.id.orEmpty()
                val bottom=entries.lastIndex+(if(shortViewport)1 else 0)+(if(more)1 else 0)
                var pageAnchor by remember { mutableStateOf<Pair<String,Int>?>(null) }
                LaunchedEffect(limit){
                    val (id,offset)=pageAnchor?:return@LaunchedEffect
                    val index=entries.indexOfFirst{it.id==id}
                    if(index>=0){
                        withFrameNanos { }
                        list.scrollToItem(index+(if(shortViewport)1 else 0)+(if(more)1 else 0),-offset)
                    }
                    pageAnchor=null
                }
                // The Samsung keyboard can resize the dialog after the first list layout.
                // Follow its opening frames until the reader starts scrolling.
                var opening by remember { mutableStateOf(true) }
                val dragged by list.interactionSource.collectIsDraggedAsState()
                LaunchedEffect(dragged,limit,keyboardDismissed){
                    if(dragged||limit>20||keyboardDismissed)opening=false
                }
                LaunchedEffect(maxHeight,imeBottom){
                    if(opening&&imeBottom>0&&entries.isNotEmpty()){
                        list.requestScrollToItem(bottom)
                    }
                }
                LaunchedEffect(signature){
                    val following=list.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let{it>=list.layoutInfo.totalItemsCount-1}?:true
                    if(entries.isNotEmpty()){
                        if(displayed.isEmpty())list.requestScrollToItem(bottom)
                        else if(following||latest?.kind=="pending"&&signature!=displayed){
                            opening=false
                            withFrameNanos { }
                            list.animateScrollToItem(bottom)
                        }
                    }
                    displayed=signature
                }
                Column(Modifier.fillMaxSize()){
                    if(!shortViewport){
                    ChatHeader(closeDialog){HermesChatActionsTrigger(openMenu,{menuAnchor=it})}
                    }
                    ChatHistory(state,entries,list,shortViewport,more,text,displayed.startsWith("chat-status:"),{prompt->editorChange(TextFieldValue(prompt,TextRange(prompt.length)))}){
                                val firstMessageIndex=if(shortViewport)2 else 1
                                val anchor=list.layoutInfo.visibleItemsInfo.firstOrNull{it.index==firstMessageIndex}
                                pageAnchor=entries.first().id to (anchor?.offset?:0)
                                limit+=20
                    }
                    if(!shortViewport){
                    if(state.notice.isNotBlank()&&state.notice!=state.receiptCheck.message&&entries.lastOrNull()?.text!=state.notice)Text(state.notice,Modifier.padding(horizontal=12.dp,vertical=4.dp).testTag("hermes-chat-status"),style=MaterialTheme.typography.bodySmall)
                    }
                    // A status lookup is acknowledged even when the receipt did
                    // not change. Keep this compact feedback above the editor,
                    // not offscreen inside an old chronological message.
                    val recent=state.submitted?.takeIf{it.chat&&it.text.isNotBlank()}
                    val recentReceipt=remember(state.receipt,recent?.turnKey){
                        runCatching{state.receipt?.let(::JSONObject)?.takeIf{it.optString("key")==recent?.turnKey}}.getOrNull()
                    }
                    if(recent!=null&&state.storageReady&&!state.busy&&!state.receiptChecking&&entries.none{it.turnKey==recent.turnKey&&it.kind=="pending"}){
                        when{
                            recentReceipt?.optString("outcome")=="failed"&&recentReceipt.optJSONArray("targets")?.length()==0&&state.draft.isBlank()->
                                MotionTextButton(onClick={onEdit(recent.text)},modifier=Modifier.padding(horizontal=8.dp)){Text("Restore message")}
                        }
                    }
                    if(state.receiptCheck!=HermesReceiptCheck.IDLE)Text(chatCheckMessage(state.receiptCheck,recentReceipt),Modifier.fillMaxWidth().padding(horizontal=8.dp).testTag("hermes-receipt-feedback"),style=MaterialTheme.typography.bodySmall,maxLines=if(shortViewport)1 else 2,overflow=TextOverflow.Ellipsis)
                    Row(Modifier.fillMaxWidth().padding(horizontal=if(shortViewport)4.dp else 8.dp,vertical=if(shortViewport)0.dp else 8.dp).testTag("hermes-chat-composer"),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        val editorModifier=Modifier.weight(1f).heightIn(min=48.dp).focusRequester(focus).onGloballyPositioned{
                            editorLayoutIme=imeInsets.getBottom(density)
                        }.onFocusChanged{
                            if(editorFocused!=it.isFocused){menuEvent("editor:focus=${it.isFocused} menu=$menuOpen");editorFocused=it.isFocused}
                            if(it.isFocused&&!menuOpen&&!confirmClose&&!confirmRecovery&&!continueChoice&&!legacyDetails&&!keyboardDismissed)editorFocusAllowed=true
                        }.onPreInterceptKeyBeforeSoftKeyboard{event->
                            if(event.key==Key.Back){if(event.type==KeyEventType.KeyUp)backDialog();true}else false
                        }.testTag("hermes-chat-editor")
                        // A single BasicTextField/inner editor owns selection and
                        // its input connection across IME-driven layout changes.
                        ChatField(value,editorChange,editorModifier,shortViewport,answering(state),send)
                        ChatSend(canSend,send)
                        if(shortViewport)HermesChatActionsTrigger(openMenu,{menuAnchor=it})
                        if(shortViewport)MotionIconButton(onClick=closeDialog,modifier=Modifier.size(48.dp).testTag("hermes-chat-close").semantics{contentDescription="Close chat"}){Text("×",fontSize=28.sp)}
                    }
                }
                }
                }
            }
            // One stable popup callsite, outside both adaptive layout branches.
            var clearHistory by remember { mutableStateOf(false) }
            if(clearHistory)EditorOverlay(true,false,{clearHistory=false}){dismiss->
                ChatClear(dismiss){clearHistory=false;onClearChat()}
            }
            if(menuOpen)HermesChatActionsMenu(state,menuViewport,menuAnchor,dismissMenu,menuEvent,onRead,{confirmClose=true},{clearHistory=true},{confirmRecovery=true},{legacyDetails=true})
            if(legacyDetails)EditorOverlay(false,false,{legacyDetails=false}){dismiss->ChatLog(state,dismiss)}
            if(confirmClose) DecisionSheet(
                "Close unresolved request?",
                "Earlier changes may already be saved. Closing stops further work and keeps your draft, history and recovery records.",
                "Keep request", "Close request", {confirmClose=false}, destructive=true
            ){confirmClose=false;onNew()}
            if(confirmRecovery) DecisionSheet(
                "Start separate local chat?",
                "Your original chat stays protected. Earlier requests may have made changes that haven’t been checked. Your draft will move to a separate local chat. Nothing will be sent until you press Send.",
                "Keep original", "Start separate chat", {confirmRecovery=false}
            ){confirmRecovery=false;onRecover()}
            if(continueChoice){
                val repeated=repeatsUnconfirmedHermesRequest(state)
                key(repeated,state.rootKey){
                    DecisionSheet(
                        if(repeated)"Review earlier request" else "Continue with a new request?",
                        if(repeated)"This repeats an earlier unconfirmed request. Check its receipt and recorded effects before repeating. No new request has been sent."
                        else "Earlier changes may already be saved. Closing stops further work and keeps your draft. Press Send separately to submit the new request.",
                        "Keep draft", if(repeated)"Check receipt" else "Close earlier request",
                        {continueChoice=false}, enabled=repeated||(state.storageReady&&state.available&&!state.busy&&!state.receiptChecking&&needsHermesClose(state))
                    ){continueChoice=false;if(repeated)onRead() else onNew()}
                }
            }
        }
    }
}

@Composable internal fun HermesChatActionsTrigger(onOpen:()->Unit,onAnchor:(Rect)->Unit){
    MotionIconButton(onClick=onOpen,modifier=Modifier.size(48.dp).onGloballyPositioned{onAnchor(it.boundsInWindow())}.testTag("hermes-chat-actions").semantics{contentDescription="Conversation actions"}){Glyph(R.drawable.dcc_more,22,LocalDccColors.current.ink)}
}

@Composable private fun HermesChatActionsMenu(state:HermesState,viewport:Rect,anchor:Rect,onDismiss:(String)->Unit,onEvent:(String)->Unit,onRead:()->Unit,onCloseRequest:()->Unit,onClearChat:()->Unit,onRecover:()->Unit,onLegacy:()->Unit){
    val density=LocalDensity.current
    val position=remember(viewport,anchor){object:PopupPositionProvider{
        override fun calculatePosition(anchorBounds:IntRect,windowSize:IntSize,layoutDirection:LayoutDirection,popupContentSize:IntSize):IntOffset{
            val left=viewport.left.toInt();val top=viewport.top.toInt()
            val right=(viewport.right.toInt()-popupContentSize.width).coerceAtLeast(left)
            val bottom=(viewport.bottom.toInt()-popupContentSize.height).coerceAtLeast(top)
            // The popup is hosted by the Dialog, not the replaceable icon node.
            return IntOffset(left,bottom)
        }
    }}
    // The usable landscape height can be shorter than standard menu margins.
    // Measure AND position against the same inset host, not screen bounds.
    // Keep a focusable popup for keyboard/accessibility dismissal; scrolling
    // exposes every action. Android may hide the editor IME while this owns focus;
    // the host restores it on ordinary dismissal only if it was visible on entry.
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val latestDismiss by rememberUpdatedState(onDismiss)
    val dismiss: (String) -> Unit = { reason ->
        if (!closing) {
            closing = true
            // Action selections hand focus directly to the next sheet.
            if (reason == "popup") scope.launch {
                progress.animateTo(0f, Motion.leave())
                latestDismiss(reason)
            } else latestDismiss(reason)
        }
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = progress.value }.background(LocalDccColors.current.scrim))
    if(viewport.width>0&&viewport.height>0)Popup(popupPositionProvider=position,onDismissRequest={dismiss("popup")},properties=PopupProperties(focusable=true,clippingEnabled=false)){
        DisposableEffect(Unit){onEvent("popup:enter");onDispose{onEvent("popup:dispose")}}
        Box(Modifier.width(with(density){viewport.width.toDp()}).heightIn(max=with(density){viewport.height.toDp()}).testTag("hermes-chat-actions-menu")){
            ChatMenu(state,dismiss,onRead,onCloseRequest,onClearChat,onRecover,onLegacy,progress,closing)
        }
    }
}

private val replyBold = Regex("""(?<![\\*])\*\*(?![\s*])((?:[^*\r\n]|\*(?!\*))+?)(?<![\\\s])\*\*(?!\*)""")

internal fun formatHermesReply(text: String): AnnotatedString = buildAnnotatedString {
    var end = 0
    for (match in replyBold.findAll(text)) {
        append(text.substring(end, match.range.first))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(match.groupValues[1]) }
        end = match.range.last + 1
    }
    append(text.substring(end))
}

@Composable internal fun HermesChatBubble(entry:HermesChatEntry,state:HermesState,arriving:Boolean=false){
    val reveal=remember(entry.id){Animatable(if(arriving&&entry.id.startsWith("reply:"))0f else 1f)}
    LaunchedEffect(entry.id){if(reveal.value<1f)reveal.animateTo(1f,Motion.move())}
    var details by rememberSaveable(entry.id){mutableStateOf(false)}
    val receipt=remember(state.receipt,entry.receipt,entry.turnKey,state.timeline){
        if(entry.kind!="receipt" && !entry.id.startsWith("reply:")) return@remember null
        state.receipt?.let{JSONObject(it)}?.takeIf{it.optString("key")==entry.turnKey}
            ?:(entry.receipt?:state.timeline.firstOrNull{it.kind=="receipt"&&it.turnKey==entry.turnKey}?.receipt)?.let{JSONObject(it)}
    }
    val user=entry.role=="user"
    val c=LocalDccColors.current
    Box(Modifier.fillMaxWidth(),contentAlignment=if(user)Alignment.CenterEnd else Alignment.CenterStart){
        Row(Modifier.fillMaxWidth(if(user).88f else 1f).graphicsLayer{alpha=reveal.value;translationY=Motion.DayShift.toPx()*(1f-alpha)}.testTag("chat-${entry.id}"),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            if(!user&&entry.kind!="pending")HermesMark(24)
            Column(if(user)Modifier.background(c.acs,RoundedCornerShape(20.dp,20.dp,6.dp,20.dp)).padding(14.dp,10.dp) else Modifier,Arrangement.spacedBy(8.dp)){
                val body=entry.text.ifEmpty{if(entry.kind=="receipt"&&receipt!=null)receipt.getString("line") else "Message text expired."}
                val display=remember(entry.id,body){if(entry.id.startsWith("reply:"))formatHermesReply(body) else AnnotatedString(body)}
                if(entry.kind=="pending"&&entry.id.startsWith("chat-status:"))HermesThinking() else SelectionContainer{Text(display,style=fig(16),color=c.ink)}
                if(entry.id.startsWith("reply:") && receipt!=null){
                    val targets=receipt.getJSONArray("targets").objects()
                    if(state.conversationFirst)targets.forEach{ChatTarget(it)}
                    if(targets.any{it.chatTargetStatus()=="Not confirmed"}){
                        Text("I couldn’t verify every change. Check DCC before trying again.",style=MaterialTheme.typography.bodySmall)
                    }
                }
                if(entry.kind=="receipt"){
                    MotionTextButton(onClick={details=!details}){Text(if(details)"Hide details" else "View")}
                    if(details){
                        if(receipt==null)Text("Receipt reference: ${entry.turnKey}. Detailed field changes are not retained in this local history.",style=MaterialTheme.typography.bodySmall)
                        else{
                            Text("Outcome: ${receipt.getString("outcome")}. Verified: ${receipt.getInt("verified")}; expected: ${receipt.opt("expected")}.",style=MaterialTheme.typography.bodySmall)
                            receipt.getJSONArray("targets").objects().forEach { target->
                                Text("${target.getString("action")}: ${target.getString("title")}${if(target.has("date"))" · "+target.getString("date") else ""}")
                                Text("${target.getString("kind")} · ${target.getString("id")} · ${target.getString("state")} · ${target.getString("verification")}",style=MaterialTheme.typography.bodySmall)
                                val before=target.optJSONObject("before");val after=target.optJSONObject("after")
                                if(before!=null&&after!=null)(before.keys().asSequence().toSet()+after.keys().asSequence().toSet()).forEach{k->Text("$k: ${before.opt(k)?:"—"} → ${after.opt(k)?:"—"}",style=MaterialTheme.typography.bodySmall)}
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun ColumnScope.ChatHistory(state:HermesState,entries:List<HermesChatEntry>,list:androidx.compose.foundation.lazy.LazyListState,
 shortViewport:Boolean,more:Boolean,text:String,arriving:Boolean,suggest:(String)->Unit,earlier:()->Unit){
    LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("hermes-chat-history"),state=list,contentPadding=PaddingValues(if(shortViewport)4.dp else 20.dp),verticalArrangement=Arrangement.spacedBy(if(shortViewport)8.dp else 18.dp)){
        if(shortViewport)item(key="chat-heading"){Text("Hermes",style=MaterialTheme.typography.titleLarge)}
        if(more)item(key="older"){
            MotionTextButton(onClick=earlier,modifier=Modifier.fillMaxWidth()){Text("Show earlier messages")}
        }
        if(entries.isEmpty())item{
            Box(Modifier.fillParentMaxHeight(),contentAlignment=Alignment.BottomStart){
                NewChat{prompt->if(text.isBlank())suggest(prompt)}
            }
        }
        items(entries,key={it.id}){entry->HermesChatBubble(entry,state,entry==entries.lastOrNull()&&arriving)}
        if(shortViewport){
            if(state.notice.isNotBlank()&&state.notice!=state.receiptCheck.message&&entries.lastOrNull()?.text!=state.notice)item(key="chat-status"){Text(state.notice,Modifier.testTag("hermes-chat-status"),style=MaterialTheme.typography.bodySmall)}
        }
    }
}
