import {enqueueJira} from './push.js'
import {createCipheriv,createDecipheriv,randomBytes,randomUUID,scryptSync} from 'node:crypto'
import type {FastifyInstance} from 'fastify'
import type {Pool} from 'pg'

const sites = new Map([['issretail',''],['workitsbu','KAN'],['meet-pebble','PEB']])
type Project = {id:string,key:string,name:string}
type Ticket = {id:string,key:string,title:string,project:Project}
type Credentials = {email:string,token:string}

export async function readJira(site:string,credentials:Credentials,request=fetch) {
  const key=sites.get(site)
  if(key===undefined) throw Error('Unknown site')
  const origin='https://'+site+'.atlassian.net'
  const signal=AbortSignal.timeout(25000)
  const tenant=await request(origin+'/_edge/tenant_info',{redirect:'error',signal})
  if(!tenant.ok) throw Error('Site unavailable')
  const {cloudId}=await tenant.json() as {cloudId:string}
  if(!/^[a-f0-9-]{36}$/i.test(cloudId)) throw Error('Invalid cloud ID')
  const headers={Authorization:'Basic '+Buffer.from(credentials.email+':'+credentials.token).toString('base64')}
  async function get(path:string){
    const response=await request('https://api.atlassian.com/ex/jira/'+cloudId+'/rest/api/3/'+path,{headers,redirect:'error',signal})
    if(!response.ok) throw Error('Jira unavailable')
    return await response.json() as any
  }
  const projects=new Map<string,Project>()
  function project(value:Project){
    if(!value?.id||!value.name||!value.key||(key&&value.key!==key)) throw Error('Unexpected project')
    const item={id:value.id,key:value.key,name:value.name}
    projects.set(item.id,item)
    return item
  }
  if(key) project(await get('project/'+key))
  const tickets=new Map<string,Ticket>()
  const params=new URLSearchParams({jql:'assignee = currentUser() AND statusCategory != Done'+(key?' AND project = '+key:'')+' ORDER BY key ASC',fields:'summary,project',maxResults:'100'})
  const seen=new Set<string>()
  while(true){
    const page=await get('search/jql?'+params)
    if(!Array.isArray(page.issues)) throw Error('Invalid page')
    for(const issue of page.issues){
      if(!issue.id||!issue.key||!issue.fields?.summary) throw Error('Invalid ticket')
      tickets.set(issue.id,{id:issue.id,key:issue.key,title:issue.fields.summary,project:project(issue.fields.project)})
    }
    if(page.isLast===true) break
    if(!page.nextPageToken||seen.has(page.nextPageToken)) throw Error('Incomplete search')
    seen.add(page.nextPageToken)
    params.set('nextPageToken',page.nextPageToken)
  }
  return {projects:[...projects.values()],tickets:[...tickets.values()]}
}

export async function migrateJira(pool:Pool){
  await pool.query(`CREATE TABLE IF NOT EXISTS jira_connections(
    site text PRIMARY KEY, secret text NOT NULL, synced timestamptz NOT NULL, failed boolean DEFAULT false,
    projects jsonb NOT NULL, tickets jsonb NOT NULL)`)
}

export async function jiraActions(pool:Pool){
  const rows=await pool.query('SELECT tickets FROM jira_connections')
  return rows.rows.flatMap(row=>row.tickets)
}

