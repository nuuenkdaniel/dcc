import type {Pool} from 'pg'
import {createHash} from 'node:crypto'
import {calendarClient,type CalendarConfig} from './caldav.js'
import {parseExpandedEvents,type EventOccurrence} from './events.js'
export type Snapshot={calendars:{id:string;name:string;url:string;readOnly?:boolean}[];events:EventOccurrence[];coverageStart?:string;coverageEnd?:string}
export const sourceHash=(config:CalendarConfig)=>createHash('sha256').update(config.url+'\0'+config.username).digest('hex')
export const refreshCoolingDown=(force:boolean,cooldownSeconds:number,state:{due:boolean;last_attempt?:string|Date|null},now=Date.now())=>force&&cooldownSeconds>0&&!state.due&&!!state.last_attempt&&now-new Date(state.last_attempt).getTime()<cooldownSeconds*1000
// Discover subscriptions without requesting cs:source (it can contain a private feed token).
// Nextcloud exposes cached webcal events only when the REPORT opts in.
export async function subscriptions(client:ReturnType<typeof calendarClient>){
 const home=client.account?.homeUrl
 if(!home)throw Error('Missing CalDAV home')
 const rows=await client.propfind({url:home,depth:'1',props:{
  'd:resourcetype':{},'d:displayname':{},'c:supported-calendar-component-set':{}
 }})
 const base=new URL(home)
 return rows.flatMap(row=>{
  const props=row.props
  if(!row.href||!props?.resourcetype||!Object.hasOwn(props.resourcetype,'subscribed'))return []
  const comp=props.supportedCalendarComponentSet?.comp
  if(comp&&![comp].flat().some(c=>c?._attributes?.name==='VEVENT'))return []
  const url=new URL(row.href,base)
  if(url.origin!==base.origin||url.username||url.password||url.search||url.hash||!url.pathname.startsWith(base.pathname))throw Error('Invalid subscription path')
  const name=props.displayname
  return [{url:url.href,displayName:typeof name==='string'&&name&&!name.includes('://')?name:'Subscribed calendar',readOnly:true}]
 })
}
export async function fetchSnapshot(config:CalendarConfig):Promise<Snapshot> {
 const client=calendarClient(config);await client.login()
 const calendars=(await client.fetchCalendars()).filter(c=>c.components?.includes('VEVENT')).map(c=>({...c,readOnly:false}))
 const feeds=await subscriptions(client)
 const byUrl=new Map([...calendars,...feeds].map(c=>[c.url,c]))
 const start=new Date();start.setUTCDate(start.getUTCDate()-config.past)
 const end=new Date();end.setUTCMonth(end.getUTCMonth()+config.future)
 const snapshot:Snapshot={calendars:[],events:[],coverageStart:start.toISOString(),coverageEnd:end.toISOString()}
 for(const calendar of byUrl.values()) {
  const id=createHash('sha256').update(calendar.url).digest('hex')
  snapshot.calendars.push({id,name:String(calendar.displayName??'Calendar'),url:calendar.url,...(calendar.readOnly?{readOnly:true}:{})})
  const objects=await client.fetchCalendarObjects({calendar,...(calendar.readOnly?{headers:{'X-NC-CalDAV-Webcal-Caching':'On'}}:{}),timeRange:{start:start.toISOString(),end:end.toISOString()},expand:true})
  for(const object of objects) {
   if(typeof object.data!=='string') throw new Error('Missing event data')
   snapshot.events.push(...parseExpandedEvents(object.data,id,object.url,object.etag??''))
  }
 }
 return snapshot
}
export async function runSync(pool:Pool,interval:number,source:string,fetcher:()=>Promise<Snapshot>,force=false,cooldownSeconds=0) {
 const connection=await pool.connect();let locked=false
 try {
  locked=(await connection.query('SELECT pg_try_advisory_lock(817332) AS locked')).rows[0].locked
  if(!locked) return 'busy'
  const state=(await connection.query('SELECT *,next_run<=now() AS due FROM calendar_sync_state WHERE id=1')).rows[0]
  if(refreshCoolingDown(force,cooldownSeconds,state)) return 'waiting'
  if(!force && !state.due && state.source_hash===source) return 'waiting'
  await connection.query('UPDATE calendar_sync_state SET last_attempt=now() WHERE id=1')
  try {
   const snapshot=await fetcher()
   await connection.query(`UPDATE calendar_sync_state SET snapshot=$1,source_hash=$2,last_success=now(),error=NULL,failures=0,next_run=now()+$3*interval '1 second' WHERE id=1`,[JSON.stringify(snapshot),source,interval])
   return 'synced'
  } catch(error) {
   const auth=error instanceof Error && error.message==='CALDAV_AUTH'
   const delay=auth?86400:Math.min(3600,60*2**Math.min(state.failures,6))
   await connection.query(`UPDATE calendar_sync_state SET error=$1,failures=failures+1,next_run=now()+$2*interval '1 second' WHERE id=1`,[auth?'Nextcloud authentication failed':'Calendar sync failed; previous cache retained',delay])
   return 'failed'
  }
 } finally {if(locked) await connection.query('SELECT pg_advisory_unlock(817332)');connection.release()}
}
