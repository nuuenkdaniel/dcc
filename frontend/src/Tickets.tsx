import {useEffect,useRef,useState} from 'react'
import {AccessibleDialog} from './AccessibleDialog'
import {protectedFetch} from './auth'
import {useWorkspaceSession} from './workspaceSession'
import './tickets.css'

export type Project={id:string,key:string,name:string}
export type Account={site:string,writable?:boolean,projects:Project[],synced?:string,failed?:boolean,error?:string}
export type Field={id:string,name:string,kind:string,required:boolean,options:{id:string,name:string}[],initial?:string}
export type Move={id:string,status:string,statusId:string,category:string,fields:Field[]}
export type Ticket={site:string,key:string,id:string,title:string,project:Project,status:string,statusId:string,category:string,due?:string,finished?:string,updated?:string,priority?:string,type?:string,description?:string,comments?:{id:string,author:string,text:string,created:string}[],older?:boolean,moves?:Move[]}
type Snapshot={accounts:Account[],tickets:Ticket[]}
export const uid=(t:Ticket)=>t.site+':'+t.key
const groupNames={indeterminate:'In progress',new:'To do',done:'Done'}
export function Icon({name,size=18}:{name:string,size?:number}){
 return <i aria-hidden style={{width:size,height:size,display:'inline-block',flexShrink:0,background:'currentColor',mask:'url(/tickets/'+name+'.svg) center/contain no-repeat'}}/>
}
export async function jira<T>(path:string,body?:object,signal?:AbortSignal):Promise<T>{
 if(!navigator.onLine)throw Error('Offline')
 const r=await protectedFetch('/api/v1/jira'+path,{signal,...(body?{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}:{})})
 const data=await r.json()
 if(!r.ok)throw Object.assign(Error(data.error),data)
 return data
}
export const detail=(t:Ticket)=>jira<Ticket>('/details?'+new URLSearchParams({site:t.site,key:t.key}))
const date=(d:string)=>new Date(d.length===10?d+'T12:00':d)
const short=(d:string)=>date(d).toLocaleDateString('en-US',{month:'short',day:'numeric'})
function days(d:string){
 const a=date(d),b=new Date()
 return Math.round((a.setHours(0,0,0,0)-b.setHours(0,0,0,0))/86400000)
}
export function ago(d:string){
 const n=Math.max(0,Math.floor((Date.now()-date(d).getTime())/60000))
 return n<1?'just now':n<60?n+' min ago':n<1440?Math.floor(n/60)+' h ago':short(d)
}
export function due(t:Ticket){
 if(t.category==='done')return t.finished?'Finished '+short(t.finished):''
 if(!t.due)return 'No due date'
 return (days(t.due)<0?'Overdue, ':'Due ')+short(t.due)
}
export function sorted(rows:Ticket[]){
 return [...rows].sort((a,b)=>a.category==='done'?(b.finished??'').localeCompare(a.finished??''):
 (a.due||'z').localeCompare(b.due||'z')||(b.updated??'').localeCompare(a.updated??''))
}
const tone=(t:Ticket)=>t.due&&t.category!=='done'?(days(t.due)<0?'late':days(t.due)<=2?'soon':''):''
export function Choices({t,pick}:{t:Ticket,pick?:(m:Move)=>void}){
 const choices=[{...t,fields:[]},...(t.moves??[]).filter(m=>m.statusId!==t.statusId)].sort((a,b)=>['new','indeterminate','done'].indexOf(a.category)-['new','indeterminate','done'].indexOf(b.category))
 return <div className="jchoices">{choices.map(m=><button key={m.statusId+'-'+m.id} disabled={!pick||m.statusId===t.statusId} className={m.statusId===t.statusId?'current':''} onClick={()=>pick?.(m)}><i className={'mark '+m.category}/>{m.status}{m.statusId===t.statusId&&<Icon name="check"/>}</button>)}</div>
}
function Facts({t}:{t:Ticket}){
 return <><dl>{[['Due',t.due&&short(t.due)],['Priority',t.priority],['Type',t.type],['Updated',t.updated&&ago(t.updated)]].map(([label,v])=>v&&<div key={label}><dt>{label}</dt><dd className={label==='Due'?tone(t):''}>{v}</dd></div>)}</dl>
 {t.description&&<p className="description">{t.description}</p>}</>
}
const blank:Snapshot={accounts:[],tickets:[]}
export function Tickets({accounts}:{accounts:()=>void}){
 const session=useWorkspaceSession(),cache=session?.owner?'dcc.confirmed.jira.'+session.owner:''
 const [snapshot,set]=useState<Snapshot>(()=>{try{return cache&&JSON.parse(localStorage.getItem(cache)??'null')||blank}catch{return blank}})
 const [query,search]=useState(''),[filter,select]=useState(''),[selected,open]=useState(new URLSearchParams(location.search).get('ticket')??'')
 const [hidden,hide]=useState(localStorage.getItem('jira.hide')==='true'),[offline,off]=useState(!navigator.onLine||!!session?.offline)
 const [info,show]=useState<Ticket>(),[checking,check]=useState(false),[wide,resize]=useState(innerWidth>=1100)
 const generation=useRef(0)
 const {tickets,accounts:sites}=snapshot
 const linked=sites.filter(s=>s.synced)
 async function refresh(sync=false){
  if(session?.offline||!navigator.onLine)return
  const n=++generation.current
  if(sync)check(true)
  try{
   if(sync)await Promise.allSettled(linked.map(s=>jira('',{site:s.site})))
   const data=await jira<Snapshot>('/snapshot',undefined,session?.signal)
   if(n!==generation.current||session?.signal.aborted||!Array.isArray(data.tickets))return
   set(data);off(false)
   if(cache)localStorage.setItem(cache,JSON.stringify(data))
  }catch{if(n===generation.current)off(true)}finally{if(n===generation.current)check(false)}
 }
 useEffect(()=>{
  const online=()=>void refresh(),lost=()=>off(true),size=()=>resize(innerWidth>=1100)
  online();window.addEventListener('online',online);window.addEventListener('offline',lost);window.addEventListener('resize',size)
  return ()=>{generation.current++;window.removeEventListener('online',online);window.removeEventListener('offline',lost);window.removeEventListener('resize',size)}
 },[])
 const project=(t:Ticket)=>t.site+':'+t.project.id
 const filters=['',...new Set(linked.flatMap(s=>s.projects.map(p=>s.site+':'+p.id)).filter(id=>tickets.some(t=>project(t)===id)))]
 const visible=tickets.filter(t=>(!filter||project(t)===filter)&&(t.title+' '+t.key).toLowerCase().includes(query.trim().toLowerCase()))
 const current=visible.find(t=>uid(t)===selected)??(wide?visible[0]:undefined)
 useEffect(()=>{
  let active=true
  if(current&&!offline)detail(current).then(data=>{if(active&&data.key)show(data)}).catch(()=>{if(active)show(undefined)})
  return ()=>{active=false}
 },[current,offline])
 const t=current&&info&&uid(info)===uid(current)?info:current
 const oldest=linked.filter(s=>!s.failed).map(s=>s.synced!).sort()[0]
 const syncText=checking?'Checking Jira…':(offline?'Offline · last synced ':'Synced ')+(oldest?ago(oldest):'—')
 const panel=t&&<aside className="jpanel" aria-label="Selected ticket">
 <div className="between secondary">{t.key} · {t.site}<a href={'https://'+t.site+'.atlassian.net/browse/'+t.key} target="_blank" rel="noreferrer">Open in Jira <Icon name="next" size={14}/></a></div>
 <h2>{t.title}</h2><div><div className="jlabel">Status</div><Choices t={t}/></div>
 <Facts t={t}/>
 <section className="comments"><b>Comments</b>
 {t.comments?.map(c=><div key={c.id}><div className="secondary"><strong>{c.author}</strong> · {days(c.created)===-1?'Yesterday':short(c.created)}</div><p>{c.text}</p></div>)}
 {t.older&&'Older comments are in Jira'}</section></aside>
 return <section className="jira">
 <header className="between"><div><h1>Tickets</h1><p>{tickets.filter(t=>t.category!=='done').length} open, assigned to you</p></div>
 <div className="jtools"><button className="secondary" disabled={offline||checking} onClick={()=>refresh(true)}><Icon name="refresh"/>{syncText}</button></div></header>
 {linked.some(s=>s.failed)&&<div className="jbanner">{linked.filter(s=>s.failed).map(s=>s.site+(s.error==='token'?' needs a new token.':' is temporarily unavailable.')).join(' ')}<button onClick={accounts}>Fix</button></div>}
 {!linked.length?<div>Connect Jira to see your tickets here.<button onClick={accounts}>Connect Jira</button></div>:<>
 <div className="jfilters">{filters.map(id=>{
 const rows=tickets.filter(t=>!id||project(t)===id),done=rows.filter(t=>t.category==='done').length
 return <button key={id} aria-pressed={filter===id} onClick={()=>select(id)}>
 <span className="between"><b>{id?rows[0].project.key:'All projects'}</b><small>{id?rows[0].site:linked.length+' Jira site'+(linked.length===1?'':'s')}</small></span>
 <span className="segments">{['done','indeterminate','new'].map(k=>{const n=rows.filter(t=>t.category===k).length;return n>0&&<i key={k} className={k} style={{flex:n}}/>})}</span>
 <span className="between">{rows.length-done} open<span className="secondary">{done} of {rows.length} done</span></span></button>
 })}</div>
 <div className="jgrid"><div className="jlist">
 <label className="jsearch"><Icon name="search" size={20}/><input aria-label="Find a ticket" placeholder="Find by title or number" value={query} onChange={e=>search(e.target.value)}/></label>
 {!visible.length&&<div>No tickets match.<button onClick={()=>{search('');select('')}}>Show all tickets</button></div>}
 {Object.entries(groupNames).map(([k,label])=>{
 const rows=sorted(visible.filter(t=>t.category===k))
 return !!rows.length&&<section key={k}><div className="jgroup"><b>{label}</b>{rows.length}{k==='done'&&<> in the last 14 days<button onClick={()=>{localStorage.setItem('jira.hide',String(!hidden));hide(!hidden)}}>{hidden?'Show':'Hide'}</button></>}</div>
 {(!hidden||k!=='done')&&rows.map(row=><div key={uid(row)} className={'jrow '+(row===current?'selected':'')}>
 <button className={'jtitle '+k} onClick={()=>open(uid(row))}>{row.title}<small>{row.key} · <span className={tone(row)}>{due(row)}</span></small></button>
 <button disabled className={'jstatus '+k} aria-label={'Status of '+row.key+': '+row.status+'. Change'}><i className={'mark '+k}/>{row.status}<Icon name="down" size={14}/></button>
 </div>)}</section>
 })}</div>{wide?panel:panel&&<AccessibleDialog className="jira jdialog" label="Ticket" onClose={()=>open('')}>{panel}</AccessibleDialog>}</div></>}
 </section>
}
