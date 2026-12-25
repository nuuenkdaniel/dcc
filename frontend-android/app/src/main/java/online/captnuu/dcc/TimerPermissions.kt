package online.captnuu.dcc
import androidx.compose.foundation.background
import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal data class TimerAlerts(val notifications:Boolean,val precise:Boolean)
@Composable internal fun timerAlertState():TimerAlerts{
 val context=LocalContext.current
 fun read()=TimerAlerts(context.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled(),
  Build.VERSION.SDK_INT<31||context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms())
 var state by remember{mutableStateOf(read())}
 androidx.lifecycle.compose.LifecycleResumeEffect(context){state=read();onPauseOrDispose{}}
 return state
}
@Composable internal fun TimerPermissions(alerts:TimerAlerts,close:()->Unit){
 val c=LocalDccColors.current
 val context=LocalContext.current
 var notice by remember{mutableStateOf("")}
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){allowed->notice=if(allowed)"Notifications enabled." else "Timer works without notifications."}
 SheetBody("Get alerts on time",close){
  @Composable fun setting(title:String,detail:String,on:Boolean,open:()->Unit){
   Row(Modifier.fillMaxWidth(),Arrangement.spacedBy(8.dp),androidx.compose.ui.Alignment.CenterVertically){
    Box(Modifier.size(44.dp).background(c.sf2,androidx.compose.foundation.shape.RoundedCornerShape(14.dp)),androidx.compose.ui.Alignment.Center){Glyph(if(title=="Notifications")R.drawable.dcc_bell else R.drawable.dcc_timer,20,c.ac)}
    Column(Modifier.weight(1f)){
     Text(title,color=c.ink,style=fig(16,600))
     Text(detail,color=c.mu,style=fig(14))
    }
    if(on)MotionTextButton(onClick=open){Text("✓ On",style=fig(15,600),color=c.personal)} else ActionButton("Allow",click=open)
   }
  }
  setting("Notifications","A nudge when each step ends",alerts.notifications){
   if(Build.VERSION.SDK_INT>=33&&!alerts.notifications&&notice.isBlank())permission.launch(Manifest.permission.POST_NOTIFICATIONS)
   else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))
  }
  if(Build.VERSION.SDK_INT>=31)setting("Precise alarms","Without this, Android may delay alerts",alerts.precise){
   context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:${context.packageName}")))
  }
  Text("Your place in the session survives a restart. Force-stopping dcc turns alerts off until you open it again.",style=fig(14),color=c.mu)
  if(notice.isNotBlank())Text(notice,style=fig(13),color=c.mu)
  ActionButton("Done",Modifier.fillMaxWidth(),primary=false,click=close)
 }
}
