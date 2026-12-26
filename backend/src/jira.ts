import {enqueueJira} from './push.js'
import {createCipheriv,createDecipheriv,randomBytes,randomUUID,scryptSync} from 'node:crypto'
import type {FastifyInstance} from 'fastify'
import type {Pool} from 'pg'

import {sites,connection,details,JiraError,readJira,type Ticket,type Credentials} from './jira-api.js'
export {readJira}

function action(site:string,t:Ticket,projectId:string){
 return {kind:'action',version:1,data:{id:'jira-'+site+'-'+t.id,source:'jira',projectId,title:t.title,jiraKey:t.key,jiraSite:site,
  jiraStatus:t.status,notes:'',date:'',minutes:0,completed:t.category==='done',dismissed:false}}
}
export const openIds=(rows:Ticket[])=>rows.filter(t=>t.category!=='done').map(t=>t.id)
const policy={logLevel:'silent',config:{rateLimit:{max:45,timeWindow:'1 minute'}}} as const
const siteSchema={type:'string',enum:[...sites.keys()]}
const keySchema={type:'string',pattern:'^[A-Z][A-Z0-9_]{0,49}-[1-9][0-9]{0,17}$'}
function schema(properties:Record<string,unknown>,required=Object.keys(properties)){
 return {type:'object',required,additionalProperties:false,properties}
}
export async function migrateJira(pool:Pool){
  await pool.query(`CREATE TABLE IF NOT EXISTS jira_connections(
    site text PRIMARY KEY, secret text NOT NULL, synced timestamptz NOT NULL, failed boolean DEFAULT false,
    projects jsonb NOT NULL, tickets jsonb NOT NULL)`)
  await pool.query(`ALTER TABLE jira_connections
   ADD COLUMN IF NOT EXISTS issues jsonb,
   ADD COLUMN IF NOT EXISTS catalog jsonb DEFAULT '[]',
   ADD COLUMN IF NOT EXISTS writable boolean DEFAULT false,
   ADD COLUMN IF NOT EXISTS failure text,
   ADD COLUMN IF NOT EXISTS retry_at timestamptz,
   ADD COLUMN IF NOT EXISTS revision bigint DEFAULT 0,
   ADD COLUMN IF NOT EXISTS reconcile text[] DEFAULT '{}'`)
}

export async function jiraActions(pool:Pool){
  const rows=await pool.query('SELECT tickets FROM jira_connections')
  return rows.rows.flatMap(row=>row.tickets)
}

