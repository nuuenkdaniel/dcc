import {test,expect} from './authenticated'
import sample from './jira-sample.json' with {type:'json'}

const sites=['issretail','workitsbu','meet-pebble']
const projects=['ISS','KAN','PEB'].map((key,i)=>({key,id:String(i+1),name:key}))
const day=(s?:string)=>s?new Date(s+' '+(s.startsWith('Jan')?'2027':'2026')+' 12:00 UTC').toISOString().slice(0,10):''
const moves=['To do','In progress','Code review','Done'].map((status,i)=>({id:String(i+1),statusId:String(i+1),status,category:['new','indeterminate','indeterminate','done'][i],fields:i===3?[{id:'resolution',options:['Done','Won’t do','Duplicate','Cannot reproduce'].map(name=>({id:name,name}))}]:[]}))
const sampleTickets=()=>sample.map((v,i)=>{
 const n=projects.findIndex(p=>p.key===v.p)
 const status=moves.find(m=>m.status===v.s)??moves[0]
 return {site:sites[n],project:projects[n],id:String(i+1),key:v.k,title:v.t,type:v.type,priority:v.pr,due:day(v.due),finished:day(v.fin),updated:v.upd==='2 h ago'?'2026-12-26T10:00:00Z':day(v.upd==='Yesterday'?'Dec 25':v.upd),description:v.d,status:v.s,statusId:status.statusId,category:status.category,moves:moves.filter(m=>m!==status),comments:v.k==='ISS-214'?[{id:'1',author:'Sam Ortiz',created:day('Dec 25'),text:'Finance confirmed: always use the saved tax.'},{id:'2',author:'You',created:day('Dec 23'),text:'Reproduced with a two-item refund.'}]:[]}
})
test.use({viewport:{width:1440,height:1220},deviceScaleFactor:2,reducedMotion:'reduce',timezoneId:'UTC'})
test.beforeEach(async({page})=>{
 const tickets=sampleTickets()
 const accounts=sites.map((site,i)=>({site,writable:true,synced:'2026-12-26T11:58:00Z',projects:[projects[i]]}))
 await page.clock.setFixedTime(new Date('2026-12-26T12:00:00Z'))
 await page.route('**/api/v1/hermes/action-capabilities',r=>r.fulfill({json:{workspaceOwner:'a'.repeat(64),conversation:true,conversationChatVersion:1,conversationReplyVersion:1}}))
 await page.route('**/api/v1/jira**',r=>{
  const url=new URL(r.request().url())
  const item=tickets.find(t=>t.key===url.searchParams.get('key'))
  return r.fulfill({json:item??{accounts,tickets}})
 })
 await page.goto('/tickets')
 await expect(page.getByText('8 open, assigned to you')).toBeVisible()
})
test('groups, project filter, search and ticket details',async({page})=>{
 await page.locator('.jtitle').filter({hasText:'Refund receipts'}).first().click()
 await expect(page.getByText('Sam Ortiz')).toBeVisible()
 await page.getByRole('button',{name:/KAN.*workitsbu/}).click()
 await page.getByLabel('Find a ticket').fill('15')
 await expect(page.locator('.jrow')).toHaveCount(1)
 await page.getByLabel('Find a ticket').fill('ISS')
 await page.getByText('Show all tickets').click()
 await expect(page.locator('.jrow')).toHaveCount(11)
 await page.setViewportSize({width:390,height:844})
 expect(await page.evaluate(()=>document.documentElement.scrollWidth)).toBe(390)
})