export function jiraRoutes(app:FastifyInstance,pool:Pool,password:string,read=readJira,push=false){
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
  const busy=new Set<string>()
  async function sync(site:string,credentials?:Credentials){
    if(busy.has(site)) return false
    busy.add(site)
    try{
      const old=(await pool.query('SELECT * FROM jira_connections WHERE site=$1',[site])).rows[0]
      if(!credentials&&!old?.secret) return false
      const result=await read(site,credentials??open(old.secret))
      const projects:Record<string,string>=old?.projects??{}
      const client=await pool.connect()
      try{
        await client.query('BEGIN')
        await client.query('SELECT pg_advisory_xact_lock(817340)')
        if(push){
          const latest=(await client.query('SELECT secret,synced FROM jira_connections WHERE site=$1 FOR UPDATE',[site])).rows[0]
          if(latest?.secret!==old?.secret||latest?.synced?.getTime()!==old?.synced?.getTime())throw Error('Concurrent sync')
        }
        for(const project of result.projects){
          if(projects[project.id]) continue
          const id=randomUUID()
          projects[project.id]=id
          const data={id,title:project.name.slice(0,240),category:site==='issretail'?'work':'personal',description:'',deadline:'',importance:2,remainingMinutes:0,progress:'',status:'active',kind:'project',jiraSite:site,jiraKey:project.key}
          await client.query("INSERT INTO planner_entities(id,kind,data) VALUES($1,'project',$2)",[id,data])
        }
        const tickets=result.tickets.map(ticket=>({kind:'action',version:1,data:{
          id:'jira-'+site+'-'+ticket.id,source:'jira',projectId:projects[ticket.project.id],title:ticket.title,
          jiraKey:ticket.key,jiraSite:site,notes:'',date:'',minutes:0,completed:false,dismissed:false
        }}))
        await client.query(`INSERT INTO jira_connections(site,secret,synced,projects,tickets) VALUES($1,$2,now(),$3,$4)
          ON CONFLICT(site) DO UPDATE SET secret=excluded.secret,synced=now(),failed=false,projects=excluded.projects,tickets=excluded.tickets`,
          [site,credentials?seal(credentials):old.secret,projects,JSON.stringify(tickets)])
        if(push&&!credentials&&old?.secret){
          await enqueueJira(client,site,old.tickets.map((t:{data:{id:string}})=>t.data.id),tickets.map(t=>t.data.id))
        }
        await client.query('COMMIT')
        return true
      }catch(error){await client.query('ROLLBACK');throw error}
      finally{client.release()}
    }catch{
      if(!credentials) await pool.query('UPDATE jira_connections SET failed=true WHERE site=$1',[site])
      return false
    }finally{busy.delete(site)}
  }
  const timer=setInterval(async()=>{
    try{
      const connected=await pool.query("SELECT site FROM jira_connections WHERE secret<>''")
      for(const row of connected.rows) await sync(row.site)
    }catch{app.log.warn('Jira sync unavailable')}
  },300000)
  timer.unref()
  app.addHook('onClose',async()=>{clearInterval(timer)})
  app.get('/api/v1/jira',async()=>{
    const rows=await pool.query('SELECT site,synced,failed,jsonb_array_length(tickets) AS count FROM jira_connections WHERE length(secret)>0')
    return [...sites.keys()].map(site=>({site,...rows.rows.find(row=>row.site===site)}))
  })
  app.post<{Body:{site:string,email?:string,token?:string,disconnect?:boolean}}>('/api/v1/jira',async(req,reply)=>{
    const {site,email,token,disconnect}=req.body??{}
    if(!sites.has(site)) return reply.code(400).send()
    if(disconnect===true){
      if(busy.has(site)) return reply.code(409).send()
      busy.add(site)
      try{
       await pool.query(push?`WITH disconnected AS (UPDATE jira_connections SET secret='',tickets='[]' WHERE site=$1 RETURNING site)
         DELETE FROM push_queue WHERE site IN (SELECT site FROM disconnected)`:"UPDATE jira_connections SET secret='',tickets='[]' WHERE site=$1",[site])
      }
      finally{busy.delete(site)}
      return {ok:true}
    }
    if(email!==undefined||token!==undefined){
      if(typeof email!=='string'||!email.includes('@')||email.includes(':')||typeof token!=='string'||!token.trim()) return reply.code(400).send()
    }
    if(!await sync(site,email&&token?{email,token}:undefined)) return reply.code(502).send({error:'Check Jira access and try again.'})
    return {ok:true}
  })
}
