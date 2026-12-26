@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package online.captnuu.dcc

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*

@Composable internal fun Label(text:String){
    Text(text,color=LocalDccColors.current.mu,style=fig(13,600))
}

@Composable internal fun ActionButton(text:String, modifier:Modifier=Modifier, primary:Boolean=true, enabled:Boolean=true,
    danger:Boolean=false, icon:Int?=null, click:()->Unit){
    val c=LocalDccColors.current
    val background=when { danger -> if(primary)c.bad else c.bads;primary->c.ac;else->c.sf2 }
    val ink=when { danger -> if(primary)c.bg else c.bad;primary->c.onac;else->c.ink }
    Row(modifier.heightIn(min=52.dp).alpha(if(enabled)1f else .55f).dccPress(CircleShape,enabled,onClick=click)
        .background(background).padding(horizontal=20.dp),Arrangement.spacedBy(8.dp,Alignment.CenterHorizontally),Alignment.CenterVertically){
        if(icon!=null)Glyph(icon,20,ink)
        Text(text,color=ink,style=if(primary)fig(16,700) else fig(15,600))
    }
}

@Composable internal fun DccField(label:String,value:String,modifier:Modifier=Modifier,placeholder:String="",lines:Int=1,
    enabled:Boolean=true, emphasis:Boolean=false, secret:Boolean=false,keyboard:KeyboardOptions=sentenceKeyboard,change:(String)->Unit){
    val c=LocalDccColors.current
    Column(modifier.fillMaxWidth(),Arrangement.spacedBy(6.dp)){
        Label(label)
        val shape=RoundedCornerShape(14.dp)
        val style=when{emphasis->DccType.sheet;lines>1->fig(15);else->fig(16)}
        val surface=if(emphasis)Modifier.drawBehind {
            drawRect(c.ac,topLeft=androidx.compose.ui.geometry.Offset(0f,size.height-2.dp.toPx()),size=size.copy(height=2.dp.toPx()))
        }else Modifier.background(c.sf2,shape)
        BasicTextField(value,change,Modifier.fillMaxWidth().then(surface).semantics { contentDescription=label }
            .heightIn(min=when(lines){1->48.dp;2->68.dp;else->89.dp}).padding(horizontal=if(emphasis)2.dp else 14.dp,vertical=if(lines>1)12.dp else 0.dp),
            enabled=enabled,singleLine=lines==1,maxLines=if(lines==1)1 else 8,textStyle=style.copy(color=c.ink),cursorBrush=SolidColor(c.ac),
            keyboardOptions=if(secret)KeyboardOptions(keyboardType=KeyboardType.Password) else keyboard,
            visualTransformation=if(secret)PasswordVisualTransformation() else VisualTransformation.None,
            decorationBox={editor->Box(contentAlignment=if(lines==1)Alignment.CenterStart else Alignment.TopStart){
                if(value.isEmpty())Text(placeholder,color=c.mu,style=style)
                editor()
            }})
    }
}

@Composable internal fun ToggleRow(title:String,checked:Boolean,detail:String="",enabled:Boolean=true,onChange:(Boolean)->Unit){
    val c=LocalDccColors.current
    val view=LocalView.current
    val position=animateDpAsState(if(checked)20.dp else 0.dp,Motion.move(),label="Switch position")
    val track by animateColorAsState(if(checked)c.ac else c.ln,Motion.move(Motion.Fast),label="Switch")
    val knob by animateColorAsState(if(checked)c.onac else c.mu,Motion.move(Motion.Fast),label="Knob")
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).semantics{toggleableState=ToggleableState(checked)}
        .dccPress(RoundedCornerShape(12.dp),enabled,Role.Switch){view.lightTick();onChange(!checked)},
        Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
            Text(title,color=c.ink,style=fig(15,600))
            if(detail.isNotBlank())Text(detail,color=c.mu,style=fig(13))
        }
        Box(Modifier.size(50.dp,30.dp).background(track,CircleShape).padding(4.dp)){
            Box(Modifier.size(22.dp).graphicsLayer{translationX=position.value.toPx()}.background(knob,CircleShape))
        }
    }
}

@Composable internal fun Choices(label:String,options:List<String>,active:Int,dots:Boolean=false,choose:(Int)->Unit){
    val c=LocalDccColors.current
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(label.isNotEmpty())Label(label)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            options.forEachIndexed { i,name->
                val border by animateColorAsState(if(active==i)c.ac else c.ln,Motion.move(Motion.Fast),label="Border")
                val fill by animateColorAsState(if(active==i)c.acs else Color.Transparent,Motion.move(Motion.Fast),label="Selection")
                Row(Modifier.heightIn(min=44.dp).semantics{selected=i==active}.dccPress(CircleShape){choose(i)}
                    .background(fill).border(1.5.dp,border,CircleShape).padding(horizontal=14.dp),Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
                    if(dots)Box(Modifier.size(8.dp).background(c.area(name),CircleShape))
                    Text(name,color=c.ink,style=fig(14,600))
                }
            }
        }
    }
}

internal val sentenceKeyboard=KeyboardOptions(capitalization=androidx.compose.ui.text.input.KeyboardCapitalization.Sentences)
internal val numberKeyboard=KeyboardOptions(keyboardType=KeyboardType.Number)
