package online.captnuu.dcc

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable internal fun SaveBanner(visible:Boolean, title:String, detail:String, offline:Boolean=false, action:()->Unit) {
    val c=LocalDccColors.current
    AnimatedVisibility(visible, enter=expandVertically(animationSpec=Motion.move()),exit=shrinkVertically(animationSpec=Motion.leave())) {
        Row(Modifier.fillMaxWidth().padding(bottom=18.dp).background(if(offline)c.sf else c.bads,RoundedCornerShape(20.dp))
            .padding(14.dp),Arrangement.spacedBy(12.dp),Alignment.CenterVertically) {
            if(offline)Glyph(R.drawable.dcc_cloud,22,c.mu)
            Column(Modifier.weight(1f)) {
                Text(title,Modifier.lineBox(fig(15,700),15f),if(offline)c.ink else c.bad,style=fig(15,700))
                val size=if(offline)13 else 14
                Text(detail,Modifier.lineBox(fig(size),size.toFloat()),if(offline)c.mu else c.ink,style=fig(size))
            }
            Box(Modifier.height(44.dp).dccPress(CircleShape,onClick=action).background(if(offline)c.acs else c.bad)
                .padding(horizontal=14.dp),Alignment.Center) {
                Text(if(offline)"Retry" else "Review",Modifier.lineBox(fig(14,700),14f),if(offline)c.ink else c.bg,style=fig(14,700))
            }
        }
    }
}
