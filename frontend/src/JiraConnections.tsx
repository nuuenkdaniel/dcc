import {useState} from 'react'
import {protectedFetch} from './auth'

type Site={site:string,synced?:string,failed?:boolean,count?:number}
export function JiraConnections({refresh}:{refresh:()=>Promise<void>}){
 const [sites,setSites]=useState<Site[]>([])
 const [busy,setBusy]=useState(false)
 const [message,setMessage]=useState('')
 async function load(){
  const response=await protectedFetch('/api/v1/jira')
  if(!response.ok)throw Error()
  setSites(await response.json())
 }
 async function change(site:string,fields:Record<string,unknown>,form?:HTMLFormElement){
  setBusy(true)
  setMessage('')
  try{
   const response=await protectedFetch('/api/v1/jira',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({site,...fields})})
   if(!response.ok)throw Error()
   form?.reset()
   await Promise.all([load(),refresh()])
  }catch{setMessage('Could not update '+site+'. Check the account, token and project permissions, then retry.')}
  finally{setBusy(false)}
 }
 return <details className="card project-editor" onToggle={event=>{
  if(event.currentTarget.open)void load().catch(()=>setMessage('Could not load Jira connections.'))
 }}>
  <summary>Jira connections</summary>
  <p>Open tickets assigned to you sync every five minutes. Update tickets in Jira. Your project names and manual tasks stay in DCC.</p>
  <p>Use an <a href="https://id.atlassian.com/manage-profile/security/api-tokens" target="_blank" rel="noreferrer">Atlassian API token</a> with the read:jira-work scope.</p>
  {sites.map(({site,synced,failed,count})=><section key={site}>
   <strong>{site}.atlassian.net</strong>
   {synced?<><p>{failed?'Sync failed · Last successful sync':'Last synced'} {new Date(synced).toLocaleString()} · {count} open</p>
    <div className="project-buttons"><button disabled={busy} onClick={()=>void change(site,{})}>Sync now</button>
    <button disabled={busy} onClick={()=>{if(confirm('Disconnect '+site+' and remove its imported tickets? DCC projects and manual tasks will stay.'))void change(site,{disconnect:true})}}>Disconnect</button></div></>:
    <form className="project-fields" onSubmit={event=>{
     event.preventDefault()
     const form=event.currentTarget
     void change(site,Object.fromEntries(new FormData(form)),form)
    }}>
     <label>Email<input type="email" name="email" required/></label>
     <label>API token<input type="password" name="token" autoComplete="new-password" required/></label>
     <button disabled={busy}>Connect</button>
    </form>}
  </section>)}
  <p role="status">{busy?'Updating Jira…':message}</p>
 </details>
}
