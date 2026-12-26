import {createCipheriv,createDecipheriv,createHash,randomBytes,randomUUID,scryptSync} from 'node:crypto'
import type {FastifyInstance,FastifyRequest} from 'fastify'
import type {Pool,PoolClient} from 'pg'
import {GoogleAuth} from 'google-auth-library'
import type {AuthConfig} from './auth.js'

type Alert={event:string;device:string;category:'jira'|'test'}
type Delivery='sent'|'expired'|'retry'|'invalid'
export type Sender=(token:string,data:Alert)=>Promise<Delivery>
const hash=(s:string)=>createHash('sha256').update(s).digest('hex')
const sites=['issretail','workitsbu','meet-pebble']

export async function migratePush(pool:Pool){
 await pool.query(`CREATE TABLE IF NOT EXISTS push_devices(
   device uuid PRIMARY KEY,session_hash text NOT NULL REFERENCES app_sessions(token_hash) ON DELETE CASCADE,
   token_hash text UNIQUE NOT NULL,secret bytea NOT NULL,sites text[] NOT NULL,updated timestamptz NOT NULL DEFAULT now());
 CREATE TABLE IF NOT EXISTS push_queue(
   event uuid NOT NULL,device uuid NOT NULL REFERENCES push_devices(device) ON DELETE CASCADE,
   category text NOT NULL,site text,attempts int NOT NULL DEFAULT 0,due timestamptz NOT NULL DEFAULT now(),
   expires timestamptz NOT NULL DEFAULT now()+interval '24 hours',PRIMARY KEY(event,device));
 CREATE INDEX IF NOT EXISTS push_due ON push_queue(due)`)
}

export function firebaseSender(project:string,request=fetch,
 auth:Pick<GoogleAuth,'getAccessToken'>=new GoogleAuth({scopes:['https://www.googleapis.com/auth/firebase.messaging']})):Sender{
 if(!/^[a-z][a-z0-9-]{4,28}[a-z0-9]$/.test(project))throw Error('Invalid Firebase project')
 return async(token,data)=>{
  const access=await auth.getAccessToken()
  if(!access)throw Error('Push authentication unavailable')
  const response=await request('https://fcm.googleapis.com/v1/projects/'+project+'/messages:send',{
   method:'POST',redirect:'error',signal:AbortSignal.timeout(12000),
   headers:{Authorization:'Bearer '+access,'Content-Type':'application/json'},
   body:JSON.stringify({message:{token,data:{device:data.device,event:data.event,category:data.category},android:{priority:'high',ttl:data.category==='test'?'120s':'3600s'}}})
  })
  if(response.ok){await response.body?.cancel();return 'sent'}
  const body=await response.json().catch(()=>null) as {error?:{details?:{errorCode?:string;fieldViolations?:{field?:string}[]}[]}}|null
  if(body?.error?.details?.some(d=>d.errorCode==='UNREGISTERED'||d.fieldViolations?.some(v=>v.field==='message.token')))return 'expired'
  return response.status===400?'invalid':'retry'
 }
}

// A successful sync emits at most one generic alert per site and device.
// No ticket titles, IDs, account names or user identifiers go to Firebase.
export async function enqueueJira(c:PoolClient,site:string,previous:string[],current:string[]){
 const known=new Set(previous)
 if(!current.some(id=>!known.has(id)))return
 await c.query(`INSERT INTO push_queue(event,device,category,site)
  SELECT $1,device,'jira',$2 FROM push_devices WHERE $2=ANY(sites)`,[randomUUID(),site])
}

