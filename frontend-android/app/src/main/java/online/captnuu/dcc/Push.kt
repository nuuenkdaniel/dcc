package online.captnuu.dcc

import androidx.core.content.edit

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.tasks.Tasks
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.time.LocalTime
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

internal const val OPEN_JIRA="online.captnuu.dcc.OPEN_JIRA"
internal val pushSites=mapOf("issretail" to "ISS Retail","workitsbu" to "Workit","meet-pebble" to "Pebble")
private fun Context.pushPrefs()=getSharedPreferences("push-v1",Context.MODE_PRIVATE)
internal fun quietNow(minute:Int,start:Int,end:Int)=if(start>end) minute>=start||minute<end else minute in start until end
internal fun pushAllowed(data:Map<String,String>,device:String?,enabled:Boolean,quiet:Boolean):Boolean =
    enabled && !device.isNullOrEmpty() && data["device"]==device &&
    data["event"]?.let{runCatching{UUID.fromString(it).toString()==it}.getOrDefault(false)}==true &&
    (data["category"]=="test" || data["category"]=="jira"&&!quiet)

internal data class PushOptions(val enabled:Boolean=false,val jira:Boolean=true,val sites:Set<String> = pushSites.keys,
    val quiet:Boolean=false,val start:Int=1320,val end:Int=420,val busy:Boolean=false,val message:String="")

internal data class MorningOptions(val enabled:Boolean=false, val minute:Int=DEFAULT_MORNING)

internal class PushController(private val app:Application,private val scope:CoroutineScope,
    private val tokenProvider:suspend ()->String={
        withContext(Dispatchers.IO){Tasks.await(FirebaseMessaging.getInstance().token,15,TimeUnit.SECONDS)}
    },
    private val post:suspend (JSONObject)->Unit){
    private val prefs=app.pushPrefs()
    private val local=app.morningPrefs()
    val morning=MutableStateFlow(MorningOptions(local.getBoolean("enabled",false),local.getInt("minute",DEFAULT_MORNING)))

    fun setMorning(next:MorningOptions){
        if(owner==null || next.minute !in 0..1439)return
        local.edit {
            if(next.minute!=morning.value.minute)remove("shown")
            putBoolean("enabled",next.enabled)
            putInt("minute",next.minute)
        }
        morning.value=next
        if(next.enabled)MorningAlarm.schedule(app) else MorningAlarm.stop(app)
    }

    private val mutex=Mutex()
    val options=MutableStateFlow(PushOptions())
    private var owner:String?=null
    val bound get()=owner!=null
    private var lastSync=0L
    private var generation=0L
    // A restored session can edit its local alarm before the server is reachable.
    fun restoreLocal(account:String){
        if(prefs.getString("owner",null)==account && prefs.getBoolean("enabled",false))load(account)
    }

    private fun load(account:String){
        if(owner!=account){
            if(prefs.getString("owner",null)!=account)clear()
            owner=account
            options.value=PushOptions(prefs.getBoolean("enabled",false),prefs.getBoolean("jira",true),
                prefs.getStringSet("sites",pushSites.keys)!!.toSet(),prefs.getBoolean("quiet",false),
                prefs.getInt("start",1320),prefs.getInt("end",420))
        }
    }
    fun bind(account:String){
        load(account)
        if(!options.value.busy && (options.value.enabled||prefs.getBoolean("remove",false)) &&
            (System.currentTimeMillis()-lastSync>3600000L||prefs.getBoolean("refresh",false)&&System.currentTimeMillis()-lastSync>60000L)) sync(options.value)
    }
    fun clear(){
        generation++
        local.edit { clear() }
        morning.value=MorningOptions()
        MorningAlarm.stop(app)
        owner=null
        lastSync=0L
        prefs.edit().clear().apply()
        options.value=PushOptions()
        val manager=app.getSystemService(NotificationManager::class.java)
        manager.cancel("dcc-push",1)
        manager.cancel("dcc-push",2)
    }
    fun update(value:PushOptions)=sync(value)
    fun test()=sync(options.value,true)
    private fun sync(next:PushOptions,test:Boolean=false){
        val account=owner?:return
        if(options.value.busy||test&&!next.enabled)return
        val current=++generation
        val id=prefs.getString("device",null)?:UUID.randomUUID().toString()
        val previous=options.value
        // Disable locally immediately, even while offline. Retry revocation on reconnect.
        if(!next.enabled){
            prefs.edit().putBoolean("enabled",false).putBoolean("remove",true).apply()
            MorningAlarm.stop(app)
            app.getSystemService(NotificationManager::class.java).apply{cancel("dcc-push",1);cancel("dcc-push",2)}
        }
        options.value=next.copy(busy=true,message="Saving…")
        lastSync=System.currentTimeMillis()
        scope.launch{
            mutex.withLock{
                if(generation!=current)return@withLock
                try{
                    fun body(op:String)=JSONObject().put("workspaceOwner",account).put("device",id).put("op",op)
                    if(next.enabled){
                        val token=tokenProvider()
                        if(generation!=current)return@withLock
                        post(body("register").put("token",token).put("sites",JSONArray(if(next.jira)next.sites else emptySet<String>())))
                    }else post(body("unregister"))
                    if(generation!=current)return@withLock
                    prefs.edit().putString("owner",account).putString("device",id).putBoolean("enabled",next.enabled)
                        .putBoolean("jira",next.jira).putStringSet("sites",next.sites).putBoolean("quiet",next.quiet)
                        .putInt("start",next.start).putInt("end",next.end).remove("remove").remove("refresh").apply()
                    if(next.enabled && !previous.enabled)MorningAlarm.schedule(app)
                    if(test)post(body("test"))
                    if(generation==current)options.value=next.copy(busy=false,message=if(test)"Test queued." else "")
                }catch(e:CancellationException){throw e}
                catch(_:Exception){
                    if(generation==current){
                        lastSync=System.currentTimeMillis()-3540000L
                        options.value=(if(next.enabled)previous else next).copy(busy=false,message=when{
                            !next.enabled->"Off on this phone. Server removal will retry."
                            test->"Couldn’t confirm the test."
                            else->"Couldn’t connect to push notifications. Try again later."
                        })
                    }
                }
            }
        }
    }
}

