package online.captnuu.dcc

import androidx.core.content.edit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import okhttp3.HttpUrl.Companion.toHttpUrl
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.util.UUID
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.*
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONObject
import org.json.JSONArray
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first

private const val ORIGIN = "https://dcc.home.captnuu.online"
internal const val MAIL_MAX_DECODED_BYTES = 2 * 1024 * 1024
internal const val MAIL_MAX_WIRE_BYTES = MAIL_MAX_DECODED_BYTES * 6 + 4096 // bounded before parse; JSON string escaping worst case
internal const val MAIL_CACHE_AUTHORITY_FILE = "mail-read-owner.enc"
data class WorkspaceState(val restoring:Boolean=false,val restorePending:Boolean=false,val signedIn:Boolean=false,val busy:Boolean=false,val notice:String="Sign in to connect to your workspace.",val pending:List<String> = emptyList(),val snapshots:Map<String,String> = emptyMap(),val online:Boolean=false,val legacyDrafts:List<String> = emptyList(),val failedWrite:String?=null,val reconnecting:Boolean=false,
    val refreshing:Boolean=false,val mailList:String?=null,val marking:Set<String> = emptySet(),
    val confirmedMarks:Map<String,Boolean> = emptyMap(),val importanceFailure:String?=null)

internal fun WorkspaceState.refreshConnection(failed: Boolean): WorkspaceState =
    copy(reconnecting = failed && (signedIn || restorePending))

internal fun WorkspaceState.connectionLabel() = when {
    reconnecting -> "Reconnecting…"
    online -> "Connected"
    else -> "Offline"
}

internal fun parseMailHtmlPayload(raw:String,wireCap:Int=MAIL_MAX_WIRE_BYTES):WorkspaceModel.MailHtmlResult {
    require(raw.toByteArray(Charsets.UTF_8).size<=wireCap){"Formatted message is too large to cache safely."}
    val result=JSONObject(raw)
    val hasHtml=result.opt("hasHtml")
    val html=result.opt("html")
    require(hasHtml is Boolean){"Invalid formatted message response."}
    val htmlValue=when{
        html==JSONObject.NULL || html==null -> null
        html is String -> html
        else -> throw IllegalArgumentException("Invalid formatted message response.")
    }
    if(htmlValue!=null){
        require((hasHtml as Boolean) && htmlValue.isNotBlank() && htmlValue.toByteArray(Charsets.UTF_8).size<=MAIL_MAX_DECODED_BYTES){"Formatted message exceeds the safe size limit."}
    } else {
        require(!(hasHtml as Boolean)){"Invalid formatted message response."}
    }
    return WorkspaceModel.MailHtmlResult(htmlValue,hasHtml as Boolean)
}

/** Terminal I/O injection for isolated native hosts; no alternate sync logic. */
internal class WorkspaceModelDependencies(
    val storage:(String,Boolean,Boolean)->SessionStorage,
    val httpClient:OkHttpClient?,
    val registerConnectivity:Boolean,
    val clearCachedMailBodies:()->Unit,
    val displaySyncTiming:HermesDisplaySyncTiming=HermesDisplaySyncTiming(),
    val mailCacheDir:(()->java.io.File)?=null,
    val recoveryTiming:HermesChatRecoveryTiming=HermesChatRecoveryTiming()
)
private fun workspaceModelDependencies(application:Application)=WorkspaceModelDependencies(
    storage={name,strict,existingKeyOnly->EncryptedSessionStorage(application,name,strict,existingKeyOnly)},
    httpClient=null,
    registerConnectivity=true,
    clearCachedMailBodies={application.noBackupFilesDir.listFiles()?.filter{Regex("mail-(body|html)-([a-f0-9]{64}-[a-f0-9]{64}|[a-f0-9]{64})\\.enc").matches(it.name)}?.forEach{it.delete()};Unit},
    mailCacheDir={application.noBackupFilesDir}
)

