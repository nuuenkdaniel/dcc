package online.captnuu.dcc

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

internal fun fig(size: Int, weight: Int = 400, numbers: Boolean = false, line: Float = size * 1.4f) =
    DccType.fig(size, line, weight, numbers).copy(textMotion = TextMotion.Animated)

@Composable internal fun Glyph(id: Int, size: Int, color: Color, label: String? = null) =
    Icon(painterResource(id), label, Modifier.size(size.dp), color)

@Composable internal fun TaskList(
    all: DayTasks, title: String, change: (String) -> Unit, add: () -> Unit, online: Boolean,
    toggle: (DayTask) -> Unit, edit: (DayTask) -> Unit, initialGroups: List<String> = emptyList(),
    initialQuery: String = "", requestSearchFocus: Boolean = true, offline:Boolean=false
) {
    val c = LocalDccColors.current
    var expanded by rememberSaveable { mutableStateOf(initialGroups) }
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var finding by rememberSaveable { mutableStateOf(initialQuery.isNotEmpty()) }
    var onlyOpen by rememberSaveable { mutableStateOf(false) }
    // An in-flight write cannot be replaced. Keep the undo intent separate
    // until the confirmed snapshot can supply the next expected version.
    val grace = remember { mutableStateMapOf<String, Boolean>() }
    val reversing = remember { mutableStateMapOf<String, Boolean>() }
    val latestToggle by rememberUpdatedState(toggle)
    val allRows=all.tasks+all.groups.flatMap { it.steps }
    grace.keys.toList().forEach { id ->
        LaunchedEffect(id) { delay(Motion.UndoWindow); grace.remove(id) }
    }
    reversing.keys.toList().forEach { id ->
        val current=allRows.find { it.key==id }
        LaunchedEffect(id,current,online) {
            if(current==null || !online || !current.saving) {
                reversing.remove(id)
                if(online && current?.completed==true) latestToggle(current)
            }
        }
    }
    fun display(row:DayTask) = if(row.key in reversing)row.copy(completed=false,saving=true) else row
    val (tasks, groups) = all.filter(query, onlyOpen, expanded.toSet(), grace.keys + reversing.keys)
    val close = { query = ""; finding = false }
    BackHandler(finding, close)
    val view = LocalView.current
    val check: (DayTask) -> Unit = {
        when {
            it.key in reversing -> reversing.remove(it.key)
            it.saving && it.completed && it.key in grace -> reversing[it.key]=true
            !it.saving -> {
                if (!it.completed) {
                    view.lightTick()
                    grace[it.key] = true
                } else grace.remove(it.key)
                toggle(it)
            }
        }
    }
    @Composable fun rows(values:List<DayTask>) {
        MovingRows(values,DayTask::key,animate=!finding){task,present->
            CheckRow(display(task),online && present,check,edit,task.key in grace || task.key in reversing,live=present)
        }
    }
    if(offline && !finding && all.groups.isEmpty()) {
        Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text("Tasks",Modifier.lineBox(fig(17,700),17f),c.ink,style=fig(17,700))
            tasks.forEach { task -> key(task.key) { CheckRow(task,false,check,edit) } }
            Text("Connect to add or change tasks.",Modifier.padding(top=8.dp).lineBox(fig(14),14f),c.mu,style=fig(14))
            FindTask { finding=true }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Tasks", Modifier.lineBox(fig(17,700),17f).alignByBaseline(), c.ink, style = fig(17, 700))
            Text("${all.done} of ${all.total} done", Modifier.lineBox(fig(14,500,true),14f).alignByBaseline(), c.mu, style = fig(14, 500, true))
            }
            Box(Modifier.height(44.dp).semantics { selected = onlyOpen }.dccPress(CircleShape) { onlyOpen = !onlyOpen }
                .background(if (onlyOpen) c.acs else Color.Transparent).padding(horizontal = 14.dp), Alignment.Center) {
                Text("Open only", Modifier.lineBox(fig(14,600),14f), c.ac, style = fig(14,600))
            }
        }
        if(offline&&!finding)Text("Connect to add or change tasks.",color=c.mu,style=fig(14)) else Crossfade(finding, animationSpec = Motion.move(), label = "Find a task") { search ->
            val focus = remember { FocusRequester() }
            val value = if (search) query else title
            val style = fig(if (search) 16 else 15)
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .background(if (search) c.sf2 else c.sf, if (search) CircleShape else RoundedCornerShape(16.dp))
                .padding(start = if (search) 16.dp else 14.dp, end = 6.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Glyph(if (search) R.drawable.dcc_search else R.drawable.dcc_plus, 20, c.mu)
                BasicTextField(value, { if (search) query = it else change(it) },
                    Modifier.weight(1f).heightIn(min = 48.dp).testTag(if (search) "task-find" else "task-add").focusRequester(focus),
                    enabled = search || online, singleLine = true, textStyle = style.copy(color=c.ink),
                    cursorBrush = SolidColor(c.ac), keyboardOptions = KeyboardOptions(imeAction=ImeAction.Done,capitalization=if(search)androidx.compose.ui.text.input.KeyboardCapitalization.None else androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
                    keyboardActions = KeyboardActions(onDone={ if (!search) add() else defaultKeyboardAction(ImeAction.Done) }),
                    decorationBox = { editor ->
                        Box(Modifier.padding(horizontal=2.dp), Alignment.CenterStart) {
                            if (value.isEmpty()) Text(if (search) "Find a task on this day" else "Add a task", color=c.mu, style=style)
                            editor()
                        }
                    })
                if (search) Box(Modifier.size(44.dp).dccPress(CircleShape, onClick=close), Alignment.Center) {
                    Glyph(R.drawable.dcc_x,18,c.mu,"Close search")
                } else Box(Modifier.height(44.dp).dccPress(CircleShape, online, onClick=add).padding(horizontal=12.dp), Alignment.Center) {
                    Text("Add", Modifier.lineBox(fig(14,700),14f), c.ac, style=fig(14,700))
                }
            }
            LaunchedEffect(search, finding) { if (search && finding && requestSearchFocus) focus.requestFocus() }
        }
        if (query.isNotBlank() && tasks.isEmpty() && groups.isEmpty()) Text("No task on this day matches.", color=c.mu, style=fig(15))
        rows(tasks)
        groups.forEach { visible -> key(visible.group.id) {
            val group = visible.group
            Column(Modifier.fillMaxWidth().background(c.sf, RoundedCornerShape(20.dp)).padding(horizontal=14.dp,vertical=6.dp)) {
                Row(Modifier.fillMaxWidth().dccPress(RoundedCornerShape(12.dp),query.isBlank()) {
                    expanded = if (visible.expanded) expanded - group.id else expanded + group.id
                }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical=6.dp), Arrangement.spacedBy(2.dp)) {
                        Text(group.title,Modifier.lineBox(fig(15,700),15f),c.ink,style=fig(15,700))
                        val detail = listOf(group.detail,"${group.remaining} min left").filter(String::isNotEmpty).joinToString(" · ")
                        Text(detail,Modifier.lineBox(fig(13,400,true),13f),c.mu,style=fig(13,400,true))
                    }
                    Text("${group.done} of ${group.steps.size}",Modifier.lineBox(fig(13,600,true),13f),c.mu,style=fig(13,600,true))
                    val angle = animateFloatAsState(if (visible.expanded) 180f else 0f, Motion.move(),label="Chevron")
                    Icon(painterResource(R.drawable.dcc_down),if(visible.expanded)"Collapse steps" else "Expand steps",
                        Modifier.size(20.dp).graphicsLayer { rotationZ = angle.value }, c.mu)
                }
                val progress = animateFloatAsState(kotlin.math.round(100f*group.done/group.steps.size)/100f,Motion.move(),label="Progress")
                Canvas(Modifier.fillMaxWidth().height(4.dp).background(c.sf2,CircleShape)) {
                    drawRoundRect(c.school,size=size.copy(width=size.width*progress.value),cornerRadius=androidx.compose.ui.geometry.CornerRadius(size.height/2))
                }
                Spacer(Modifier.height(8.dp))
                AnimatedVisibility(visible.expanded,enter=expandVertically(animationSpec=Motion.move()),exit=shrinkVertically(animationSpec=Motion.leave())) {
                    rows(visible.rows)
                }
            }
        } }
        if (!finding) FindTask { finding=true }
    }
}

