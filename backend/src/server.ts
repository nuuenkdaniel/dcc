import {migratePush,firebaseSender} from './push.js'
import {migrateJira} from './jira.js'
import {migrateMail} from './mail.js'
import {migratePlanner,callCurator} from './planner.js'
import { buildApp } from './app.js'
import { loadConfig } from './config.js'
import {Pool} from 'pg'
import {migrate,sessionStore} from './database.js'
import {readCalendarConfig} from './caldav.js'
import {sourceHash,runSync,fetchSnapshot,type Snapshot} from './sync.js'
import {applyChange,createScopedCalendarWriter} from './calendar-write.js'
import {configuredTaskActions} from './mcp/task-actions.js'

try { process.loadEnvFile('.env') } catch (error) {
  if ((error as NodeJS.ErrnoException).code !== 'ENOENT') throw error
}
const config = loadConfig()
const pool=process.env.DATABASE_URL ? new Pool({connectionString:process.env.DATABASE_URL,connectionTimeoutMillis:5000,max:5}):null
if(pool) {await migrate(pool);await migratePlanner(pool);await migrateMail(pool);await migrateJira(pool);await migratePush(pool)}
const calendar=readCalendarConfig()
const username=process.env.DAYMARK_USERNAME,password=process.env.DAYMARK_PASSWORD,origin=process.env.APP_ORIGIN
if(origin && new URL(origin).origin!==origin) throw new Error('APP_ORIGIN must be an exact origin')
const auth=pool && username && password && origin ? {username,password,origin,store:sessionStore(pool)}:undefined
const taskActions=configuredTaskActions({enabled:config.taskActionsEnabled,pool,authConfigured:!!auth,
  ...(pool&&calendar?{guardedCalendarWriter:createScopedCalendarWriter(pool,calendar),calendarSnapshot:async()=>{
    const row=(await pool.query('SELECT snapshot,source_hash FROM calendar_sync_state WHERE id=1')).rows[0]
    if(!row||row.source_hash!==sourceHash(calendar))return {calendars:[],events:[]}
    return row.snapshot
  }}:{}),
  bridgeConfigured:!!process.env.HERMES_CURATOR_URL&&!!process.env.HERMES_CURATOR_TOKEN,
  bridge:(input,signal)=>callCurator(input,{signal,timeoutMs:114000,...(input.chatVersion===1?{waitForActionSlot:true as const}:{})})})
const workspaceCalendar=pool&&calendar?{
 write:createScopedCalendarWriter(pool,calendar).write,
 refresh:()=>runSync(pool,calendar.interval,sourceHash(calendar),()=>fetchSnapshot(calendar),true),
 snapshot:async()=>{
  const row=(await pool.query('SELECT snapshot,source_hash,error FROM calendar_sync_state WHERE id=1')).rows[0]
  return row?.source_hash===sourceHash(calendar)?{...row.snapshot as Snapshot,error:row.error as string|null}:{calendars:[],events:[]}
 }
}:undefined
const pushProject=process.env.DCC_FCM_PROJECT
const app = buildApp({...(pushProject?{pushSender:firebaseSender(pushProject)}:{}),...(workspaceCalendar?{workspaceCalendar}:{}), ...(taskActions?{taskActions}:{}), ...(pool?{plannerPool:pool}:{}), logger: { level: config.logLevel }, ...(auth?{auth}:{}), ...(pool && calendar?{calendarRefresh:()=>runSync(pool,calendar.interval,sourceHash(calendar),()=>fetchSnapshot(calendar),true,30),calendarChange:(change)=>applyChange(pool,calendar,change),calendarSnapshot:async()=>{
 const row=(await pool.query('SELECT snapshot,last_success,error,source_hash FROM calendar_sync_state WHERE id=1')).rows[0]
 if(row.source_hash!==sourceHash(calendar)) return {calendars:[],events:[],lastSuccess:null,error:'Awaiting first sync'}
 return {...row.snapshot,lastSuccess:row.last_success,error:row.error}
}}:{}) })
app.addHook('onClose',async()=>{await pool?.end()})
for (const signal of ['SIGINT', 'SIGTERM'] as const) {
  process.once(signal, () => {
    void app.close().catch(error => { app.log.error(error); process.exitCode = 1 })
  })
}
try {
  await app.listen({ host: config.host, port: config.port })
} catch (error) {
  app.log.error(error)
  process.exitCode = 1
}