export function jiraRoutes(app:FastifyInstance,pool:Pool,password:string,read=readJira,push=false,request=fetch){
  const key=scryptSync(password,'dcc-jira-credentials-v1',32)
  function seal(credentials:Credentials){
    const iv=randomBytes(12)
    const cipher=createCipheriv('aes-256-gcm',key,iv)
    const data=Buffer.concat([cipher.update(JSON.stringify(credentials)),cipher.final()])
    return Buffer.concat([iv,cipher.getAuthTag(),data]).toString('base64')
  }
  function open(secret:string):Credentials{
    const data=Buffer.from(secret,'base64')
    const cipher=createDecipheriv('aes-256-gcm',key,data.subarray(0,12))
    cipher.setAuthTag(data.subarray(12,28))
    return JSON.parse(Buffer.concat([cipher.update(data.subarray(28)),cipher.final()]).toString())
  }
  async function account(site:string){
    const row=(await pool.query('SELECT * FROM jira_connections WHERE site=$1',[site])).rows[0]
    if(!row?.secret)throw new JiraError('gone',404)
    if(row.failure==='token')throw new JiraError('token',401)
    if(row.retry_at>Date.now())throw new JiraError('limited',429,Math.ceil((row.retry_at-Date.now())/1000))
    return row
  }
  async function failure(site:string,error:unknown,revision?:string){
    const e=error instanceof JiraError?error:new JiraError('unavailable')
    if(revision!==undefined&&['token','limited','unavailable'].includes(e.code))
     await pool.query("UPDATE jira_connections SET failed=true,failure=$2,retry_at=now()+$3*interval '1 second' WHERE site=$1 AND revision=$4",[site,e.code,e.retry,revision])
    return e
  }
  function reject(reply:import('fastify').FastifyReply,error:unknown){
    const e=error instanceof JiraError?error:new JiraError('unavailable')
    if(e.retry)reply.header('Retry-After',e.retry)
    return reply.code(e.status).send({error:e.code})
  }
  app.get('/api/v1/jira/snapshot',policy,async()=>{
   const {rows}=await pool.query("SELECT site,synced,failed,failure,writable,catalog,issues FROM jira_connections WHERE secret<>''")
   return {accounts:[...sites.keys()].map(site=>{
    const r=rows.find(x=>x.site===site)
    return {site,synced:r?.synced,failed:r?.failed,error:r?.failure,writable:r?.writable,projects:r?.catalog??[]}
   }),tickets:rows.flatMap(r=>r.issues??[])}
  })
  app.get<{Querystring:{site:string,key:string}}>('/api/v1/jira/details',{...policy,schema:{querystring:schema({site:siteSchema,key:keySchema})}},async(req,reply)=>{
   const {site,key}=req.query
   let row
   try{
    row=await account(site)
    const known=row.issues?.find((t:Ticket)=>t.key===key)
    if(!known)throw new JiraError('gone',404)
    const result=await details(await connection(site,open(row.secret),request),site,key,row.writable)
    if(result.id!==known.id)throw new JiraError('gone',404)
    return result
   }catch(error){return reject(reply,await failure(site,error,row?.revision))}
  })
  const busy=new Set<string>()
  async function sync(site:string,credentials?:Credentials){
    if(busy.has(site)) throw new JiraError("busy",409)
    busy.add(site)
    let revision
    try{
      const old=(await pool.query('SELECT * FROM jira_connections WHERE site=$1',[site])).rows[0]
      if(!credentials){await account(site);revision=old.revision}
      const result=await read(site,credentials??open(old.secret),request,old?.reconcile??[])
      const projects:Record<string,string>=old?.projects??{}
      const client=await pool.connect()
      try{
        await client.query('BEGIN')
        await client.query('SELECT pg_advisory_xact_lock(817340)')
        {
          const latest=(await client.query('SELECT * FROM jira_connections WHERE site=$1 FOR UPDATE',[site])).rows[0]
          if(latest?.revision!==old?.revision||latest?.secret!==old?.secret||latest?.synced?.getTime()!==old?.synced?.getTime())throw Error('Concurrent sync')
        }
        for(const project of result.projects){
          if(projects[project.id]) continue
          const id=randomUUID()
          projects[project.id]=id
          const data={id,title:project.name.slice(0,240),category:site==='issretail'?'work':'personal',description:'',deadline:'',importance:2,remainingMinutes:0,progress:'',status:'active',kind:'project',jiraSite:site,jiraKey:project.key}
          await client.query("INSERT INTO planner_entities(id,kind,data) VALUES($1,'project',$2)",[id,data])
        }
        const tickets=result.tickets.map(t=>action(site,t,projects[t.project.id]!))
        await client.query(`INSERT INTO jira_connections(site,secret,synced,projects,tickets,issues,catalog) VALUES($1,$2,now(),$3,$4,$5,$6)
          ON CONFLICT(site) DO UPDATE SET secret=excluded.secret,synced=now(),failed=false,failure=NULL,retry_at=NULL,
          projects=excluded.projects,tickets=excluded.tickets,issues=excluded.issues,catalog=excluded.catalog,
          revision=jira_connections.revision+1,reconcile='{}'`,
          [site,credentials?seal(credentials):old.secret,projects,JSON.stringify(tickets),JSON.stringify(result.tickets),JSON.stringify(result.projects)])
        if(push&&!credentials&&old?.issues)await enqueueJira(client,site,openIds(old.issues),openIds(result.tickets))
        await client.query('COMMIT')
        return true
      }catch(error){await client.query('ROLLBACK');throw error}
      finally{client.release()}
    }catch(error){
      if(!credentials&&revision!==undefined)await pool.query('UPDATE jira_connections SET failed=true WHERE site=$1 AND revision=$2',[site,revision])
      throw await failure(site,error,revision)
    }finally{busy.delete(site)}
  }
  const timer=setInterval(async()=>{
    try{
      const connected=await pool.query("SELECT site FROM jira_connections WHERE secret<>'' AND failure IS DISTINCT FROM 'token' AND (retry_at IS NULL OR retry_at<=now())")
      for(const row of connected.rows) await sync(row.site).catch(()=>{})
    }catch{app.log.warn('Jira sync unavailable')}
  },300000)
  timer.unref()
  app.addHook('onClose',async()=>{clearInterval(timer)})
  app.get('/api/v1/jira',policy,async()=>{
    const rows=await pool.query('SELECT site,synced,failed,writable,failure,jsonb_array_length(tickets) AS count FROM jira_connections WHERE length(secret)>0')
    return [...sites.keys()].map(site=>({site,...rows.rows.find(row=>row.site===site)}))
  })
  app.post<{Body:{site:string,email?:string,token?:string,disconnect?:boolean}}>('/api/v1/jira',{...policy,schema:{body:schema({site:siteSchema,email:{type:'string',maxLength:320},token:{type:'string',maxLength:4096},disconnect:{type:'boolean'}},['site'])}},async(req,reply)=>{
    const {site,email,token,disconnect}=req.body??{}
    if(!sites.has(site)) return reply.code(400).send()
    if(disconnect===true){
      if(busy.has(site)) return reply.code(409).send()
      busy.add(site)
      try{
       await pool.query(push?`WITH disconnected AS (UPDATE jira_connections SET secret='',tickets='[]',issues=NULL,catalog='[]',writable=false,reconcile='{}',revision=revision+1 WHERE site=$1 RETURNING site)
         DELETE FROM push_queue WHERE site IN (SELECT site FROM disconnected)`:"UPDATE jira_connections SET secret='',tickets='[]',issues=NULL,catalog='[]',writable=false,reconcile='{}',revision=revision+1 WHERE site=$1",[site])
      }
      finally{busy.delete(site)}
      return {ok:true}
    }
    if(email!==undefined||token!==undefined){
      if(typeof email!=='string'||!email.includes('@')||email.includes(':')||typeof token!=='string'||!token.trim()) return reply.code(400).send()
    }
    try{await sync(site,email&&token?{email,token}:undefined)}catch(error){return reject(reply,error)}
    return {ok:true}
  })
}