class WorkspaceModel internal constructor(application:Application,private val dependencies:WorkspaceModelDependencies):AndroidViewModel(application) {
    constructor(application:Application):this(application,workspaceModelDependencies(application))
    private fun stored(name:String,strict:Boolean=false,existingKeyOnly:Boolean=false)=dependencies.storage(name,strict,existingKeyOnly)
    private val mutable = MutableStateFlow(WorkspaceState(restoring=true,busy=true,notice="Restoring session…"))
    val state = mutable.asStateFlow()
    private val mailAuthority=stored(MAIL_CACHE_AUTHORITY_FILE)
    private fun persistMailReadAuthority(owner:String){ if(Regex("^[a-f0-9]{64}$").matches(owner)) runCatching{mailAuthority.write(JSONObject().put("owner",owner).toString())} }
    private fun readMailReadAuthority():String? = runCatching{ val raw=mailAuthority.read()?:return null; JSONObject(raw).optString("owner").takeIf{Regex("^[a-f0-9]{64}$").matches(it)} }.getOrNull()
    private fun clearMailReadAuthority(){ runCatching{mailAuthority.clear()} }
    internal val push by lazy { PushController(getApplication(),viewModelScope){body->
        val fence=hermes.ownerFence()?:error("Sign in first")
        check(fence.owner==body.getString("workspaceOwner"))
        check(JSONObject(request("/api/v1/push",body,fence)).getBoolean("ok"))
    } }
    private fun clearWorkspaceCache(){commentDrafts.clear();lastMailRead=0;push.clear();cache.clear();dependencies.clearCachedMailBodies();clearMailReadAuthority()}
    private val queue=MutationQueue(stored("outbox.enc",strict=true))
    private val refreshLock=Mutex()
    private val writes=linkedMapOf<String,JSONObject>()
    private var receiptOwner:String?=null
    private val activeWrites=mutableSetOf<String>()
    private var foreground=false
    private var lastRead=0L
    private var refreshJob:Job?=null
    internal val commentDrafts = java.util.concurrent.ConcurrentHashMap<String,CommentDraft>()
    private var lastMailRead=0L
    private val readGenerations=mutableMapOf<String,Long>()
    private val workspaceWritesPath="/api/v1/workspace/writes"
    private fun connected():Boolean {
        val manager=connectivity?:return mutable.value.signedIn
        return manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)==true
    }
    fun setWorkspaceForeground(visible:Boolean){
        foreground=visible
        if(visible&&connected()&&!mutable.value.restoring)refresh()
    }
    internal val manualTaskLock=Mutex()
    private var displaySyncJob:Job?=null
    private var legacyTaskReceipt:String?=null
    private var displaySyncClaim:Triple<HermesOwnerFence,String,Long>?=null
    private val connectivity=if(dependencies.registerConnectivity)application.getSystemService(android.net.ConnectivityManager::class.java) else null
    private val networkCallback=object:android.net.ConnectivityManager.NetworkCallback(){
        override fun onAvailable(network:android.net.Network){viewModelScope.launch{updateConnectivity();if(!mutable.value.restoring&&(mutable.value.signedIn||mutable.value.restorePending))refresh()}}
        override fun onLost(network:android.net.Network){viewModelScope.launch{updateConnectivity()}}
    }
    private fun updateConnectivity(){
        val online=connected()&&mutable.value.signedIn
        mutable.value=mutable.value.copy(online=online,pending=if(online)writes.values.filterNot{it.optBoolean("unconfirmed")}.map(JSONObject::toString) else emptyList())
        if(!online)hermes.availability(false)
    }
    private val cache=stored("workspace.enc")
    private val sessions=PersistentSessionJar(stored("session.enc"),ORIGIN.toHttpUrl())
    private val client = (dependencies.httpClient?.newBuilder()?:OkHttpClient.Builder()).callTimeout(20,TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).cookieJar(sessions).build()
    val hermes:HermesConversationController=HermesConversationController(viewModelScope,{owner->stored("hermes-$owner.enc",strict=true)},{body->api("/api/v1/hermes/conversation",body)},recoveryStorageFor={owner->stored("hermes-chat-$owner-separate-v1.enc",strict=true,existingKeyOnly=true)},chatStorageFor={owner->stored("hermes-chat-$owner-v1.enc",strict=true)},legacyRecoveryStorageFor={owner->stored("hermes-$owner-separate-v1.enc",strict=true,existingKeyOnly=true)},onDisplaySync=::scheduleDisplaySync,recoveryTiming=dependencies.recoveryTiming,archiveStorageFor={owner->stored("hermes-archive-$owner-v1.enc",strict=true)})
    private suspend fun bindHermes(session:JSONObject){
        val owner=session.optString("workspaceOwner")
        if(Regex("^[a-f0-9]{64}$").matches(owner)){
            if(receiptOwner!=owner){
                if(readMailReadAuthority()?.let{it!=owner}==true){
                    clearWorkspaceCache()
                    resetMailFilter()
                    mutable.value=mutable.value.copy(snapshots=emptyMap(),confirmedMarks=emptyMap(),marking=emptySet())
                }
                hermes.bind(owner)
                writes.clear()
                legacyTaskReceipt=null
                receiptOwner=owner
                val restored=runCatching {
                    stored("workspace-receipts-$owner.enc").read()?.let{JSONArray(it).objects()}
                }.getOrNull()
                for(entry in restored.orEmpty()){
                    writes[entry.getString("id")]=entry
                }
            }else hermes.bind(owner)
            persistMailReadAuthority(owner)
            push.bind(owner)
        }else{push.clear();hermes.unbind();receiptOwner=null;writes.clear();clearMailReadAuthority()}
        updateConnectivity()
        try{hermes.chatCapabilities(api("/api/v1/hermes/action-capabilities"))}catch(_:Exception){hermes.availability(false)}
    }
    init {
      viewModelScope.launch{hermes.state.collect{
          displaySyncClaim?.let{claim->if(!displaySyncCurrent(claim)){
              displaySyncJob?.cancel();displaySyncJob=null;displaySyncClaim=null
              hermes.interruptDisplaySync(claim.first.owner,claim.second)
          }}
      }}
      connectivity?.registerDefaultNetworkCallback(networkCallback)
      if(dependencies.registerConnectivity)viewModelScope.launch {
        while(true){
            delay(2000)
            val state = mutable.value
            if ((state.signedIn || state.restorePending) && connected()) {
                if (state.signedIn) checkWorkspaceWrites()
                if (foreground && !state.restoring && System.currentTimeMillis()-lastRead>=15000) refresh()
            }
        }
      }
      viewModelScope.launch {
        try { withContext(Dispatchers.IO){sessions.restore()
            if(sessions.hasSession()){mutable.value=mutable.value.copy(legacyDrafts=runCatching{queue.list().map{it.toString()}}.getOrDefault(emptyList()))};if(sessions.hasSession())cache.read()?.let {raw->
                val data=JSONObject(raw);mutable.value=mutable.value.copy(snapshots=data.keys().asSequence().associateWith{data.getString(it)})
            } else clearWorkspaceCache()
        };restoreSession() }
        catch(_:Exception){
            val retained=withContext(Dispatchers.IO){sessions.hasSession()}
            val cached = retained && mutable.value.snapshots.isNotEmpty()
            if (retained && dependencies.registerConnectivity && !mutable.value.signedIn) {
                withContext(Dispatchers.IO) { readMailReadAuthority() }?.let { push.restoreLocal(it) }
            }
            mutable.value = mutable.value.copy(
                restorePending = retained && !mutable.value.signedIn,
                reconnecting = retained,
                notice = when {
                    cached -> ""
                    retained -> "Connection unavailable. Saved sign-in retained; retry to load data."
                    else -> "Session unavailable. Please sign in again."
                }
            )
        }
        finally {mutable.value=mutable.value.copy(restoring=false,busy=false)}
    } }
    override fun onCleared(){displaySyncJob?.cancel();hermes.unbind();connectivity?.unregisterNetworkCallback(networkCallback);super.onCleared()}
    private suspend fun restoreSession() {
        lastRead = System.currentTimeMillis()
        if(!withContext(Dispatchers.IO){sessions.hasSession()}) {hermes.unbind();mutable.value=WorkspaceState();return}
        val result=JSONObject(request("/api/v1/auth/session"))
        if(!result.getBoolean("authenticated")) {
            hermes.unbind()
            withContext(Dispatchers.IO){sessions.clear();clearWorkspaceCache()}
            mutable.value=WorkspaceState(notice="Session expired. Please sign in again.");return
        }
        mutable.value=mutable.value.copy(signedIn=true,restoring=false,restorePending=false,notice="Signed in")
        bindHermes(result)
        refreshAll()
    }
    internal suspend fun request(path:String,body:JSONObject?=null,ownerFence:HermesOwnerFence?=null,boundedRead:Boolean=false,maxBodyBytes:Int?=null):String {
      val clearing=path=="/api/v1/planner/clear-project-tasks"
      val workspaceWrite=clearing||path.startsWith(workspaceWritesPath)
      val scoped=path=="/api/v1/hermes/conversation"||ownerFence!=null
      val fence=ownerFence?:if(scoped)hermes.ownerFence()?.takeIf{it.owner==body?.optString("workspaceOwner")} else null
      return withContext(Dispatchers.IO) {
        val builder=Request.Builder().url(ORIGIN+path).header("Origin",ORIGIN)
        if(workspaceWrite&&fence!=null)builder.header("X-Dcc-Workspace-Owner",fence.owner)
        if(body!=null) builder.post(body.toString().toRequestBody("application/json".toMediaType()))
        val conversation=path=="/api/v1/hermes/conversation"
        if(conversation&&hermes.state.value.displaySyncVersion==1)builder.header("X-Dcc-Display-Sync","1")
        val jira=path.startsWith("/api/v1/jira")
        val callClient=if(workspaceWrite||jira)client.newBuilder().retryOnConnectionFailure(false).build() else if(boundedRead)hermesConversationClient(client,"read") else if(conversation)hermesConversationClient(client,body?.optString("op")) else if(path.endsWith("/extract")||path.endsWith("/session")||path.endsWith("/material"))client.newBuilder().callTimeout(180,TimeUnit.SECONDS).build() else client
        val response=if(jira)callClient.newCall(builder.build()).execute().use{
            HermesHttpResult(it.code,it.body?.string()?:"{}")
        } else if(conversation||boundedRead||workspaceWrite)awaitHermesHttp(callClient,builder.build(),maxBytes=maxBodyBytes) else callClient.newCall(builder.build()).execute().use{HermesHttpResult(it.code,if(it.isSuccessful)it.body?.string()?:"{}" else "{}")}
            if(response.code==401) {
                withContext(Dispatchers.Main.immediate){
                    // A delayed response from a prior Hermes/account generation
                    // must not erase a subsequently restored or signed-in session.
                    if(!scoped||fence!=null&&hermes.isCurrent(fence)){
                        hermes.unbind();sessions.clear();clearWorkspaceCache()
                        mutable.value=WorkspaceState(notice="Sign-in required [AUTH]. Saved requests were not resent.")
                    }
                }
                if(conversation)throw HermesHttpFailure(auth=true,status=response.code)
                throw IllegalStateException("Sign-in required. Check credentials or sign in again.")
            }
            if(jira&&response.code !in 200..299)throw IllegalStateException(runCatching{JSONObject(response.body).getString("error")}.getOrDefault("unknown"))
            if(conversation&&response.code !in 200..299)throw HermesHttpFailure(status=response.code)
            if(workspaceWrite&&!clearing&&response.code in listOf(400,404,409))return@withContext JSONObject().put("state",if(response.code==404)"missing" else "failed").put("code",response.code).toString()
            if(response.code==409) throw IllegalStateException("Changed on another device. Refresh before retrying.")
            check(response.code in 200..299) { "Request failed (HTTP ${response.code})." }
            response.body
      }
    }
    suspend fun hermesTaskReadback(fence:HermesOwnerFence):ManualTaskReadback {
        check(hermes.isCurrent(fence)){"Workspace changed"}
        return parseManualTaskReadback(JSONObject(request("/api/v1/planner/manual-tasks",ownerFence=fence,boundedRead=true)))
    }
    private fun displaySyncCurrent(claim:Triple<HermesOwnerFence,String,Long>) =
        mutable.value.signedIn&&hermes.isCurrent(claim.first)&&hermes.state.value.storageReady&&hermes.state.value.submitted?.turnKey==claim.second&&System.currentTimeMillis()<claim.third

    private fun scheduleDisplaySync(reply:JSONObject,fence:HermesOwnerFence){
        val facts=reply.optJSONObject("displaySync")?:return
        if(!validHermesDisplaySync(facts))return
        val claim=Triple(fence,reply.getString("turnKey"),reply.getLong("expiresAt"))
        if(!displaySyncCurrent(claim))return
        displaySyncJob?.cancel();displaySyncClaim=claim
        displaySyncJob=viewModelScope.launch{
            fun current()=displaySyncCurrent(claim)
            var tasks="";var calendar=""
            fun feedback(){if(current())hermes.displaySyncFeedback(fence,claim.second,listOf(tasks,calendar).filter{it.isNotEmpty()}.joinToString(" "))}
            try{withTimeout(dependencies.displaySyncTiming.budgetMillis){
                val taskFacts=facts.getJSONArray("tasks").objects()
                if(taskFacts.isNotEmpty()){
                    tasks=try{manualTaskLock.withLock{
                        val preferences=getApplication<Application>().getSharedPreferences("dcc-local-tasks",0)
                        val before=preferences.getString("tasks","[]")?:"[]";val base=preferences.getString("sync-base","[]")?:"[]"
                        val revision=preferences.getLong("sync-base-version",0)
                        val remote=withTimeout(dependencies.displaySyncTiming.readMillis){hermesTaskReadback(fence)}
                        if(!current())throw CancellationException()
                        cacheSnapshot("task",JSONObject().put("version",remote.version).put("data",JSONObject().put("tasks",JSONArray(remote.tasks))).toString())
                        if(before!=preferences.getString("tasks","[]")||base!=preferences.getString("sync-base","[]")||revision!=preferences.getLong("sync-base-version",0))"Tasks saved — newer phone edits retained; visibility not confirmed."
                        else{
                            val merged=mergeManualTaskReadback(base,before,remote,maxOf(revision,taskFacts.maxOf{it.getLong("version")}))
                            if(merged==null)"Tasks saved — readback is not current yet."
                            else if(merged.conflicts.isNotEmpty())"Tasks saved — local conflicts retained."
                            else{
                                check(preferences.edit().putString("tasks",merged.tasks).putString("sync-base",merged.base).putLong("sync-base-version",merged.version).commit())
                                val local=parseManualTaskReadback(JSONObject().put("version",merged.version).put("data",JSONObject().put("tasks",JSONArray(merged.tasks))))
                                if(hermesTasksPresent(taskFacts,remote)&&hermesTasksPresent(taskFacts,local))"Tasks synced — visible on this phone." else "Tasks refreshed — requested changes not all visible."
                            }
                        }
                    }}catch(error:CancellationException){
                        if(error !is TimeoutCancellationException)throw error
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        "Tasks saved — refresh timed out; local work retained."
                    }catch(_:Exception){"Tasks saved — refresh unavailable; local work retained."}
                }
                val calendarFacts=facts.getJSONArray("calendar").objects()
                if(calendarFacts.isNotEmpty()){
                    calendar="Calendar saved — syncing…";feedback()
                    calendar=when(readHermesCalendar(calendarFacts,dependencies.displaySyncTiming,::current,{
                        JSONObject(request("/api/v1/calendar/snapshot",ownerFence=fence,boundedRead=true))
                    }){snapshot->
                        if(!current())throw CancellationException()
                        val next=mutable.value.snapshots+("calendar" to snapshot.toString())
                        // Publish/cache as one non-suspending owner-fenced step;
                        // a logout/new owner cannot interleave a late cache write.
                        cache.write(JSONObject(next).toString())
                        if(current())mutable.value=mutable.value.copy(snapshots=mutable.value.snapshots+("calendar" to snapshot.toString()))
                    }){
                        HermesCalendarSyncResult.CONFIRMED->"Calendar synced — visible in the server snapshot."
                        HermesCalendarSyncResult.PENDING->"Calendar saved — not yet visible; automatic checks finished."
                        HermesCalendarSyncResult.ERROR->"Calendar saved — snapshot refresh unavailable; visibility not confirmed."
                    }
                }
                feedback()
            }}catch(_:TimeoutCancellationException){if(current())hermes.displaySyncFeedback(fence,claim.second,"Saved — refresh budget finished; visibility not fully confirmed.")}
            catch(error:CancellationException){throw error}
            catch(_:Exception){if(current())hermes.displaySyncFeedback(fence,claim.second,"Saved — refresh unavailable; local work retained; visibility not confirmed.")}
        }
    }
    suspend fun mailSettingsApi(path:String,body:JSONObject?,fence:HermesOwnerFence):JSONObject {
        require(path in setOf("/api/v1/mail/preferences","/api/v1/mail/refresh"))
        check(hermes.isCurrent(fence)){"Workspace changed"}
        val result=JSONObject(request(path,body,ownerFence=fence))
        check(hermes.isCurrent(fence)){"Workspace changed"}
        return result
    }
    private fun operation(block:suspend ()->Unit) {
        if(mutable.value.busy)return
        mutable.value=mutable.value.copy(busy=true)
        action {
            try {
                refreshJob?.cancel()
                refreshJob?.join()
                block()
            } finally { mutable.value=mutable.value.copy(busy=false) }
        }
    }
    private fun action(block:suspend ()->Unit):Job =
        viewModelScope.launch {
            try { block() }
            catch (cancel: CancellationException) { throw cancel }
            catch (e: Exception) {
                val message = if (e is java.io.IOException) "Couldn’t connect to DCC. Please try again."
                    else e.message ?: "Connection unavailable"
                mutable.value = mutable.value.copy(notice = message)
            }
        }
    fun signIn(username:String,password:String)=operation {
        val session=JSONObject(request("/api/v1/auth/login",JSONObject().put("username",username).put("password",password)))
        mutable.value=mutable.value.copy(signedIn=true,restorePending=false,notice="Signed in")
        bindHermes(session)
        refreshAll()
    }
    private fun publishWrites(owner:String){
        if(receiptOwner!=owner)return
        val receipts=writes.values.map{entry->JSONObject(entry.toString()).apply{remove("body")}}
        runCatching{stored("workspace-receipts-$owner.enc").write(JSONArray(receipts).toString())}
        updateConnectivity()
    }
    fun discardLegacyDraft(key:String){
        viewModelScope.launch {
            withContext(Dispatchers.IO){queue.remove(key)}
            mutable.value=mutable.value.copy(legacyDrafts=withContext(Dispatchers.IO){queue.list().map(JSONObject::toString)})
        }
    }
    private fun submitWorkspaceWrite(path:String,body:JSONObject):String {
        check(mutable.value.signedIn&&connected()){ "Connect to make changes" }
        val fence=hermes.ownerFence()?:error("Sign in to make changes")
        check(receiptOwner==fence.owner)
        val kind=when(path){
            "/api/v1/planner/entity"->"planner"
            "/api/v1/calendar/changes"->"calendar"
            "/api/v1/planner/manual-tasks"->"task"
            else->error("Unsupported workspace change")
        }
        val entity=when(kind){
            "planner"->body.getJSONObject("data").getString("id")
            "calendar"->body.optString("eventId",body.getString("id"))
            else->body.getJSONObject("task").getString("id")
        }
        val key="$kind:$entity"
        check(writes.values.none{it.optString("key")==key}){"This change is already saving."}
        val id=if(kind=="calendar")body.getString("id") else UUID.randomUUID().toString()
        val entry=JSONObject().put("id",id).put("key",key).put("path",path).put("kind",kind)
            .put("started",System.currentTimeMillis()).put("body",JSONObject(body.toString()))
        writes[id]=entry
        mutable.value=mutable.value.copy(failedWrite=null,notice="Saving…")
        publishWrites(fence.owner)
        activeWrites.add(id)
        val operation=JSONObject().put("id",id).put("kind",kind).put("payload",body)
        viewModelScope.launch {
            try{
                val receipt=JSONObject(request(workspaceWritesPath,operation,ownerFence=fence))
                finishWorkspaceWrite(fence,entry,receipt)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){if(hermes.isCurrent(fence))mutable.value=mutable.value.copy(notice="Save not confirmed yet. Checking automatically.")}
            finally{activeWrites.remove(id)}
        }
        return id
    }
    private fun checkWorkspaceWrites(){
        val fence=hermes.ownerFence()?:return
        if(receiptOwner!=fence.owner)return
        writes.toList().forEach { (id,entry) ->
            if(!activeWrites.add(id))return@forEach
            viewModelScope.launch {
                try{
                    val status=JSONObject(request("$workspaceWritesPath/$id",ownerFence=fence))
                    finishWorkspaceWrite(fence,entry,status)
                }catch(e:CancellationException){throw e}
                catch(_:Exception){ /* The next connected read checks the same receipt. */ }
                finally{activeWrites.remove(id)}
            }
        }
    }
    private suspend fun finishWorkspaceWrite(fence:HermesOwnerFence,entry:JSONObject,receipt:JSONObject){
        val id=entry.getString("id")
        if(!hermes.isCurrent(fence)||receiptOwner!=fence.owner||writes[id]!==entry)return
        val status=receipt.optString("state")
        if(status=="saving"||status=="unconfirmed"){
            if(status=="unconfirmed"){
                if(!entry.optBoolean("unconfirmed")){
                    entry.put("unconfirmed",true)
                    publishWrites(fence.owner)
                }
                mutable.value=mutable.value.copy(notice="Save not confirmed yet. Checking automatically.")
            }
            return
        }
        if(status=="missing"&&System.currentTimeMillis()-entry.getLong("started")<60000)return
        if(status=="saved"){
            val dataset=entry.getString("kind")
            applyWriteReceipt(dataset,receipt)
            mutable.value=mutable.value.copy(notice="Saved")
            if(!foreground&&dependencies.registerConnectivity)notifyWorkspaceSaved(getApplication(),id)
            viewModelScope.launch {runCatching{refreshDataset(dataset,fence)}}
        }else{
            val label=when(entry.getString("kind")){"task"->"task";"calendar"->"event";else->"change"}
            mutable.value=mutable.value.copy(notice=if(receipt.optInt("code")==409)"Changed elsewhere. Review and try again." else "Couldn’t sync this $label.",failedWrite=entry.toString())
        }
        writes.remove(id)
        publishWrites(fence.owner)
    }
    private fun applyWriteReceipt(dataset:String,receipt:JSONObject){
        val snapshot=mutable.value.snapshots[dataset]?.let(::JSONObject)?:JSONObject()
        when(dataset){
            "task"->{
                val version=receipt.optInt("version")
                val saved=receipt.optJSONObject("task")?:return
                if(version<=snapshot.optInt("version"))return
                val data=snapshot.optJSONObject("data")?:JSONObject()
                val tasks=data.optJSONArray("tasks").objects().filter{it.optString("id")!=saved.optString("id")}+saved
                snapshot.put("version",version).put("data",data.put("tasks",JSONArray(tasks)))
            }
            "planner"->{
                val saved=receipt.optJSONObject("entry")?:return
                val field=when(saved.optString("kind")){"project"->"projects";"action"->"actions";"preparation"->"preparations";else->return}
                val id=saved.getJSONObject("data").getString("id")
                val current=snapshot.optJSONArray(field).objects()
                if(current.any{it.getJSONObject("data").optString("id")==id&&it.optInt("version")>=saved.optInt("version")})return
                snapshot.put(field,JSONArray(current.filter{it.getJSONObject("data").optString("id")!=id}+saved))
            }
            "calendar"->{
                val event=receipt.optJSONObject("event")
                val id=receipt.optString("previousEventId")
                val events=snapshot.optJSONArray("events").objects().filter{it.optString("id")!=id&&it.optString("id")!=event?.optString("id")}
                snapshot.put("events",JSONArray(events+listOfNotNull(event)))
            }
        }
        readGenerations[dataset]=(readGenerations[dataset]?:0L)+1
        cacheSnapshot(dataset,snapshot.toString())
    }
    private fun cacheSnapshot(name:String,raw:String):Boolean{
        if(name=="task"){
            val old=mutable.value.snapshots[name]?.let{JSONObject(it).optLong("version")}?:-1
            if(JSONObject(raw).optLong("version")<old)return false
        }
        val next=mutable.value.snapshots+(name to raw)
        mutable.value=mutable.value.copy(snapshots=next)
        runCatching{cache.write(JSONObject(next).toString())}
        return true
    }
    // Older bridges have no display-sync protocol. Catch up only when Today
    // needs tasks, including a receipt that arrived while another tab was open.
    internal suspend fun refreshLegacyTasksIfNeeded() {
        val state = hermes.state.value
        if (state.displaySyncVersion != 0) return
        val fence = hermes.ownerFence() ?: return
        val raw = state.receipt ?: return
        val receipt = withContext(Dispatchers.Default) { runCatching { JSONObject(raw) }.getOrNull() } ?: return
        if (hermes.ownerFence() != fence || hermes.state.value.receipt != raw) return
        val id = receipt.optString("key")
        if (id.isBlank() || id == legacyTaskReceipt) return
        if (receipt.optJSONArray("targets").objects().none {
            it.optString("kind") == "task" && it.optString("state") == "applied"
        }) return
        legacyTaskReceipt = id
        viewModelScope.launch {
            try { refreshDataset("task", fence) }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { /* A normal foreground refresh can still catch up. */ }
        }
    }

    internal suspend fun clearProjectTasks(plan:ProjectRemoval):String {
        check(hermes.isCurrent(plan.fence))
        val result=try {
            val response=withContext(Dispatchers.IO){
                JSONObject(request("/api/v1/planner/clear-project-tasks",plan.body(),plan.fence))
            }
            check(response.getInt("removed")==plan.tasks.size)
            "All tasks removed from ${plan.title}."
        } catch(e:IllegalStateException){
            e.message?:"Removal unconfirmed."
        } catch(e:java.io.IOException){
            "Removal unconfirmed. Review tasks before retrying."
        }
        check(hermes.isCurrent(plan.fence))
        return try{refreshDataset("planner",plan.fence);result}
        catch(e:Exception){"$result Refresh to see the latest tasks."}
    }
    private suspend fun refreshDataset(name:String,fence:HermesOwnerFence?=hermes.ownerFence(),bounded:Boolean=false){
        val path=when(name){"task"->"/api/v1/planner/manual-tasks";"mail"->"/api/v1/mail/page";else->"/api/v1/$name/snapshot"}
        val generation=(readGenerations[name]?:0L)+1
        readGenerations[name]=generation
        val raw=request(path,ownerFence=fence,boundedRead=bounded)
        if(name=="task")parseManualTaskReadback(JSONObject(raw))
        if(readGenerations[name]==generation&&(fence==null||hermes.isCurrent(fence)) && cacheSnapshot(name,if(name=="mail")mergeMail(workspaceSnapshot(mutable.value,name),JSONObject(raw)).toString() else raw)){
            if(name in morningSources && dependencies.registerConnectivity){
                getApplication<Application>().morningPrefs().edit {
                    putLong("refresh-$name",System.currentTimeMillis())
                }
            }
        }
    }
    suspend fun mutate(path:String,body:JSONObject){
        submitWorkspaceWrite(path,body)
    }
    fun saveManualTask(expected:JSONObject?,task:JSONObject):String =
        submitWorkspaceWrite("/api/v1/planner/manual-tasks",JSONObject().put("expected",expected?:JSONObject.NULL).put("task",task))

    internal fun morningOwner():String? = if(sessions.hasSession()) receiptOwner ?: readMailReadAuthority() else null

    internal suspend fun refreshMorning() {
        // A cold launch already runs restoreSession and refreshAll.
        if (mutable.value.restoring) {
            state.first { !it.restoring }
            return
        }
        state.first { !it.refreshing && !it.busy }
        if (morningOwner() == null) return
        if (!mutable.value.signedIn) {
            refresh()
            state.first { !it.busy && !it.refreshing }
            return
        }
        val fence = hermes.ownerFence() ?: return
        kotlinx.coroutines.coroutineScope {
            for (name in morningSources) launch {
                try { refreshDataset(name, fence, bounded = true) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { /* Fallback per dataset. */ }
            }
        }
    }

    internal fun widgetOwner():String? {
        if(!sessions.hasSession())return null
        return receiptOwner ?: if(mutable.value.restorePending)readMailReadAuthority() else null
    }

    internal fun widgetPendingKeys():Set<String> = writes.values.map { it.getString("key") }.toSet()

    internal suspend fun completeWidgetTask(key:String,revision:Int,owner:String,date:String):String {
        state.first { !it.refreshing && !it.restoring && !it.busy }
        check(widgetOwner()==owner&&date==java.time.LocalDate.now().toString()){ "The widget is out of date. Open DCC and try again." }
        val current=widgetTasks(mutable.value,date).firstOrNull{it.key==key&&it.revision==revision}
            ?:error("This task has changed. Check the updated list.")
        val data=JSONObject(current.data.toString()).put("completed",true)
        if(!current.project)return saveManualTask(current.data,normalizeTask(data))
        val patch=JSONObject().put("kind","action").put("version",current.revision).put("data",data)
        return submitWorkspaceWrite("/api/v1/planner/entity",patch)
    }

    internal suspend fun awaitWidgetWrite(id:String,owner:String) {
        val resolved = state.first { widgetOwner()!=owner || id !in writes }
        check(widgetOwner()==owner){ "Workspace changed. Check DCC for the result." }
        check(resolved.failedWrite?.let(::JSONObject)?.optString("id")!=id){ "Couldn’t save. Refresh DCC and try again." }
    }
    private suspend fun refreshAll()=refreshLock.withLock {
        lastRead=System.currentTimeMillis()
        updateConnectivity()
        val fence=hermes.ownerFence()
        val names=mutableListOf("task","planner","calendar")
        if(lastRead-lastMailRead>=60000) names.add("mail")
        var connectionFailed = false
        for(name in names){
            try {
                refreshDataset(name,fence)
                if (name == "mail") {
                    lastMailRead = lastRead
                    if(mutable.value.mailList!=null) readMailPage(false)
                }
            }
            catch(e:CancellationException){throw e}
            catch (_: java.io.IOException) { connectionFailed = true }
            catch(_:Exception){if(!mutable.value.signedIn)break}
        }
        if (mutable.value.signedIn) mutable.value = mutable.value.refreshConnection(connectionFailed)
        checkWorkspaceWrites()
    }
    internal suspend fun jiraRefresh(){
        val fence=hermes.ownerFence()?:return
        if(mutable.value.online&&hermes.isCurrent(fence))refreshDataset("jira",fence)
    }
    internal suspend fun jira(path:String,body:JSONObject?=null):JSONObject{
        val fence=checkNotNull(hermes.ownerFence())
        check(mutable.value.online&&mutable.value.signedIn)
        val raw=request("/api/v1/jira"+path,body,fence)
        check(hermes.isCurrent(fence))
        return withContext(Dispatchers.Default){JSONObject(raw)}
    }
    suspend fun api(path:String,body:JSONObject?=null):JSONObject {
        require(path.startsWith("/api/v1/"))
        return JSONObject(request(path,body))
    }
    private data class MailFilter(val query:String,val account:String,val important:Boolean)
    private var filter:MailFilter?=null
    private var mailGeneration=0L
    fun resetMailFilter(){
        mailGeneration++
        filter=null
        mutable.value=mutable.value.copy(mailList=null)
    }
    fun loadMoreMail(query:String?=null,account:String="all",important:Boolean=false) {
        if(query!=null){
            resetMailFilter()
            if(query.isNotEmpty()||account!="all"||important)filter=MailFilter(query,account,important)
        }
        action { readMailPage(query==null) }
    }
    private suspend fun readMailPage(append:Boolean) {
        val fence=hermes.ownerFence()?:return
        val selected=filter
        fun current()=if(selected==null)workspaceSnapshot(mutable.value,"mail")
            else mutable.value.mailList?.let(::JSONObject)?:JSONObject()
        val url=(ORIGIN+"/api/v1/mail/page").toHttpUrl().newBuilder()
        selected?.let { url.addQueryParameter("q",it.query).addQueryParameter("account",it.account)
            .addQueryParameter("important",it.important.toString()) }
        if(append){
            val cursor=current().optString("nextCursor","")
            if(cursor.isBlank())return
            url.addQueryParameter("cursor",cursor)
        }
        val before=mutable.value.confirmedMarks
        val generation=++mailGeneration
        val path=url.build().let{it.encodedPath+"?"+it.encodedQuery}
        val page=try { JSONObject(request(path,ownerFence=fence)) }
            catch(e:Exception){if(generation==mailGeneration)throw e else return}
        if(generation!=mailGeneration || !mailFenceCurrent(fence))return
        for((id,marked) in mutable.value.confirmedMarks)if(before[id]!=marked)page.markMail(id,marked)
        val merged=mergeMail(current(),page,append).toString()
        if(selected==null)cacheSnapshot("mail",merged)
        else mutable.value=mutable.value.copy(mailList=merged)
    }
    private val mailCacheLock=Mutex()
    private fun mailFenceCurrent(fence:HermesOwnerFence?)=fence!=null && mutable.value.signedIn && hermes.isCurrent(fence)
    private fun mailOwnerScopedName(kind:String,owner:String,id:String)="mail-$kind-$owner-$id.enc"
    private fun mailLegacyName(kind:String,id:String)="mail-$kind-$id.enc"
    private fun readOwnerScopedMail(kind:String,owner:String,id:String):String? = try{stored(mailOwnerScopedName(kind,owner,id)).read()}catch(_:Exception){null}
    private fun mailCacheDirectory()=dependencies.mailCacheDir?.invoke() ?: getApplication<Application>().noBackupFilesDir
    private fun hasLegacyMail(kind:String,id:String):Boolean = mailCacheDirectory().listFiles()?.any{it.name==mailLegacyName(kind,id)}==true
    internal fun mailCachedReadAuthorized(owner:String?):Boolean {
        if(owner==null || !Regex("^[a-f0-9]{64}$").matches(owner)) return false
        if(!sessions.hasSession()) return false
        val bound=hermes.ownerFence()?.owner
        if(bound!=null) return bound==owner
        // Offline recreation: previously authorized owner metadata, no fabricated live Hermes fence.
        return readMailReadAuthority()==owner
    }
    private fun staleMailFence(fence:HermesOwnerFence?):Boolean = fence!=null && !hermes.isCurrent(fence)
    private fun mailLiveFenceCurrent(fence:HermesOwnerFence?):Boolean = fence!=null && mutable.value.signedIn && hermes.isCurrent(fence)
    private data class MailCacheWrite(val fence:HermesOwnerFence,val id:String,val kind:String,val encoded:String,val utf8Bytes:Int,val maxCount:Int,val budgetBytes:Long)
    private val mailEncryptedOverheadBytes=64L
    private suspend fun commitMailCache(write:MailCacheWrite){
        if(!mailLiveFenceCurrent(write.fence)) return
        mailCacheLock.withLock{
            if(!mailLiveFenceCurrent(write.fence)) return
            val dir=mailCacheDirectory()
            val name=mailOwnerScopedName(write.kind,write.fence.owner,write.id)
            val pattern=Regex("mail-${Regex.escape(write.kind)}-${Regex.escape(write.fence.owner)}-[a-f0-9]{64}\\.enc")
            val files=dir.listFiles()?.filter{pattern.matches(it.name)}?.sortedBy{it.lastModified()}.orEmpty()
            var total=files.filter{it.name!=name}.sumOf{it.length()}
            val estimated=write.utf8Bytes.toLong()+mailEncryptedOverheadBytes
            if(estimated>write.budgetBytes){return} // oversize valid body can render without cache
            val keep=files.filter{it.name!=name}.toMutableList()
            while(keep.size>=write.maxCount-1 || total+estimated>write.budgetBytes){
                val oldest=keep.removeFirstOrNull()?:break
                if(!mailLiveFenceCurrent(write.fence)) return
                total-=oldest.length(); runCatching{oldest.delete()} // metadata prune only; no body read
            }
            if(!mailLiveFenceCurrent(write.fence)) return
            // Final record written through protected SessionStorage (encrypted + atomic per storage impl).
            // Never write plaintext JSON or rename ciphertext across filenames (AAD mismatch).
            stored(name).write(write.encoded)
            // No filename-only post-write delete: stale cleanup must not erase a newer same-owner write.
        }
    }
    private fun authorizedCacheOwner(explicitFence:HermesOwnerFence?):String? {
        if(explicitFence!=null) return if(hermes.isCurrent(explicitFence)) explicitFence.owner else null
        val bound=hermes.ownerFence()?.owner
        if(bound!=null) return bound
        if(!sessions.hasSession()) return null
        return readMailReadAuthority()
    }
    suspend fun mailBody(id:String):String=mailBody(id,hermes.ownerFence())
    internal suspend fun mailBody(id:String,ownerFence:HermesOwnerFence?):String=withContext(Dispatchers.IO){
        require(Regex("^[a-f0-9]{64}$").matches(id)){"Invalid message ID"}
        if(ownerFence!=null && !hermes.isCurrent(ownerFence)) throw IllegalStateException("Workspace changed")
        val cacheOwner=authorizedCacheOwner(ownerFence)
        if(cacheOwner!=null && mailCachedReadAuthorized(cacheOwner)){
            val cached=readOwnerScopedMail("body",cacheOwner,id)
            if(cached!=null){
                val parsed=runCatching{JSONObject(cached)}.getOrNull()
                val ok=parsed!=null && parsed.optString("owner")==cacheOwner && parsed.opt("body") is String
                if(ok && mailCachedReadAuthorized(cacheOwner) && (ownerFence==null || hermes.isCurrent(ownerFence))) {
                    return@withContext parsed!!.getString("body")
                }
            }
        }
        if(hasLegacyMail("body",id)){
            // Preserve untouched legacy bytes; do not attribute/guess owner.
            val probeOwner=cacheOwner ?: readMailReadAuthority() ?: hermes.ownerFence()?.owner
            if(probeOwner==null || !mailCachedReadAuthorized(probeOwner) || readOwnerScopedMail("body",probeOwner,id)==null)
                throw IllegalStateException("Message cache is unavailable for this account.")
        }
        val fence=ownerFence?.takeIf{mailLiveFenceCurrent(it)} ?: hermes.ownerFence()?.takeIf{mailLiveFenceCurrent(it)} ?: throw IllegalStateException("Sign in to load messages.")
        val raw=request("/api/v1/mail/message/$id",ownerFence=fence,boundedRead=true,maxBodyBytes=MAIL_MAX_WIRE_BYTES)
        if(!mailLiveFenceCurrent(fence)) throw IllegalStateException("Workspace changed")
        val body=JSONObject(raw).getString("body")
        val encoded=JSONObject().put("owner",fence.owner).put("body",body).toString()
        val utf8=encoded.toByteArray(Charsets.UTF_8).size
        if(body.toByteArray(Charsets.UTF_8).size<=MAIL_MAX_DECODED_BYTES && utf8<=MAIL_MAX_WIRE_BYTES){
            runCatching{commitMailCache(MailCacheWrite(fence,id,"body",encoded,utf8,20,1_500_000))}
        }
        body
    }
    internal data class MailHtmlResult(val html:String?,val hasHtml:Boolean)
    private fun parseMailHtmlResult(raw:String,wireCap:Int=MAIL_MAX_WIRE_BYTES):MailHtmlResult = parseMailHtmlPayload(raw,wireCap)
    internal suspend fun mailHtml(id:String,ownerFence:HermesOwnerFence?=hermes.ownerFence()):MailHtmlResult=withContext(Dispatchers.IO){
        require(Regex("^[a-f0-9]{64}$").matches(id)){"Invalid message ID"}
        if(ownerFence!=null && !hermes.isCurrent(ownerFence)) throw IllegalStateException("Workspace changed")
        val cacheOwner=authorizedCacheOwner(ownerFence)
        if(cacheOwner!=null && mailCachedReadAuthorized(cacheOwner)){
            val cached=readOwnerScopedMail("html",cacheOwner,id)
            if(cached!=null){
                val ownerOk=runCatching{JSONObject(cached).optString("owner")==cacheOwner}.getOrDefault(false)
                val parsed=if(ownerOk) runCatching{parseMailHtmlResult(cached)}.getOrNull() else null
                if(parsed!=null && mailCachedReadAuthorized(cacheOwner) && (ownerFence==null || hermes.isCurrent(ownerFence))) {
                    return@withContext parsed
                }
            }
        }
        if(hasLegacyMail("html",id)){
            val probeOwner=cacheOwner ?: readMailReadAuthority() ?: hermes.ownerFence()?.owner
            if(probeOwner==null || !mailCachedReadAuthorized(probeOwner) || readOwnerScopedMail("html",probeOwner,id)==null)
                throw IllegalStateException("Formatted message cache is unavailable for this account.")
        }
        val fence=ownerFence?.takeIf{mailLiveFenceCurrent(it)} ?: hermes.ownerFence()?.takeIf{mailLiveFenceCurrent(it)} ?: throw IllegalStateException("Sign in to load formatted messages.")
        val raw=request("/api/v1/mail/html/$id",ownerFence=fence,boundedRead=true,maxBodyBytes=MAIL_MAX_WIRE_BYTES)
        if(!mailLiveFenceCurrent(fence)) throw IllegalStateException("Workspace changed")
        val value=parseMailHtmlResult(raw)
        val encoded=JSONObject().put("owner",fence.owner).put("html",value.html?:JSONObject.NULL).put("hasHtml",value.hasHtml).toString()
        val utf8=encoded.toByteArray(Charsets.UTF_8).size
        if((value.html==null || value.html.toByteArray(Charsets.UTF_8).size<=MAIL_MAX_DECODED_BYTES) && utf8<=MAIL_MAX_WIRE_BYTES){
            runCatching{commitMailCache(MailCacheWrite(fence,id,"html",encoded,utf8,20,1_500_000))}
        }
        value
    }
    suspend fun attachment(id:String,part:String):ByteArray=withContext(Dispatchers.IO) {
        val url=ORIGIN.toHttpUrl().newBuilder().addPathSegments("api/v1/mail/attachment").addPathSegment(id).addPathSegment(part).build()
        client.newCall(Request.Builder().url(url).build()).execute().use {r->
            check(r.isSuccessful){"Attachment unavailable (HTTP ${r.code})."}
            r.body?.byteStream()?.use{readProjectMaterial(it,25*1024*1024)}?:error("Empty attachment")
        }
    }
    suspend fun saveProject(data:JSONObject,version:Int) {
            mutate("/api/v1/planner/entity",JSONObject().put("kind","project").put("version",version).put("data",data))

    }
    suspend fun projectMaterial(name:String,content:String):JSONObject = JSONObject(request("/api/v1/planner/material",JSONObject().put("name",name).put("content",content)))
    fun refresh() {
        if(mutable.value.busy || mutable.value.refreshing)return
        mutable.value=mutable.value.copy(refreshing=true)
        refreshJob=action {
            try { refreshSession() }
            finally { mutable.value=mutable.value.copy(refreshing=false) }
        }
    }
    private suspend fun refreshSession() {
        // Throttle failed session lookups too. A background DNS failure must
        // never overwrite a save warning or take up space above every tab.
        lastRead = System.currentTimeMillis()
        try {
            if (mutable.value.signedIn) {
                bindHermes(api("/api/v1/auth/session"))
                refreshAll()
            } else restoreSession()
        } catch (failure: java.io.IOException) {
            val state = mutable.value
            if (!state.signedIn && !state.restorePending) throw failure
            mutable.value = state.refreshConnection(true)
        }
    }
    fun signOut()=operation {
        resetMailFilter()
        push.clear()
        writes.clear()
        receiptOwner=null
        hermes.unbind()
        var revoked=false
        try { request("/api/v1/auth/logout",JSONObject());revoked=true }
        catch(_:java.io.IOException) { /* Local logout must still work offline. */ }
        finally {
            withContext(Dispatchers.IO){sessions.clear();clearWorkspaceCache()}
            mutable.value=WorkspaceState(notice=if(revoked)"Signed out" else "Signed out on this phone. Server revocation could not be confirmed.")
        }
    }
    fun complete(entry:JSONObject,done:Boolean) {
        action {
            val data=JSONObject(entry.getJSONObject("data").toString()).put("completed",done)
            mutate("/api/v1/planner/entity",JSONObject().put("kind","action").put("version",entry.getInt("version")).put("data",data))
        }
    }
    fun feedback(id:String,important:Boolean) {
        val fence=hermes.ownerFence()?:return
        if(id in mutable.value.marking)return
        mutable.value=mutable.value.copy(marking=mutable.value.marking+id,importanceFailure=null)
        action {
            try {
                request("/api/v1/mail/feedback",JSONObject().put("id",id).put("important",important),fence)
                if(mailFenceCurrent(fence)){
                    readGenerations["mail"]=(readGenerations["mail"]?:0)+1
                    cacheSnapshot("mail",workspaceSnapshot(mutable.value,"mail").markMail(id,important).toString())
                    val state=mutable.value
                    mutable.value=state.copy(mailList=state.mailList?.let{JSONObject(it).markMail(id,important).toString()},
                        confirmedMarks=state.confirmedMarks+(id to important))
                }
            } catch(e:CancellationException){throw e}
            catch(_:Exception){
                if(mailFenceCurrent(fence))mutable.value=mutable.value.copy(importanceFailure=id,notice="Couldn’t save importance. Please try again.")
            } finally {
                if(mailFenceCurrent(fence))mutable.value=mutable.value.copy(marking=mutable.value.marking-id)
            }
        }
    }
}
