package online.captnuu.dcc
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState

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
    @Test fun remainingScreens(){
        val frames=mapOf("SignIn" to 844,"Reconnect" to 844,"Settings" to 1010,"Drafts" to 844,"Widget" to 844,"WidgetAdd" to 844)
        var frame by mutableStateOf("SignIn")
        var dark by mutableStateOf(true)
        val drafts=listOf("""{"key":"a","body":{"kind":"task","title":"Renew the student pass","date":"Oct 14"}}""",
            """{"key":"b","body":{"kind":"project","data":{"title":"Portfolio site"}},"error":"couldn’t save, it changed elsewhere"}""")
        val rows=listOf("Email the registrar about my transcript","Pick up the package","Diagonalization notes","Past paper, questions 1–4","Read notes","Write exercises").mapIndexed{i,title->
            WidgetTask(i>1,1,org.json.JSONObject().put("id","$i").put("title",title).put("important",i==0))
        }
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f,1f)){
                DccTheme(dark){key(frame,dark){
                    val c=LocalDccColors.current
                    val widget=frame.startsWith("Widget")
                    Box(Modifier.requiredSize(390.dp,frames.getValue(frame).dp).background(if(widget)c.ln else c.bg).testTag("capture"),contentAlignment=androidx.compose.ui.Alignment.BottomCenter){
                        when(frame){
                            "Settings"->SettingsPage(WorkspaceState(signedIn=true,online=true,legacyDrafts=drafts),null,{},TimerAlerts(true,false),if(dark)"dark" else "light",{
                                UpdateAvailable("Version 0.3.6 is ready"){}
                                ActionButton("Check for updates",Modifier.fillMaxWidth(),false,icon=R.drawable.dcc_refresh){}
                            }){}
                            "Drafts"->DraftList(drafts,"",{},{})
                            "SignIn","Reconnect"->Box(Modifier.fillMaxSize().padding(horizontal=20.dp)){
                                AccessPage(WorkspaceState(restorePending=frame=="Reconnect"),{_,_->},{},{},{})
                            }
                            else->{
                                androidx.compose.ui.viewinterop.AndroidView(modifier=Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top=239.dp).size(350.dp,330.dp),
                                 factory={ctx->TodayTasksWidget.layout(ctx,c,java.time.LocalDate.parse("2026-12-03"),rows,4,emptySet(),true,"2 more in dcc",true).apply(ctx,android.widget.FrameLayout(ctx))})
                                if(frame=="WidgetAdd"){
                                    Box(Modifier.fillMaxSize().background(c.scrim))
                                    WidgetAdd("Book dentist appointment",true,true,"",{},{},{},false)
                                }
                            }
                        }
                    }
                }}
            }
        }
        for(name in frames.keys)for(night in listOf(true,false)){
            compose.runOnIdle{frame=name;dark=night}
            compose.waitForIdle()
            capture(name+if(night)"" else "Light")
        }
    }
    @Test fun chatDesign(){
        val frames=mapOf("Hermes" to 900,"HermesNew" to 844,"HermesThinking" to 844,"HermesMenu" to 844,"HermesClear" to 844,"HermesLog" to 844)
        var frame by mutableStateOf("Hermes")
        var dark by mutableStateOf(true)
        fun target(title:String,date:String,confirmed:Boolean=true)=org.json.JSONObject().put("kind",if(confirmed)"event" else "task").put("title",title).put("date",date)
            .put("state",if(confirmed)"applied" else "pending").put("verification",if(confirmed)"verified" else "snapshot_pending")
        val sync=target("Team sync","2026-12-03").put("before",org.json.JSONObject().put("start","2026-12-03T18:00:00Z").put("end","2026-12-03T18:30:00Z"))
            .put("after",org.json.JSONObject().put("start","2026-12-03T19:00:00Z").put("end","2026-12-03T19:30:00Z"))
        val session=target("Diagonalization notes","2026-12-03").put("action","Added").put("after",org.json.JSONObject().put("start","2026-12-04T01:00:00Z").put("end","2026-12-04T02:00:00Z"))
        val book=target("Return the library book","2026-12-04",false)
        fun receipt(key:String,vararg targets:org.json.JSONObject)=org.json.JSONObject().put("key",key).put("targets",org.json.JSONArray(targets.toList())).toString()
        fun message(key:String,text:String,role:String="user",receipt:String?=null)=HermesChatEntry(
            (if(role=="user")"chat-user:" else "reply:")+key,key,key,role,if(role=="user")"user" else "reply",text,Long.MAX_VALUE,receipt=receipt)
        val entries=listOf(message("a","Move team sync to 2 and block an hour for diagonalization tonight"),
            message("a","Done. Team sync is now **2:00–2:30 PM**, and I put diagonalization at **8:00–9:00 PM**, after climbing.","assistant",receipt("a",sync,session)),
            message("b","Also remind me to return the library book"),
            message("b","Added for tomorrow. I couldn’t confirm the save yet, so check Today before asking again.","assistant",receipt("b",book)))
        val thinking=listOf(message("t","What should I do first today?"),HermesChatEntry("chat-status:t","t","t","assistant","pending","",Long.MAX_VALUE))
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f,1f)){
                DccTheme(dark){key(frame,dark){
                    val c=LocalDccColors.current
                    val history=when(frame){"HermesNew"->emptyList();"HermesThinking"->thinking;else->entries}
                    val state=HermesState(chatVersion=1,timeline=history,historyReady=true,submitted=HermesSubmitted("b","b","",false,Long.MAX_VALUE,chat=true))
                    Box(Modifier.requiredSize(390.dp,frames.getValue(frame).dp).background(c.bg).testTag("capture"),contentAlignment=androidx.compose.ui.Alignment.BottomCenter){
                        if(frame=="HermesLog")ChatLog(state){}
                        else Column(Modifier.fillMaxSize().padding(top=36.dp,bottom=20.dp)){
                            ChatHeader({}){HermesChatActionsTrigger({},{})}
                            ChatHistory(state,history,androidx.compose.foundation.lazy.rememberLazyListState(),false,history.size>2,"",false,{},{})
                            Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                                ChatField(androidx.compose.ui.text.input.TextFieldValue(),{},Modifier.weight(1f).heightIn(min=48.dp),false,false){}
                                ChatSend(false){}
                            }
                        }
                        if(frame=="HermesMenu"||frame=="HermesClear"){
                            Box(Modifier.fillMaxSize().background(c.scrim))
                            if(frame=="HermesMenu")ChatMenu(state,{},{},{},{},{},{}) else ChatClear({},{})
                        }
                    }
                }}
            }
        }
        for(name in frames.keys)for(night in listOf(true,false)){
            compose.runOnIdle{frame=name;dark=night}
            compose.waitForIdle()
            capture(name+if(night)"" else "Light")
        }
    }
    @Test fun projects(){
        val frames=mapOf("Projects" to 1010,"Project" to 1080,"ProjectMenu" to 844,"ProjectEdit" to 1144)
        var frame by mutableStateOf("Projects")
        var dark by mutableStateOf(true)
        val today=java.time.LocalDate.parse("2026-12-03")
        val tasks=org.json.JSONArray()
        val entries=listOf("Operating systems project","Internship applications","Robotics club demo","Sort out the apartment move").mapIndexed{i,title->
            val project=newProjectDraft().put("id","$i").put("title",title).put("category",listOf("school","work","club","personal")[i])
                .put("deadline",listOf("2026-12-11","2026-12-18","2027-01-15","")[i]).put("remainingMinutes",270).put("importance",3)
                .put("description","Build a small preemptive scheduler and write up how it behaves under load.")
                .put("resources",org.json.JSONArray().put(org.json.JSONObject().put("name","assignment-brief.pdf")))
            repeat(listOf(9,6,4,5)[i]){j->
                val name=if(i==0)listOf("Read the assignment brief","Set up the repo","Sketch the ready queue","First working scheduler","Write scheduler tests","Fix the round-robin edge case","Measure context switches","Write the report","Final read-through")[j]
                    else listOf("","Rewrite the summary","Order the motor mounts","Book the van")[i]
                val action=org.json.JSONObject().put("id","$i-$j").put("projectId","$i").put("title",name).put("completed",j<listOf(4,2,1,3)[i])
                    .put("date",today.plusDays(listOf(-9L,-8L,-6L,-2L,0L,0L,2L,5L,7L)[j]).toString()).put("minutes",listOf(10,10,10,10,45,45,60,90,30)[j])
                tasks.put(org.json.JSONObject().put("data",action))
            }
            org.json.JSONObject().put("data",project).put("version",1)
        }
        val planner=org.json.JSONObject().put("projects",org.json.JSONArray(entries)).put("actions",tasks)
        val d=entries.first().getJSONObject("data")
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f,1f)){
                DccTheme(dark){key(frame,dark){
                    val c=LocalDccColors.current
                    Box(Modifier.requiredSize(390.dp,frames.getValue(frame).dp).background(c.bg).testTag("capture"),contentAlignment=androidx.compose.ui.Alignment.BottomCenter){
                        when(frame){
                            "Projects"->Column{
                                Box(Modifier.weight(1f).padding(horizontal=20.dp)){
                                    ProjectList(planner,entries,"active",{},{},{},true,{},{},today,0.dp)
                                }
                                TabBar(Destination.Projects,{},inset=0.dp){
                                    Box(Modifier.padding(start=14.dp,end=14.dp,top=12.dp,bottom=6.dp)){
                                        HermesPill(androidx.compose.ui.text.input.TextFieldValue(),{},{},{},Modifier.fillMaxWidth())
                                    }
                                }
                            }
                            "ProjectEdit"->ProjectForm(d,1,"270",true,false,"",{},{_,_->},{},{},{})
                            else->{
                                ProjectDetail(entries.first(),planner,true,{},{},{},{_,_->},today,0.dp)
                                if(frame=="ProjectMenu"){
                                    Box(Modifier.fillMaxSize().background(c.scrim))
                                    ProjectActions(d,{},{},change={})
                                }
                            }
                        }
                    }
                }}
            }
        }
        for(name in frames.keys)for(night in listOf(true,false)){
            compose.runOnIdle{frame=name;dark=night}
            compose.waitForIdle()
            capture(name+if(night)"" else "Light")
        }
    }
    private fun focusSample()=TimerState(steps=listOf(FocusStep("Eigenvalues practice",30),FocusStep("Diagonalization notes",25),FocusStep("Past paper, questions 1–4",20)),remaining=1800)
    @Test fun focusInterrupt(){
        var timer by mutableStateOf(focusSample())
        compose.setContent{DccTheme(true){FocusBody(timer,TimerAlerts(true,false),{},{timer=timer.copy(running=!timer.running)},{},{},{})}}
        compose.mainClock.autoAdvance=false
        compose.onNodeWithText("Start").performClick()
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("Pause").performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithText("Start").assertExists()
        compose.onNodeWithText("Pause").assertDoesNotExist()
        compose.mainClock.autoAdvance=true
    }
    @Test fun focus(){
        val frames=mapOf("Focus" to 960,"FocusRunning" to 960,"FocusBreak" to 960,"TimerSettings" to 844,"TimerAlerts" to 844)
        var frame by mutableStateOf("Focus")
        var dark by mutableStateOf(true)
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f,1f)){
                DccTheme(dark){key(frame,dark){
                    val c=LocalDccColors.current
                    val timer=when(frame){
                        "FocusRunning"->focusSample().copy(index=1,remaining=864,running=true)
                        "FocusBreak"->focusSample().copy(index=2,remaining=221,running=true,onBreak=true)
                        else->focusSample()
                    }
                    val alerts=TimerAlerts(true,false)
                    Box(Modifier.requiredSize(390.dp,frames.getValue(frame).dp).background(c.bg).testTag("capture"),contentAlignment=androidx.compose.ui.Alignment.BottomCenter){
                        Column{
                            Box(Modifier.weight(1f).padding(horizontal=20.dp)){
                                FocusBody(timer,alerts,{},{},{},{},{},top=0.dp)
                            }
                            TabBar(Destination.Focus,{},inset=0.dp){
                                Box(Modifier.padding(start=14.dp,end=14.dp,top=12.dp,bottom=6.dp)){
                                    HermesPill(androidx.compose.ui.text.input.TextFieldValue(),{},{},{},Modifier.fillMaxWidth())
                                }
                            }
                        }
                        if(frame.startsWith("Timer")){
                            Box(Modifier.fillMaxSize().background(c.scrim))
                            if(frame=="TimerSettings")TimerSetup(timer,{},{}){_,_,_->} else TimerPermissions(alerts){}
                        }
                    }
                }}
            }
        }
        for(name in frames.keys)for(night in listOf(true,false)){
            compose.runOnIdle{frame=name;dark=night}
            compose.waitForIdle()
            capture(name+if(night)"" else "Light")
        }
    }
    @Test fun inbox(){
        val frames=mapOf("Inbox" to 1206,"InboxSearch" to 844,"Message" to 844,"MailSettings" to 844)
        var frame by mutableStateOf("Inbox")
        var dark by mutableStateOf(true)
        val day=java.time.LocalDate.now(mailZone)
        val entries=org.json.JSONArray()
        val accounts=listOf("school","work","personal")
        val senders=listOf("Prof. Adeyemi","Priya, Platform team","City Library","Registrar’s Office","Climbing gym","Build bot")
        val subjects=listOf("Final exam room change","Agenda for today’s sync","Your hold is ready","Transcript request needs a signature","December opening hours","Nightly build passed")
        val summaries=listOf("The final moves to the main hall. Start time is still 9:00.","Bring one risk and one question on the scheduler rollout.")
        senders.forEachIndexed{i,sender->
            val time=day.minusDays(if(i<3)0L else 1L).atTime(java.time.LocalTime.parse(listOf("09:12","08:47","08:05")[i%3])).atZone(mailZone).toInstant()
            val data=org.json.JSONObject().put("id","$i").put("sender",sender).put("subject",subjects[i]).put("receivedAt",time.toString())
                .put("account",accounts[listOf(0,1,2,0,2,1)[i]]).put("hasHtml",false)
            if(i==1)data.put("body","Hi all,\n\nWe have thirty minutes at one. Please come with:\n\n• one risk you see in the scheduler rollout\n• one question for the group\n\nThe draft plan is attached. Comments are open until noon.\n\nPriya").put("attachments",org.json.JSONArray().put(org.json.JSONObject().put("name","rollout-plan.pdf").put("part","1")))
            entries.put(org.json.JSONObject().put("data",data).put("analysis",org.json.JSONObject().put("important",i<2).put("summary",summaries.getOrNull(i).orEmpty())))
        }
        val page=org.json.JSONObject().put("messages",entries).put("total",214).put("accounts",org.json.JSONArray(accounts.map{
            org.json.JSONObject().put("account",it).put("last_success","Synced 9:20 AM").apply{if(it=="personal")put("error","Couldn’t sync. Check sign-in.")}
        }))
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f,1f)){
                DccTheme(dark){key(frame,dark){
                    val c=LocalDccColors.current
                    val state=WorkspaceState(signedIn=true,snapshots=mapOf("mail" to page.put("nextCursor",if(frame=="InboxSearch")org.json.JSONObject.NULL else "older").toString()))
                    Box(Modifier.requiredSize(390.dp,frames.getValue(frame).dp).background(c.bg).testTag("capture"),contentAlignment=androidx.compose.ui.Alignment.BottomCenter){
                        if(frame=="Message")MailReader(mailMessage(entries.getJSONObject(1)),null,onFeedback={_,_->},inlinePage=true){}
                        else Column{
                            Box(Modifier.weight(1f).padding(horizontal=20.dp)){
                                InboxScreen(state,{_,_->},null,initialSearch=if(frame=="InboxSearch")"exam" else "",top=0.dp)
                            }
                            TabBar(Destination.Inbox,{},inset=0.dp){
                                Box(Modifier.padding(start=14.dp,end=14.dp,top=12.dp,bottom=6.dp)){
                                    HermesPill(androidx.compose.ui.text.input.TextFieldValue(),{},{},{},Modifier.fillMaxWidth())
                                }
                            }
                        }
                        if(frame=="MailSettings"){
                            Box(Modifier.fillMaxSize().background(c.scrim))
                            MailRules(state,"Anything from my professors, the registrar or Priya. Deadlines and room changes. Never newsletters.",true,"",true,{},{},{})
                        }
                    }
                }}
            }
        }
        for(name in frames.keys)for(night in listOf(true,false)){
            compose.runOnIdle{frame=name;dark=night}
            compose.waitForIdle()
            capture(name+if(night)"" else "Light")
        }
    }
    @Test fun studyChangesDuringTransition(){
        val data=org.json.JSONObject().put("title","Exam").put("topics",org.json.JSONArray()).put("startDate","2026-12-03")
        compose.setContent {
            DccTheme(true){
                StudyPage(data,"2026-12-10","","","",false,false,true,"",{},{_,_->},{},{},{},{},{},{},{})
            }
        }
        compose.mainClock.autoAdvance=false
        compose.onNodeWithText("Topics").performClick()
        compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithText("Materials").performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithText("Enter topics manually").assertExists()
        compose.onNodeWithText("Add a topic").assertDoesNotExist()
        compose.mainClock.autoAdvance=true
    }
    @Test fun study(){
        val frames=mapOf("Study" to 900,"StudyTopics" to 1070)
        var frame by mutableStateOf("Study")
        var dark by mutableStateOf(true)
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f,1f)){
                DccTheme(dark){key(frame,dark){
                    Box(Modifier.requiredSize(390.dp,frames.getValue(frame).dp).testTag("capture")){
                        val topics=org.json.JSONArray()
                        if(frame=="StudyTopics") listOf("Eigenvalues and eigenvectors" to "Can find both for any 3×3 matrix without notes.","Diagonalization" to "Knows when it fails and can explain why.","Least squares" to "Past paper questions 3 and 4 done from scratch.").forEachIndexed{i,p->
                            topics.put(org.json.JSONObject().put("title",p.first).put("notes",p.second).put("minutes",90-i*15).put("id","$i"))
                        }
                        val data=org.json.JSONObject().put("title","Linear algebra final").put("topics",topics).put("progress","Repeated roots still trip me up.").put("startDate","2026-12-03")
                        StudyPage(data,"2026-12-10","Unit 4: eigenvalues and eigenvectors. Unit 5: diagonalization, symmetric matrices. Unit 6: least squares and projections.","syllabus.pdf","",frame=="StudyTopics",false,true,"",{},{_,_->},{},{},{},{},{},{},{},java.time.LocalDate.parse("2026-12-03"))
                    }
                }}
            }
        }
        for(name in frames.keys)for(night in listOf(true,false)){
            compose.runOnIdle{frame=name;dark=night}
            compose.waitForIdle()
            capture(name+if(night)"" else "Light")
        }
    }
    @Test fun editors() {
        val frames=mapOf("Task" to 844,"Step" to 844,"NewEvent" to 912,"Event" to 900,"DeleteEvent" to 844)
        var frame by mutableStateOf("Task")
        var dark by mutableStateOf(true)
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f,1f)) {
                DccTheme(dark) {
                    val c=LocalDccColors.current
                    key(frame,dark) {
                        Box(Modifier.requiredSize(390.dp,frames.getValue(frame).dp).background(c.bg).testTag("capture"),contentAlignment=androidx.compose.ui.Alignment.BottomCenter) {
                            val new=frame=="NewEvent"
                            val event=EventForm(if(new)"" else "Linear algebra lecture",if(new)"" else "Room 204","",false,
                                "2026-12-03T10:00",if(new)"2026-12-03T11:00" else "2026-12-03T11:15","School")
                            if(frame.endsWith("Event")){
                                Box(Modifier.wrapContentHeight(androidx.compose.ui.Alignment.Top,unbounded=true).requiredHeight(frames.getValue(if(new)"NewEvent" else "Event").dp)){
                                    EventPage(event,listOf("School","Work","Personal","Club").map{it to it},if(new)null else "School",
                                        false,true,"",{},{},{},{},{},0.dp,0.dp)
                                }
                                if(frame=="DeleteEvent"){
                                    Box(Modifier.fillMaxSize().background(c.scrim))
                                    DeleteEventSheet(event,{},0.dp){}
                                }
                            }else{
                                Box(Modifier.fillMaxSize().padding(horizontal=20.dp)){
                                    TodayPage(date,false,dots,{events},androidx.compose.foundation.lazy.rememberLazyListState(),
                                        {},{},{},{},{},{},0.dp) { TaskList(tasks,"",{},{},true,{},{},listOf("algebra")) }
                                }
                                Box(Modifier.fillMaxSize().background(c.scrim))
                                val step=frame=="Step"
                                val title=if(step)"Eigenvalues practice" else tasks.tasks.first().title
                                val form=TaskForm(title,if(step)"Problem set 5, questions 2 to 8. Check the repeated root case." else "",
                                    date.toString(),!step,step,"review",if(step)30 else null,step)
                                TaskSheet(form,{},{},{},true,if(step)title else "Edit task",if(step)"Linear algebra final" else "",today=date,inset=0.dp)
                            }
                        }
                    }
                }
            }
        }
        for(name in frames.keys)for(night in listOf(true,false)){
            compose.runOnIdle{frame=name;dark=night}
            compose.waitForIdle()
            capture(name+if(night)"" else "Light")
        }
    }

    @Test fun readOnlyEventAllowsPreparationButNoWrite() {
        var prepared=false
        compose.setContent {DccTheme(true) {
            EventPage(EventForm("Review","Room 5","",false,"2026-12-03T10:00","2026-12-03T11:15","School"),
                emptyList(),"School",true,true,"",{},{},{error("write")},{error("delete")},{prepared=true})
        }}
        compose.onNodeWithText("School calendar · Read-only").assertExists()
        compose.onNodeWithText("Save changes").assertDoesNotExist()
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.onNodeWithText("Prepare for this").performScrollTo().performClick()
        compose.runOnIdle{check(prepared)}
    }

    @Test fun backMidEntryProtectsDirtyDraft() {
        var open by mutableStateOf(true)
        lateinit var dispatcher:androidx.activity.OnBackPressedDispatcher
        compose.mainClock.autoAdvance=false
        compose.setContent { DccTheme(true) {
            if(open)EditorOverlay(true,true,{open=false}) { close ->
                dispatcher=checkNotNull(androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
                SheetBody("Edit task",close){androidx.compose.material3.Text("Draft")}
            }
        } }
        compose.mainClock.advanceTimeBy(Motion.Fast.toLong())
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(Motion.Enter.toLong())
        compose.onNodeWithText("Keep editing").performClick()
        compose.mainClock.advanceTimeBy(Motion.Enter.toLong())
        compose.onNodeWithText("Draft").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close").performClick()
        compose.mainClock.advanceTimeBy(Motion.Enter.toLong())
        compose.onNodeWithText("Discard").performClick()
        compose.mainClock.advanceTimeBy(Motion.Enter*2L)
        compose.onNodeWithText("Draft").assertDoesNotExist()
    }
    @Test fun undoWhileSavingUsesConfirmedVersion() {
        var row by mutableStateOf(DayTask("one","Return books"))
        val writes=mutableListOf<Boolean>()
        compose.mainClock.autoAdvance=false
        compose.setContent { DccTheme(true) {
            TaskList(DayTasks(listOf(row),emptyList()),"",{},{},true,{
                writes.add(!it.completed)
                row=it.copy(completed=!it.completed,saving=true)
            },{})
        } }
        compose.onNodeWithText("Open only").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithContentDescription("Complete Return books").performClick()
        compose.mainClock.advanceTimeBy(Motion.Fast.toLong())
        compose.onNodeWithContentDescription("Reopen Return books").performClick()
        compose.mainClock.advanceTimeBy(Motion.Fast.toLong())
        compose.runOnIdle {
            check(writes==listOf(true))
            row=row.copy(saving=false)
        }
        compose.mainClock.advanceTimeBy(Motion.UndoWindow)
        compose.runOnIdle {
            check(writes==listOf(true,false))
            row=row.copy(saving=false)
        }
        compose.mainClock.advanceTimeBy(Motion.Standard.toLong()+50)
        compose.onNodeWithContentDescription("Complete Return books").assertIsDisplayed()
        compose.onNodeWithText("Saving…").assertDoesNotExist()
    }
    private val date = java.time.LocalDate.of(2026,12,3)
    private val events = listOf(
        Appointment("lecture","Linear algebra lecture","10:00","11:15","School","Room 204"),
        Appointment("sync","Team sync","1:00","1:30","Work","Video call"),
        Appointment("climbing","Climbing with friends","6:30","7:30","Personal")
    )
    private val dots = mapOf(1 to "work",2 to "school personal",3 to "school work personal",4 to "work",6 to "club",
        7 to "school",9 to "school",10 to "school personal",11 to "school",13 to "club",15 to "work",19 to "personal")
        .mapKeys { date.withDayOfMonth(it.key) }.mapValues { it.value.split(" ") }
    private val tasks = DayTasks(listOf(
        DayTask("a","Email the registrar about my transcript",important=true),
        DayTask("b","Pick up the package"),DayTask("c","Draft notes for team sync",true)
    ),listOf(
        DayGroup("algebra","Linear algebra final","Exam in 7 days",listOf(
            DayTask("1","Eigenvalues practice",true,30,group="algebra"),
            DayTask("2","Diagonalization notes",false,25,group="algebra"),
            DayTask("3","Past paper, questions 1–4",false,20,group="algebra")
        )),
        DayGroup("os","Operating systems project","Due in 8 days",listOf(
            DayTask("4","Design",false,45,group="os"),DayTask("5","Implementation",false,45,group="os")
        ))
    ))

    @Test fun easeFrames(){
        val frames=listOf("Day","Month","OfflineDay","Timed","AllDay","Delete")
        var frame by mutableStateOf("Day")
        var dark by mutableStateOf(true)
        var width by mutableIntStateOf(390)
        var scale by mutableFloatStateOf(1f)
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f,scale)){
                DccTheme(dark){key(frame,dark,width,scale){
                    val c=LocalDccColors.current
                    val month=frame=="Month"
                    val offline=frame=="OfflineDay"
                    Box(Modifier.requiredSize(width.dp,if(month)960.dp else 912.dp).background(c.bg).testTag("capture"),
                        contentAlignment=androidx.compose.ui.Alignment.BottomCenter){
                        if(frame in frames.take(3)){
                            val rows=if(month)listOf(Appointment("1","Linear algebra final","9:00 AM","12:00 PM","School","Main hall"),
                                Appointment("2","End of exam drinks","8:00 PM","10:00 PM","Personal"))
                                else listOf(Appointment("3","Scheduler pairing","11:00 AM","12:00 PM","Work"))
                            Column {
                                Box(Modifier.weight(1f).padding(horizontal=20.dp)){
                                    TodayPage(date.plusDays(if(month)7 else 1),month,dots,{rows},androidx.compose.foundation.lazy.rememberLazyListState(),
                                        {},{},{},if(offline)null else ({}),{},{},38.dp,offline=offline,today=date,banners={
                                            if(offline)SaveBanner(true,"You’re offline","Saved at 9:20 AM",true){}
                                        }){
                                        TaskList(DayTasks(if(offline)listOf(DayTask("books","Return the library books"))else emptyList(),emptyList()),"",{},{},!offline,{},{},offline=offline)
                                    }
                                }
                                TabBar(Destination.Today,{},inset=0.dp){
                                    Box(Modifier.padding(start=14.dp,end=14.dp,top=12.dp,bottom=6.dp)){
                                        HermesPill(androidx.compose.ui.text.input.TextFieldValue(),{},{},{},Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }else{
                            val deleting=frame=="Delete"
                            val form=if(frame=="AllDay")EventForm("Trip to Montreal","","",true,"2026-12-03","2026-12-06","Personal")
                                else EventForm("Study group",if(deleting)"Room 204" else "","",false,"2026-12-03T14:00","2026-12-03T15:00","School")
                            EventPage(form,listOf("School","Work","Personal","Club").map{it to it},if(deleting)"School" else null,
                                false,true,"",{},{},{},{},{},38.dp,0.dp)
                            if(deleting){
                                Box(Modifier.fillMaxSize().background(c.scrim))
                                DeleteEventSheet(form,{},0.dp){}
                            }
                        }
                    }
                }}
            }
        }
        for(w in listOf(390,320,360))for(font in listOf(1f,2f))for(name in frames)for(night in listOf(true,false)){
            if(!night && (w!=390||font!=1f))continue
            compose.runOnIdle{frame=name;dark=night;width=w;scale=font}
            compose.waitForIdle()
            capture(name+(if(night)"" else "Light")+(if(w==390&&font==1f)"" else "-$w-$font"))
        }
    }

    @Test fun todayFrames() {
        val frames=mapOf("Main" to 1286,"MainSearch" to 952,"Month" to 960,"Offline" to 844)
        var frame by mutableStateOf("Main")
        var dark by mutableStateOf(true)
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f,1f)) {
                DccTheme(dark) {
                    val c=LocalDccColors.current
                    key(frame,dark) {
                        Column(Modifier.requiredSize(390.dp,frames.getValue(frame).dp).background(c.bg).testTag("capture")) {
                            Box(Modifier.weight(1f).padding(horizontal=20.dp)) {
                                TodayPage(date,frame=="Month",dots,{if(frame=="Offline")emptyList() else events},androidx.compose.foundation.lazy.rememberLazyListState(),
                                    {},{},{},if(frame=="Offline")null else ({}),{},{},0.dp,offline=frame=="Offline",banners={
                                      if(frame=="Offline") {
                                        SaveBanner(true,"You’re offline","Showing what was saved at 9:20 AM",true){}
                                        SaveBanner(true,"One task didn’t save","Book dentist appointment"){}
                                      }
                                    }) {
                                    if(frame=="Offline")TaskList(DayTasks(listOf(tasks.tasks[1],DayTask("water","Water the plants",saving=true)),emptyList()),"",{},{},false,{},{},offline=true) else
                                    TaskList(tasks,"",{},{},true,{},{},listOf("algebra"),if(frame=="MainSearch")"notes" else "",false)
                                }
                            }
                            TabBar(Destination.Today,{},inset=0.dp) {
                                Box(Modifier.padding(start=14.dp,end=14.dp,top=12.dp,bottom=6.dp)) {
                                    HermesPill(androidx.compose.ui.text.input.TextFieldValue(),{},{},{},Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                }
            }
        }
        for (name in frames.keys) for (night in listOf(true,false)) {
            compose.runOnIdle { frame=name; dark=night }
            compose.waitForIdle()
            capture(name+if(night)"" else "Light")
        }
    }

    @Test fun findStepAndClose() {
        compose.setContent { DccTheme(true) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TaskList(tasks,"",{},{},false,{},{},listOf("os"))
            }
        } }
        compose.onNodeWithTag("task-tools").performScrollTo().performClick()
        compose.onNodeWithTag("task-find").assertIsFocused().performTextInput("NOTES")
        compose.onNodeWithText("Operating systems project").assertDoesNotExist()
        compose.onNodeWithText("Diagonalization notes").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("2 of 8 done").assertExists()
        compose.onNodeWithText("1 of 3").assertExists()
        compose.onNodeWithContentDescription("Close search").performScrollTo().performClick()
        compose.onNodeWithText("Diagonalization notes").assertDoesNotExist()
        compose.onNodeWithText("Implementation").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("task-add").assertExists()
    }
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

    @Test fun jiraFrames(){
        val frames=mapOf("Phone" to 1180,"PhoneStatus" to 844,"PhoneResolve" to 844,"PhoneTicket" to 844,"PhoneAccounts" to 1000,"PhoneFailed" to 844,"PhoneNew" to 900)
        val json=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open("tickets.json").bufferedReader().use{it.readText()}
        val now=java.time.Instant.parse("2026-12-26T12:00:00Z")
        val today=java.time.LocalDate.parse("2026-12-26")
        var frame by mutableStateOf("Phone")
        var dark by mutableStateOf(true)
        compose.activityRule.scenario.onActivity{it.enableEdgeToEdge()}
        compose.setContent{
            CompositionLocalProvider(LocalDensity provides Density(3f,1f)){
                DccTheme(dark){key(frame,dark){
                    val c=LocalDccColors.current
                    val data=remember{org.json.JSONObject(json).apply{
                        if(frame=="PhoneAccounts"||frame=="PhoneFailed")rows("accounts")[2].put("failed",true).put("error","token").put("synced","2026-12-24T10:00:00Z")
                        if(frame=="PhoneAccounts")rows("accounts")[1].put("writable",false)
                    }}
                    val ticket=data.rows("tickets")[1]
                    Box(Modifier.requiredSize(390.dp,frames.getValue(frame).dp).background(c.bg).testTag("capture"),contentAlignment=androidx.compose.ui.Alignment.BottomCenter){
                        when(frame){
                            "PhoneTicket"->TicketDetail(ticket,{},true,{},now,today,0.dp){TicketComment(true){_,_->false}}
                            "PhoneAccounts"->JiraAccounts(data,null,true,{},"meet-pebble",now,0.dp,0.dp)
                            "PhoneNew"->NewTicket(data.writableProjects(),"workitsbu:2",{},true,{},{},{_,_->error("unexpected network")},{_,_->},data.getJSONObject("form"),0.dp,0.dp)
                            else->{
                                Column{
                                    Box(Modifier.weight(1f),contentAlignment=androidx.compose.ui.Alignment.BottomCenter){
                                        Box(Modifier.padding(horizontal=20.dp)){
                                            TicketList(data,true,"",{},{},{},{},{},{},false,{},{},now,today,0.dp)
                                        }
                                        if(frame=="PhoneFailed")Box(Modifier.padding(bottom=18.dp)){
                                            TicketNoticeBar(TicketNotice("Jira didn’t save that. ISS-214 is still In progress.","Try again",true)){}
                                        }
                                    }
                                    TabBar(Destination.Projects,{},inset=0.dp){
                                        Box(Modifier.padding(start=14.dp,end=14.dp,top=12.dp,bottom=6.dp)){
                                            HermesPill(androidx.compose.ui.text.input.TextFieldValue(),{},{},{},Modifier.fillMaxWidth())
                                        }
                                    }
                                }
                                if(frame=="PhoneStatus"||frame=="PhoneResolve"){
                                    Box(Modifier.fillMaxSize().background(c.scrim))
                                    if(frame=="PhoneStatus")StatusSheet(ticket,{},true,false,{},{},0.dp)
                                    else ReasonSheet(ticket,ticket.rows("moves").last().rows("fields").first(),{},{},0.dp)
                                }
                            }
                        }
                    }
                }}
            }
        }
        for(name in frames.keys)for(night in listOf(true,false)){
            compose.runOnIdle{frame=name;dark=night}
            compose.waitForIdle()
            capture(name+if(night)"" else "Light")
        }
    }
    private fun capture(name: String) {
        val bitmap = compose.onNodeWithTag("capture").captureToImage().asAndroidBitmap()
        val dir = checkNotNull(compose.activity.getExternalFilesDir("design"))
        File(dir, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
