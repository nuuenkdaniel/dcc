import {test} from 'node:test'
import assert from 'node:assert/strict'
import {readJira} from '../src/jira.js'

const account={email:'test@example.org',token:'synthetic'}
for(const [site,key] of [['workitsbu','KAN'],['meet-pebble','PEB'],['issretail','ISS']] as const){
 test(site+' limits Jira reads to assigned open tickets and consumes all pages',async()=>{
  const project={id:'123',name:'Synthetic',key}
  let pages=0
  const result=await readJira(site,account,async(input,options)=>{
   const url=new URL(String(input))
   assert.equal(options?.redirect,'error')
   if(url.hostname===site+'.atlassian.net'){
    assert.equal(options?.headers,undefined)
    return Response.json({cloudId:'12345678-1234-1234-1234-123456789012'})
   }
   assert.equal(url.hostname,'api.atlassian.com')
   if(url.pathname.endsWith('/project/'+key))return Response.json(project)
   const jql=url.searchParams.get('jql')!
   assert.match(jql,/assignee = currentUser\(\) AND statusCategory != Done/)
   assert.equal(jql.includes('project = '+key),site!=='issretail')
   assert.equal(url.searchParams.get('nextPageToken'),pages?'next':null)
   pages++
   return Response.json({issues:[{id:'1',key:key+'-1',fields:{summary:'Example',project}}],isLast:pages===2,nextPageToken:'next'})
  })
  assert.equal(pages,2)
  assert.deepEqual(result.projects,[project])
  assert.equal(result.tickets.length,1)
 })
}
test('reject arbitrary Jira hosts before making a request',async()=>{
 await assert.rejects(readJira('other',account,async()=>{throw Error('unexpected request')}),/Unknown site/)
})

import Fastify from 'fastify'
import {jiraRoutes} from '../src/jira.js'
import type {Pool} from 'pg'

test('repeated sync preserves project names, categories and the last complete ticket list on failure',async()=>{
 const app=Fastify()
 const connections=new Map()
 const projects=new Map()
 const pool={
  connect:async()=>pool,
  release:()=>{},
  async query(sql:string,values:any[]=[]){
   const [site,secret,mapping,tickets]=values
   if(sql.startsWith('SELECT *'))return {rows:[connections.get(site)]}
   if(sql.startsWith('INSERT INTO planner_entities'))projects.set(site,secret)
   if(sql.startsWith('INSERT INTO jira_connections'))connections.set(site,{secret,projects:mapping,tickets:JSON.parse(tickets)})
   return {rows:[]}
  }
 }
 let offline=false
 jiraRoutes(app,pool as unknown as Pool,'test password',async(site,credentials)=>{
  assert.deepEqual(credentials,account)
  if(offline)throw Error()
  const project={id:'1',key:'TEST',name:site}
  return {projects:[project],tickets:[{project,id:'2',key:'TEST-2',title:'Test'}]}
 })
 const post=(site:string,fields={})=>app.inject({method:'POST',url:'/api/v1/jira',payload:{site,...fields}})
 try{
  for(const site of ['issretail','workitsbu','meet-pebble']){
   assert.equal((await post(site,account)).statusCode,200)
   const connection=connections.get(site)
   const project=projects.get(connection.tickets[0].data.projectId)
   assert.equal(project.category,site==='issretail'?'work':'personal')
   project.title='Renamed'
   project.category='school'
   assert.equal((await post(site)).statusCode,200)
   assert.equal(projects.get(connections.get(site).tickets[0].data.projectId).title,'Renamed')
   assert.equal(project.category,'school')
  }
  assert.equal(projects.size,3)
  offline=true
  assert.equal((await post('issretail')).statusCode,502)
  assert.equal(connections.get('issretail').tickets.length,1)
 }finally{await app.close()}
})
