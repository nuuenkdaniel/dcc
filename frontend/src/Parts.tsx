import type {ReactNode} from 'react'
import {Icon} from './TicketIcon'
import {AccessibleDialog} from './AccessibleDialog'

export function go(url:string){
 if(location.pathname+location.search!==url)history.pushState({},'',url)
 window.dispatchEvent(new PopStateEvent('popstate'))
}
export function SettingsLink(){return <a className="round settings-link" aria-label="Settings" href="/settings" onClick={e=>{if(!e.ctrlKey&&!e.metaKey){e.preventDefault();go('/settings')}}}><Icon name="gear" size={20}/></a>}
export function Header({title,line,children}:{title:ReactNode,line?:ReactNode,children?:ReactNode}){return <header className="row heading"><div className="fill"><h1>{title}</h1>{line&&<p>{line}</p>}</div><div className="row">{children}<SettingsLink/></div></header>}
export function Round({icon,label,onClick,disabled}:{icon:string,label:string,onClick:()=>void,disabled?:boolean}){return <button type="button" className="round" aria-label={label} disabled={disabled} onClick={onClick}><Icon name={icon} size={20}/></button>}
export function Switcher({options,value,change}:{options:string[],value:string,change:(s:string)=>void}){return <div className="switcher"><i style={{width:100/options.length+'%',transform:'translateX('+options.indexOf(value)*100+'%)'}}/>{options.map(o=><button type="button" key={o} aria-pressed={value===o} onClick={()=>change(o)}>{o}</button>)}</div>}
export function Panel({title,close,children}:{title:string,close:()=>void,children:ReactNode}){return <AccessibleDialog className="panel" label={title} onClose={close}><div className="stack"><div className="row"><h2 className="fill">{title}</h2><Round icon="x" label="Close" onClick={close}/></div>{children}</div></AccessibleDialog>}
export function More({open,change}:{open:boolean,change:(b:boolean)=>void}){return <button type="button" className="text" aria-expanded={open} onClick={()=>change(!open)}>{open?'Fewer':'More'} options <Icon name={open?'up':'down'}/></button>}
export function Toggle({label,on,change}:{label:string,on:boolean,change:(b:boolean)=>void}){return <button type="button" className="row toggle" role="switch" aria-checked={on} onClick={()=>change(!on)}><span className="fill">{label}</span><i/></button>}

import {useSyncExternalStore} from 'react'
const listen=(fn:()=>void)=>{window.addEventListener('popstate',fn);return()=>window.removeEventListener('popstate',fn)}
export function useQuery(key:string){return useSyncExternalStore(listen,()=>new URLSearchParams(location.search).get(key))}
