package online.captnuu.dcc
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Alignment
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.shape.CircleShape

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.json.JSONArray
import java.time.LocalDate
import java.util.Locale

enum class Destination(val label:String,val description:String) {
 Today("Today","Daily actions and calendar connection"), Inbox("Inbox","Email connection"),
 Focus("Focus","Local focus session; no connection required"), Projects("Projects","Project connection")
}
fun restoredDestination(name:String)=Destination.entries.firstOrNull{it.name==name}?:Destination.Today
fun JSONArray?.objects():List<JSONObject> = if(this==null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
@Composable fun DccApp(model:WorkspaceModel=viewModel(),showTasks:Boolean=false,openProjects:Boolean=false) {
 val state by model.state.collectAsStateWithLifecycle()
 val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
 DisposableEffect(lifecycle,model){
  val observer=androidx.lifecycle.LifecycleEventObserver{_,event->
   if(event==androidx.lifecycle.Lifecycle.Event.ON_START)model.setWorkspaceForeground(true)
   if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP)model.setWorkspaceForeground(false)
  }
  lifecycle.addObserver(observer)
  onDispose{lifecycle.removeObserver(observer);model.setWorkspaceForeground(false)}
 }
 val updates: UpdateModel = viewModel()
 UpdateInstaller(updates)
 LaunchedEffect(lifecycle, updates) {
  lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
   while (true) {
    updates.checkForUpdates()
    delay(15 * 60_000L)
   }
  }
 }
 CompositionLocalProvider(LocalUpdates provides updates) {
  Workspace(state,model::signIn,model::refresh,model::signOut,model::complete,model::feedback,initialDestination=if(openProjects)Destination.Projects else Destination.Today,projectModel=model,initialTasksVisible=showTasks)
 }
}
@Composable fun Workspace(state:WorkspaceState,onLogin:(String,String)->Unit,onRefresh:()->Unit,onLogout:()->Unit,onComplete:(JSONObject,Boolean)->Unit,onFeedback:(String,Boolean)->Unit,initialDestination:Destination=Destination.Today,projectModel:WorkspaceModel?=null,hermesContent:(@Composable (Modifier)->Unit)?=null,initialTasksVisible:Boolean=false) {
 var selected by rememberSaveable { mutableStateOf(initialDestination.name) }
 var settings by rememberSaveable { mutableStateOf(false) }
 var local by rememberSaveable { mutableStateOf(false) }
 val destination=restoredDestination(selected)
 val pages=rememberSaveableStateHolder()
  var hermesModalOpen by rememberSaveable{mutableStateOf(false)}
  var mailModalOpen by remember{mutableStateOf(false)}
  var modalOwnsIme by rememberSaveable{mutableStateOf(false)}
  val modalVisibility=remember { {visible:Boolean->
   hermesModalOpen=visible
   if(visible)modalOwnsIme=true
  } }
  val anyModalOpen=hermesModalOpen || mailModalOpen
  val workspaceIme=WindowInsets.ime
  val density=LocalDensity.current
  val imeBottom=workspaceIme.getBottom(density)
  // Do not release on X/Back alone: the dismissing Dialog's IME may still be
  // animating. Releasing only once hidden avoids a transient background reflow.
  LaunchedEffect(anyModalOpen,imeBottom){
   if(!anyModalOpen&&imeBottom==0){
    withFrameNanos{}
    if(!hermesModalOpen&&!mailModalOpen&&workspaceIme.getBottom(density)==0)modalOwnsIme=false
   }
  }
  val keyboardVisible=!anyModalOpen&&!modalOwnsIme&&imeBottom>0
  val editors=remember{mutableSetOf<Any>()}
  val launch=LocalLaunch.current
  var pendingDay by rememberSaveable { mutableStateOf<String?>(null) }
  LaunchedEffect(launch){
   if(launch!=null && !anyModalOpen && !settings && editors.isEmpty()){
    selected=if(launch.action==OPEN_JIRA)Destination.Projects.name else Destination.Today.name
    pendingDay=launch.action.takeUnless{it==OPEN_JIRA}
   }
  }
  androidx.activity.compose.BackHandler(destination!=Destination.Today){selected=Destination.Today.name}
  CompositionLocalProvider(LocalEditors provides editors) {
   Box(Modifier.fillMaxSize().windowInsetsPadding(if(modalOwnsIme)WindowInsets(0,0,0,0) else workspaceIme)) {
 val showTabs = (!state.restoring || state.snapshots.isNotEmpty()) && (state.signedIn || local || destination == Destination.Focus || state.snapshots.isNotEmpty())
 Scaffold(contentWindowInsets=if(showTabs) WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal) else ScaffoldDefaults.contentWindowInsets,bottomBar={if(showTabs)TabBar(destination,{selected=it.name},keyboardVisible) {
  UpdateControl(compact=true)
  if(state.signedIn&&(projectModel!=null||hermesContent!=null))Box(modifier=Modifier.fillMaxWidth().testTag("hermes-dock").windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(start=14.dp,end=14.dp,top=6.dp,bottom=2.dp)) {
    val dockModifier=Modifier.fillMaxWidth()
    CompositionLocalProvider(LocalHermesModalVisibility provides modalVisibility){
   if(hermesContent!=null)hermesContent(dockModifier)
   else if(projectModel!=null){
    val hermes by projectModel.hermes.state.collectAsStateWithLifecycle()
     HermesComposer(hermes,projectModel.hermes::edit,projectModel.hermes::send,projectModel.hermes::newRequest,projectModel.hermes::dismiss,projectModel.hermes::readReceipt,modifier=dockModifier,docked=true,onClearChat=projectModel.hermes::newConversation,onRecover=projectModel.hermes::recoverSeparately)
    }
    }
  }
 }}) { padding ->
  Box(Modifier.fillMaxSize().padding(padding)) {
  Column(Modifier.fillMaxSize().testTag("workspace-page").clipToBounds().padding(horizontal=20.dp)) {
   val topInset = if (showTabs) WindowInsets.statusBars.asPaddingValues().calculateTopPadding() else 0.dp
   Column(Modifier.layout { measurable, constraints ->
    val content = measurable.measure(constraints.offset(vertical = -topInset.roundToPx()))
    val inset = if (content.height == 0) 0 else topInset.roundToPx()
    layout(content.width, content.height + inset) { content.placeRelative(0, inset) }
   }) {
   if(showTabs && state.notice.isNotBlank() && state.notice !in listOf("Workspace refreshed","Signed in","Saving…","Saved")) Text(state.notice,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
   if(state.busy&&state.snapshots.isEmpty()&&showTabs) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical=8.dp))
   if(selected=="Prices")Text("Price tracker retired; stored history is preserved.",style=MaterialTheme.typography.bodySmall)
   }
   if(!showTabs){
    AccessPage(state,onLogin,onRefresh,onLogout){local=true}
   } else TabBody(destination) { tab -> pages.SaveableStateProvider(tab.name) { when(tab) {
    Destination.Focus->FocusScreen(onRefresh=onRefresh,onSettings={settings=true})
    Destination.Today->TodayScreen(state,onComplete,projectModel,onRefresh=onRefresh,onSettings={settings=true},initialTasksVisible=initialTasksVisible,launchDay=pendingDay,consumed={pendingDay=null})
    Destination.Inbox->InboxScreen(state,onFeedback,projectModel,onRefresh=onRefresh,onSettings={settings=true},onMailModal={open->mailModalOpen=open;if(open)modalOwnsIme=true})
    Destination.Projects->ProjectPage(state,projectModel,onRefresh,onComplete,onSettings={settings=true})
   } } }
  }
  if (showTabs) SaveFeedback(state.notice, destination, Modifier.align(Alignment.BottomCenter))
  }
 }
 }
  if(settings) EditorOverlay(false,false,{settings=false}){close->
   SettingsPage(state,projectModel,close){
    if(state.signedIn||state.restorePending)onLogout();selected=Destination.Today.name
    local=false;settings=false
   }
  }
}
}
// Feedback overlays the viewport so saving cannot move the user's next tap.
@Composable internal fun SaveFeedback(notice: String, tab: Destination, modifier: Modifier = Modifier) {
 if (notice != "Saving…" && notice != "Saved") return
 val saving = notice == "Saving…"
 var confirmed by rememberSaveable(notice) { mutableStateOf(notice == "Saved") }
 val origin = remember(notice) { tab }
 LaunchedEffect(confirmed, tab) {
  if (confirmed) {
   if (tab == origin) delay(Motion.SavedFeedback)
   confirmed = false
  }
 }
 AnimatedVisibility(
  visible = saving || (confirmed && origin == tab), modifier = modifier.padding(bottom = 4.dp),
  enter = fadeIn(Motion.move(Motion.Fast)), exit = fadeOut(Motion.leave(Motion.Fast))
 ) {
  val c = LocalDccColors.current
  Surface(shape = CircleShape, color = c.sf2, shadowElevation = 2.dp) {
   Text(if (saving) "Saving…" else "Saved", Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
    .semantics { liveRegion = LiveRegionMode.Polite }, color = c.ink, style = fig(14,600))
  }
 }
}

