import {test} from 'node:test'
import assert from 'node:assert/strict'
import {randomUUID} from 'node:crypto'
import {Pool} from 'pg'
import Fastify from 'fastify'
import {registerAuth} from '../src/auth.js'
import {migrate,sessionStore} from '../src/database.js'
import {jiraRoutes,migrateJira} from '../src/jira.js'
import {migratePlanner} from '../src/planner.js'
import {migratePush,pushService} from '../src/push.js'

const url=process.env.DCC_WORKSPACE_TEST_DB
test('FCM workspace isolation, Jira baselines, retries, rotation and invalidation',{skip:!url},async()=>{
 const schema='push_'+randomUUID().replaceAll('-','')
 const db=new Pool({connectionString:url})
 await db.query('CREATE SCHEMA '+schema)
 const pool=new Pool({connectionString:url,options:'-c search_path='+schema})
 const app=Fastify()
 try{
  await migrate(pool);await migratePlanner(pool);await migrateJira(pool);await migrateJira(pool);await migratePush(pool)
  const origin='https://test.invalid'
  const auth={username:'demo',password:'test',origin,store:sessionStore(pool)}
  const owner=registerAuth(app,auth)
  let result:'sent'|'retry'|'expired'='sent'
  const sent:{event:string;device:string;category:string}[]=[]
  const push=pushService(pool,auth,async(token,data)=>{
   assert.ok(token.startsWith('synthetic-token-'))
   sent.push(data);return result
  })
  let ids=['1','2'],failed=false
  app.register(async scope=>{
   push.routes(scope,owner)
   jiraRoutes(scope,pool,auth.password,async site=>{
    if(failed)throw Error('no connection')
    const project={id:'100',key:'J',name:site}
    return {projects:[project],tickets:ids.map(id=>({id,key:'J-'+id,title:'Private title',project}))}
   },true,async url=>String(url).endsWith('tenant_info')?Response.json({cloudId:'12345678-1234-1234-1234-123456789012'}):String(url).endsWith('myself')?Response.json({accountId:'test'}):new Response(null,{status:403}))
  })
  const post=(path:string,payload:Record<string,unknown>,cookie='')=>app.inject({method:'POST',url:'/api/v1/'+path,headers:{origin,cookie},payload})
  const login=()=>post('auth/login',{username:auth.username,password:auth.password})
  const one=await login(),two=await login()
  const cookie=(r:typeof one)=>r.cookies[0]!.name+'='+r.cookies[0]!.value
  const device=randomUUID(),other=randomUUID(),workspaceOwner=one.json().workspaceOwner
  const reg={op:'register',workspaceOwner,device,sites:['issretail'],token:'synthetic-token-'+device}
  assert.equal((await post('push',reg)).statusCode,401)
  assert.equal((await post('push',{...reg,workspaceOwner:'0'.repeat(64)},cookie(one))).statusCode,409)
  const api=(args:Record<string,unknown>)=>post('push',{workspaceOwner,device,...args},cookie(one))
  assert.equal((await api(reg)).statusCode,200)
  assert.equal((await post('push',{...reg,device:other,token:'synthetic-token-'+other,sites:['workitsbu']},cookie(two))).statusCode,200)
  assert.equal((await api({op:'test',device:other})).statusCode,409)
  assert.equal((await api({op:'test'})).statusCode,200)
  await push.tick()
  assert.equal(sent.pop()?.category,'test')
  const sync=(site='issretail',connect=false)=>post('jira',{site,...(connect?{email:'a@example.org',token:'synthetic'}:{})},cookie(one))
  for(const site of ['issretail','workitsbu'])assert.equal((await sync(site,true)).statusCode,200)
  assert.equal(await push.tick(),false)
  failed=true;assert.equal((await sync()).statusCode,502)
  failed=false;assert.equal((await sync()).statusCode,200)
  assert.equal(await push.tick(),false)
  ids=['1','2','3','4']
  await sync();await sync()
  result='retry';await push.tick()
  assert.equal(sent.length,1)
  assert.deepEqual(Object.keys(sent[0]!).sort(),['category','device','event'])
  assert.equal(sent[0]!.device,device)
  assert.equal(await push.tick(),false)
  await pool.query('UPDATE push_queue SET due=now()')
  result='sent';await push.tick()
  assert.deepEqual(sent[1],sent[0])
  assert.equal(await push.tick(),false)
  await sync('workitsbu')
  result='expired';await push.tick()
  assert.equal(sent.at(-1)?.device,other)
  assert.equal((await pool.query('SELECT device FROM push_devices')).rowCount,1)
  assert.equal((await api({...reg,token:'synthetic-token-rotated'})).statusCode,200)
  assert.equal((await api({op:'unregister'})).statusCode,200)
  assert.equal((await api({op:'test'})).statusCode,409)
  await api(reg)
  await api({op:'test'})
  await post('auth/logout',{},cookie(one))
  assert.equal(await push.tick(),false)
  assert.equal((await pool.query('SELECT device FROM push_devices')).rowCount,0)
 }finally{
  await app.close();await pool.end()
  await db.query('DROP SCHEMA '+schema+' CASCADE');await db.end()
 }
})
