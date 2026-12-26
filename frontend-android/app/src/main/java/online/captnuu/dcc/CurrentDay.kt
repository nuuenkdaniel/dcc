package online.captnuu.dcc

import android.content.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.*
import kotlinx.coroutines.delay

@Composable internal fun currentDay():LocalDate {
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    DisposableEffect(context,lifecycle) {
        val receiver=object:BroadcastReceiver(){
            override fun onReceive(context:Context,intent:Intent){ now=ZonedDateTime.now() }
        }
        context.registerReceiver(receiver,IntentFilter().apply{
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        val observer=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_RESUME) now=ZonedDateTime.now()
        }
        lifecycle.addObserver(observer)
        onDispose { context.unregisterReceiver(receiver);lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(now){
        val midnight=now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        delay(Duration.between(Instant.now(),midnight.toInstant()).toMillis().coerceAtLeast(1))
        now=ZonedDateTime.now()
    }
    return now.toLocalDate()
}
