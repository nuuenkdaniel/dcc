package online.captnuu.dcc
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
@Composable fun AppearanceControl(initial:String?=null){
 val context=LocalContext.current;val prefs=remember{context.getSharedPreferences("dcc-preferences",0)};var choice by remember{mutableStateOf(initial?:prefs.getString("theme","dark")?:"dark")}
 val choices=listOf("dark","light","system")
 Segment(listOf("Dark","Light","System"),choices.indexOf(choice).coerceAtLeast(0)){
  choice=choices[it];prefs.edit().putString("theme",choice).apply()
 }
}