@Composable private fun FocusScreen(model:TimerModel?=if(androidx.compose.ui.platform.LocalInspectionMode.current)null else viewModel(),onRefresh:()->Unit={},onSettings:()->Unit={}) {
 val timer = model?.state?.collectAsStateWithLifecycle()?.value ?: TimerState()
 val timerLifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
 LaunchedEffect(model,timerLifecycle){timerLifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED){if(model!=null)while(true){model.refreshDisplay();delay(1000)}}}
 var setup by rememberSaveable {mutableStateOf(false)};var permissions by rememberSaveable {mutableStateOf(false)}
 val alerts=timerAlertState()
 model?.notice?.collectAsStateWithLifecycle()?.value?.let{Text(it,color=LocalDccColors.current.bad,style=fig(14))}
 val view=androidx.compose.ui.platform.LocalView.current
 var last by remember{mutableStateOf(timer)}
 LaunchedEffect(timer){
  if(last.running&&(last.onBreak!=timer.onBreak||last.index!=timer.index)&&timer.running)view.lightTick()
  last=timer
 }
 FocusBody(timer,alerts,onSettings,{model?.toggle()},{model?.reset()},{setup=true},{permissions=true})
 if(setup){
  var dirty by remember{mutableStateOf(false)}
  EditorOverlay(true,dirty,{setup=false}){close->
   TimerSetup(remember{timer},close,{dirty=it}){f,b,steps->model?.configure(f,b,steps);setup=false}
  }
 }
 if(permissions)EditorOverlay(true,false,{permissions=false}){close->TimerPermissions(alerts,close)}
}
@Preview(showBackground=true,widthDp=393,heightDp=852)
@Composable private fun PhonePreview(){DccTheme { Workspace(WorkspaceState(),{_,_->},{},{},{_,_->},{_,_->}) }}
@Preview(showBackground=true,widthDp=800,heightDp=600,fontScale=1.3f)
@Composable private fun LargeTextPreview(){DccTheme { Workspace(WorkspaceState(),{_,_->},{},{},{_,_->},{_,_->}) }}

@Preview(showBackground=true,widthDp=393,heightDp=852)
@Composable private fun FocusPreview(){DccTheme { Workspace(WorkspaceState(),{_,_->},{},{},{_,_->},{_,_->},Destination.Focus) }}
@Preview(showBackground=true,widthDp=393,heightDp=852)
@Composable private fun InboxPreview(){DccTheme { Workspace(WorkspaceState(signedIn=true,notice="Preview — no messages loaded"),{_,_->},{},{},{_,_->},{_,_->},Destination.Inbox) }}