@Composable private fun FindTask(show:()->Unit) {
    val c=LocalDccColors.current
    Row(Modifier.padding(top=8.dp).fillMaxWidth().heightIn(min=48.dp).testTag("task-tools")
        .dccPress(CircleShape) { show() }.background(c.sf2).padding(horizontal=16.dp),
        Arrangement.spacedBy(8.dp),Alignment.CenterVertically) {
        Glyph(R.drawable.dcc_search,20,c.mu)
        Text("Find a task",Modifier.lineBox(fig(16),16f),c.mu,style=fig(16))
    }
}

internal data class JiraBadge(val key:String,val date:String,val color:Color)

@Composable internal fun CheckRow(task: DayTask, online:Boolean, toggle:(DayTask)->Unit, edit:(DayTask)->Unit,undo:Boolean=false,detail:String?=null,live:Boolean=true,badge:JiraBadge?=null) {
    val c = LocalDccColors.current
    val fill = animateFloatAsState(if(task.completed) 1f else 0f, Motion.move(Motion.Fast), label="Check")
    val ink by animateColorAsState(if(task.completed||task.saving)c.mu else c.ink, Motion.move(), label="Completed")
    Row(Modifier.fillMaxWidth().heightIn(min=if(task.group==null)48.dp else 45.dp),verticalAlignment=Alignment.CenterVertically) {
        Canvas(Modifier.size(24.dp).semantics {
            contentDescription=badge?.let{"Change status of "+it.key} ?: ((if(task.completed)"Reopen " else "Complete ")+task.title)
            toggleableState=ToggleableState(task.completed)
        }.dccPress(CircleShape,online&&(!task.saving||undo),Role.Checkbox){toggle(task)}) {
            val r=size.width/2
            val t=fill.value
            drawCircle(androidx.compose.ui.graphics.lerp(c.mu,c.ac,t),r-1.dp.toPx(),style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(),pathEffect=if(task.saving)PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),3.64.dp.toPx())) else null))
            drawCircle(c.ac,r*t)
            val unit=size.width/36
            val points=listOf(Offset(11f,18.5f),Offset(15.5f,23f),Offset(25f,13.5f))
            for (i in 0..1) {
                val fraction=(t*2-i).coerceIn(0f,1f)
                if(fraction>0)drawLine(c.onac,points[i]*unit,androidx.compose.ui.geometry.lerp(points[i],points[i+1],fraction)*unit,1.8f*unit,StrokeCap.Round)
            }
        }
        Spacer(Modifier.width(14.dp))
        if(detail!=null)Column(Modifier.weight(1f).heightIn(min=54.dp).dccPress(RoundedCornerShape(8.dp),live&&!task.saving){edit(task)},verticalArrangement=Arrangement.Center){
            Text(task.title,color=ink,style=fig(15),textDecoration=if(task.completed)TextDecoration.LineThrough else null)
            if(badge==null)Text(detail,style=fig(13),color=c.mu)
            else Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Box(Modifier.heightIn(min=18.dp).background(if(task.completed)c.sf2 else c.acs,RoundedCornerShape(6.dp))
                    .padding(horizontal=6.dp),contentAlignment=Alignment.Center){
                    Text("Jira",style=fig(12,600),color=if(task.completed)c.mu else c.ac)
                }
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    append(detail)
                    if(badge.date.isNotBlank()){
                        append(" · ")
                        pushStyle(androidx.compose.ui.text.SpanStyle(color=badge.color))
                        append(badge.date)
                        pop()
                    }
                },Modifier.weight(1f),style=fig(13,numbers=true),color=c.mu)
            }
        }else Text(task.title,Modifier.weight(1f).dccPress(RoundedCornerShape(8.dp),live&&!task.saving){edit(task)}
            .padding(vertical=8.dp).lineBox(fig(15),15f),ink,style=fig(15),textDecoration=if(task.completed)TextDecoration.LineThrough else null)
        if(task.saving)Text("Saving…",Modifier.lineBox(fig(13),13f),c.mu,style=fig(13))
        if(task.important)Glyph(R.drawable.dcc_star,18,c.work,"Important")
        task.minutes?.let { Text("$it min",Modifier.padding(start=4.dp).lineBox(fig(13,400,true),12.5f),c.mu,style=fig(13,400,true)) }
    }
}