class DccMessagingService:FirebaseMessagingService(){
    override fun onNewToken(token:String){
        val prefs=pushPrefs()
        if(!prefs.getBoolean("enabled",false))return
        prefs.edit().putBoolean("refresh",true).apply()
        android.os.Handler(mainLooper).post{(application as DccApplication).workspace.refresh()}
    }
    override fun onMessageReceived(message:RemoteMessage)=displayPush(message.data)
}

internal fun Context.displayPush(data:Map<String,String>){
        val prefs=pushPrefs()
        val quiet=prefs.getBoolean("quiet",false)&&quietNow(LocalTime.now().toSecondOfDay()/60,prefs.getInt("start",1320),prefs.getInt("end",420))
        if(!pushAllowed(data,prefs.getString("device",null),prefs.getBoolean("enabled",false),quiet))return
        val jira=data["category"]=="jira"
        if(jira&&!prefs.getBoolean("jira",true))return
        val manager=getSystemService(NotificationManager::class.java)
        if(!manager.areNotificationsEnabled())return
        val event=data.getValue("event")
        val seen=prefs.getString("seen","").orEmpty().split(',').filter{it.isNotBlank()}
        if(event in seen)return
        val id=if(jira)1 else 2
        val channel=if(jira)"jira-assignments" else "push-tests"
        manager.createNotificationChannel(NotificationChannel(channel,if(jira)"Jira assignments" else "Test notifications",NotificationManager.IMPORTANCE_DEFAULT))
        val intent=Intent(this,MainActivity::class.java).apply{
            action=if(jira)OPEN_JIRA else Intent.ACTION_MAIN
        }
        val tap=PendingIntent.getActivity(this,id,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val alert=Notification.Builder(this,channel).setSmallIcon(R.drawable.dcc_bell)
            .setContentTitle("DCC").setContentText(if(jira)"You have new Jira work. Open Projects to review." else "Push notifications are working.")
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(tap).setAutoCancel(true).build()
        if(prefs.getBoolean("enabled",false)&&prefs.getString("device",null)==data["device"]){
            manager.notify("dcc-push",id,alert)
            prefs.edit().putString("seen",(seen+event).takeLast(100).joinToString(",")).apply()
        }
}

@Composable internal fun PushSettings(push:PushController,close:()->Unit){
    val morning by push.morning.collectAsState()
    val value by push.options.collectAsState()
    val allowed=timerAlertState().notifications
    val context=LocalContext.current
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){
        if(it)push.update(value.copy(enabled=true))
    }
    SheetBody("Notifications",close){
        ToggleRow("Push notifications",value.enabled,"For this phone. Timer and save alerts are separate.",!value.busy){
            if(it&&!allowed&&Build.VERSION.SDK_INT>=33)request.launch(Manifest.permission.POST_NOTIFICATIONS)
            else if(it&&!allowed)context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))
            else push.update(value.copy(enabled=it))
        }
        if(!allowed)ActionButton("Android notification settings",Modifier.fillMaxWidth(),false){
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))
        }
        if(value.enabled){
            ToggleRow("Morning summary",morning.enabled,"Events, tasks and important email. Silent on empty days."){
                push.setMorning(morning.copy(enabled=it))
            }
            if(morning.enabled){
                val hour=morning.minute/60
                val minute=morning.minute%60
                ActionButton("Every day at "+LocalTime.of(hour,minute).clockLabel(),Modifier.fillMaxWidth(),false){
                    TimePickerDialog(context,{_,h,m->
                        push.setMorning(push.morning.value.copy(minute=h*60+m))
                    },hour,minute,false).show()
                }
            }
            ToggleRow("Jira assignments",value.jira,"New assignments only. Ticket details stay private.",!value.busy){push.update(value.copy(jira=it))}
            if(value.jira)pushSites.forEach{(site,name)->
                ToggleRow(name,site in value.sites,enabled=!value.busy){
                    push.update(value.copy(sites=if(it)value.sites+site else value.sites-site))
                }
            }
            ToggleRow("Quiet hours",value.quiet,"Silence Jira alerts during these hours.",!value.busy){push.update(value.copy(quiet=it))}
            if(value.quiet){
                fun pick(start:Boolean){
                    TimePickerDialog(context,{_,h,m->
                        val minute=h*60+m
                        if(minute!=if(start)value.end else value.start)
                            push.update(if(start)value.copy(start=minute) else value.copy(end=minute))
                    },(if(start)value.start else value.end)/60,(if(start)value.start else value.end)%60,false).show()
                }
                Row {
                    ActionButton("From "+LocalTime.of(value.start/60,value.start%60).clockLabel(),Modifier.weight(1f),false,enabled=!value.busy){pick(true)}
                    ActionButton("To "+LocalTime.of(value.end/60,value.end%60).clockLabel(),Modifier.weight(1f),false,enabled=!value.busy){pick(false)}
                }
            }
            ActionButton("Send test notification",Modifier.fillMaxWidth(),enabled=allowed&&!value.busy){push.test()}
        }
        if(value.message.isNotEmpty())Text(value.message,style=fig(14),color=LocalDccColors.current.mu)
    }
}