export function pushService(pool:Pool,auth:AuthConfig,send:Sender){
 const key=scryptSync(auth.password,'dcc-push-v1',32)
 const identity=hash(auth.username+'\0'+auth.password)
 function seal(device:string,token:string){
  const iv=randomBytes(12),cipher=createCipheriv('aes-256-gcm',key,iv)
  cipher.setAAD(Buffer.from(device))
  const body=Buffer.concat([cipher.update(token),cipher.final()])
  return Buffer.concat([iv,cipher.getAuthTag(),body])
 }
 function open(device:string,secret:Buffer){
  const decipher=createDecipheriv('aes-256-gcm',key,secret.subarray(0,12))
  decipher.setAAD(Buffer.from(device))
  decipher.setAuthTag(secret.subarray(12,28))
  return Buffer.concat([decipher.update(secret.subarray(28)),decipher.final()]).toString()
 }
 async function register(session:string,device:string,token:string,selected:string[]){
  const c=await pool.connect()
  try{
   await c.query('BEGIN')
   await c.query('SELECT pg_advisory_xact_lock(817359)')
   const digest=hash(token)
   await c.query('DELETE FROM push_devices WHERE (token_hash=$1 AND device<>$2) OR (device=$2 AND session_hash<>$3)',[digest,device,session])
   await c.query(`INSERT INTO push_devices(device,session_hash,token_hash,secret,sites) VALUES($1,$2,$3,$4,$5)
    ON CONFLICT(device) DO UPDATE SET token_hash=excluded.token_hash,secret=excluded.secret,sites=excluded.sites,updated=now()`,
    [device,session,digest,seal(device,token),selected])
   await c.query('DELETE FROM push_queue WHERE device=$1 AND NOT(site=ANY($2::text[]))',[device,selected])
   await c.query('COMMIT')
  }catch(e){await c.query('ROLLBACK');throw e}finally{c.release()}
 }
 async function tick(){
  await pool.query("DELETE FROM push_devices WHERE updated<now()-interval '60 days' OR session_hash NOT IN (SELECT token_hash FROM app_sessions WHERE expires_at>now() AND identity=$1)",[identity])
  await pool.query('DELETE FROM push_queue WHERE expires<=now() OR (attempts>=7 AND due<=now())')
  // Claim one job atomically. A crashed worker leaves a bounded retry lease.
  const job=(await pool.query(`WITH next AS (
    SELECT event,device FROM push_queue WHERE due<=now() AND attempts<7 ORDER BY due LIMIT 1 FOR UPDATE SKIP LOCKED)
   UPDATE push_queue q SET attempts=attempts+1,due=now()+interval '2 minutes'
    FROM next n,push_devices d,app_sessions s WHERE q.event=n.event AND q.device=n.device AND d.device=q.device
    AND s.token_hash=d.session_hash AND s.identity=$1 AND s.expires_at>now()
    RETURNING q.event,q.device,q.category,q.attempts,d.secret,d.token_hash`,[identity])).rows[0]
  if(!job)return false
  const {event,device,category}=job
  let result:Delivery='retry'
  try{result=await send(open(device,job.secret),{event,device,category})}catch{/* Never log provider exceptions or payloads. */}
  if(result==='expired')await pool.query('DELETE FROM push_devices WHERE device=$1 AND token_hash=$2',[device,job.token_hash])
  if(result==='retry'||result==='expired'){
   await pool.query("UPDATE push_queue SET due=now()+$3*interval '1 second' WHERE event=$1 AND device=$2",[event,device,30*2**job.attempts+Math.floor(Math.random()*20)])
  }else await pool.query('DELETE FROM push_queue WHERE event=$1 AND device=$2',[event,device])
  return true
 }
 function routes(app:FastifyInstance,owner:(r:FastifyRequest)=>string|undefined){
  app.post<{Body:{op:string;device:string;token?:string;sites?:string[];workspaceOwner:string}}>('/api/v1/push',{
   logLevel:'silent',bodyLimit:4096,config:{rateLimit:{max:20,timeWindow:'1 minute'}},
   schema:{body:{type:'object',additionalProperties:false,required:['device','op','workspaceOwner'],properties:{
    device:{type:'string',format:'uuid'},workspaceOwner:{type:'string',pattern:'^[a-f0-9]{64}$'},
    op:{enum:['register','unregister','test']},token:{type:'string',pattern:'^[A-Za-z0-9_:.~-]{20,2048}$'},
    sites:{type:'array',maxItems:3,uniqueItems:true,items:{enum:sites}}
   }}}
  },async(req,reply)=>{
   const {op,device,token,sites,workspaceOwner}=req.body
   if(!owner(req)||owner(req)!==workspaceOwner)return reply.code(409).send()
   const session=hash(req.cookies.daymark_session!)
   const id=device.toLowerCase()
   try{
    if(op==='register'){
     if(!token||!sites)return reply.code(400).send()
     await register(session,id,token,sites)
    }else if(op==='unregister'){
     await pool.query('DELETE FROM push_devices WHERE device=$1 AND session_hash=$2',[id,session])
    }else{
     const queued=await pool.query(`INSERT INTO push_queue(event,device,category,expires)
      SELECT $1,device,'test',now()+interval '2 minutes' FROM push_devices WHERE device=$2 AND session_hash=$3`,[randomUUID(),id,session])
     if(!queued.rowCount)return reply.code(409).send()
    }
    return {ok:true}
   }catch{return reply.code(503).send({error:'Push registration unavailable'})}
  })
  let running:Promise<void>|undefined,timer:ReturnType<typeof setInterval>|undefined
  async function drain(){
   for(let i=0;i<10&&await tick();i++){/* bounded batch */}
  }
  app.addHook('onReady',async()=>{
   timer=setInterval(()=>{
    if(!running)running=drain().catch(()=>{app.log.warn('Push delivery queue unavailable')}).finally(()=>{running=undefined})
   },5000)
   timer.unref()
  })
  app.addHook('preClose',async()=>{clearInterval(timer);await running})
 }
 return {routes,tick}
}
