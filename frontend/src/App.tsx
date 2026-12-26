import {Schedule} from './Schedule'
import {Today} from './Today'
import {Mark} from './Mark'
import {JiraConnections} from './JiraConnections'
import {Tickets} from './Tickets'
import {Icon} from './TicketIcon'
import {useServerTasks} from './useServerTasks'
import {useWorkspaceSession} from './workspaceSession'
import {TellHermes} from './TellHermes'
import {HermesChat,type HermesScope} from './HermesChat'
import {useHermesChatAccess} from './useHermesChatAccess'
import {useMail} from './useMail'
import {usePlanner} from './usePlanner'
import {Projects} from './Projects'
import { useEffect, useRef, useState } from 'react'
import './App.css'
import { AuthGate } from './AuthGate'
import { Inbox } from './Inbox'
import { Settings } from './Settings'
import { usePreferences } from './usePreferences'
import { type MiniTimer } from './focusTimer'
import {BrowserTimerProvider} from './browserTimer'
import {useBrowserTimer} from './timerContext'
import {startFocusTimer,canReorderFocusTimers,reorderFocusTimers} from './focusTimer'
import { LogoutAction } from './LogoutAction'
import {AccessibleDialog} from './AccessibleDialog'

type PreviewView = 'prepare' | 'jira' | 'tickets' | 'home' | 'today' | 'inbox' | 'pomodoro' | 'login' | 'settings' | 'projects' | 'prices'

const VIEW_PATHS: Record<PreviewView, string> = {
  prepare:'/today/prepare',home: '/hermes',
  today: '/today',
  projects: '/projects',
  tickets:'/tickets',jira:'/settings/jira',
  prices: '/prices',
  inbox: '/inbox',
  pomodoro: '/pomodoro',
  login: '/login',
  settings: '/settings',
}
const viewFromPath = (path: string): PreviewView => {
  const match = (Object.entries(VIEW_PATHS) as [PreviewView, string][]).find(([, route]) => route === path)
  return match?.[0] ?? 'today'
}

const formatTime = (seconds: number) => `${String(Math.floor(seconds / 60)).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')}`

function DevToolbar({ view, sampleData, onViewChange, onSampleDataChange }: {
  view: PreviewView
  sampleData: boolean
  onViewChange: (view: PreviewView) => void
  onSampleDataChange: (enabled: boolean) => void
}) {
  return (
    <div className="dev-toolbar" role="toolbar" aria-label="Development tools">
      <div className="dev-toolbar-inner">
        <strong><span aria-hidden="true">◇</span> Development</strong>
        <div className="dev-view-switcher" aria-label="Preview view">
          {(['today', 'inbox', 'pomodoro'] as const).map((option) => (
            <button key={option} type="button" aria-label={`${option[0].toUpperCase()}${option.slice(1)} view`} aria-pressed={view === option} onClick={() => onViewChange(option)}>
              {option[0].toUpperCase()}{option.slice(1)}
            </button>
          ))}
        </div>
        <label className="dev-toggle"><input type="checkbox" checked={sampleData} onChange={(event) => onSampleDataChange(event.target.checked)} /><span>Sample data</span></label>
        <span className="dev-note">Development only · performs a real logout</span>
        <LogoutAction className="dev-logout" label="Sign out / test login"/>
      </div>
    </div>
  )
}

function NumberStepper({ id, label, actionName, value, min, max, onChange }: {
  id: string
  label: string
  actionName: string
  value: number
  min: number
  max: number
  onChange: (value: number) => void
}) {
  const [draft, setDraft] = useState(String(value))

  const commit = (candidate: number) => {
    const next = Math.min(max, Math.max(min, candidate || min))
    setDraft(String(next))
    onChange(next)
  }
  const adjustedValue = () => {
    const parsed = Number(draft)
    return draft !== '' && Number.isFinite(parsed) ? parsed : value
  }

  return (
    <div className="number-stepper">
      <label htmlFor={id}>{label}</label>
      <div className="stepper-control">
        <button type="button" aria-label={`Decrease ${actionName}`} disabled={value <= min} onClick={() => commit(adjustedValue() - 1)}>−</button>
        <input
          id={id}
          type="number"
          inputMode="numeric"
          min={min}
          max={max}
          value={draft}
          onChange={(event) => {
            const nextDraft = event.target.value
            setDraft(nextDraft)
            const parsed = Number(nextDraft)
            if (nextDraft !== '' && Number.isFinite(parsed) && parsed >= min && parsed <= max) onChange(parsed)
          }}
          onBlur={() => commit(Number(draft))}
        />
        <button type="button" aria-label={`Increase ${actionName}`} disabled={value >= max} onClick={() => commit(adjustedValue() + 1)}>+</button>
      </div>
    </div>
  )
}

export function PomodoroView() {
  const {document:{timer,focusMinutes,breakMinutes},setTimer,setFocusMinutes,setBreakMinutes,warning,owned,retryOwnership}=useBrowserTimer()
  const { phase, sessionRemainingMs, running, miniTimers, activeMiniId } = timer
  const [settingsOpen, setSettingsOpen] = useState(false)
  const [miniName, setMiniName] = useState('')
  const [miniMinutes, setMiniMinutes] = useState(5)
  const [dragging, setDragging] = useState<string | null>(null)
  const [dragPreview, setDragPreview] = useState<{ left: number; top: number; width: number; height: number; offsetX: number; offsetY: number; target: string | null } | null>(null)
  const timerListRef = useRef<HTMLDivElement>(null)
  const pendingTimerScroll = useRef<string | null>(null)
  const clearDrag = () => { setDragging(null); setDragPreview(null) }
  const [orderNotice, setOrderNotice] = useState('')
  const canReorder = owned && canReorderFocusTimers(timer)
  useEffect(()=>{
    const id=pendingTimerScroll.current
    if(!id)return
    pendingTimerScroll.current=null
    timerListRef.current?.querySelector<HTMLElement>(`[data-timer-id="${CSS.escape(id)}"]`)?.scrollIntoView?.({block:'nearest'})
  },[miniTimers])
  const moveTimer = (id: string, target: string) => {
    let notice=''
    const applied=setTimer(current => {
      const next=reorderFocusTimers(current,id,target)
      if(next!==current){const index=next.miniTimers.findIndex(item=>item.id===id);notice=`${next.miniTimers[index].name} moved to position ${index+1}`}
      return next
    })
    setOrderNotice(applied?notice:'')
  }

  const addMiniTimer = () => {
    const name = miniName.trim()
    const minutes = Math.min(120, Math.max(1, miniMinutes))
    if (!name) return
    const miniTimer: MiniTimer = { id: crypto.randomUUID(), name, duration: minutes * 60, remainingMs: minutes * 60_000 }
    pendingTimerScroll.current=miniTimer.id
    setTimer(current => ({
      ...current,
      sessionRemainingMs: current.miniTimers.length === 0 && current.phase === 'focus' && !current.running && current.sessionStarted !== true ? miniTimer.duration * 1000 : current.sessionRemainingMs,
      miniTimers: [...current.miniTimers, miniTimer],
    }))
    setMiniName('')
  }

  const setDuration = (kind: 'focus' | 'break', value: number) => {
    const maximum = kind === 'focus' ? 180 : 60
    const minutes = Math.min(maximum, Math.max(1, value || 1))
    if (kind === 'focus') {
      setFocusMinutes(minutes)
      if (phase === 'focus' && !running && miniTimers.length === 0) setTimer(current => ({ ...current, sessionRemainingMs: minutes * 60_000 }))
    } else {
      setBreakMinutes(minutes)
      if (phase === 'break' && !running) setTimer(current => ({ ...current, sessionRemainingMs: minutes * 60_000 }))
    }
  }

  const resetSession = () => {
    setTimer(current => {
      const resetMiniTimers = current.miniTimers.map(item => ({ ...item, remainingMs: item.duration * 1000 }))
      return { ...current, running: false, sessionStarted:false, phase: 'focus', activeMiniId: null, sessionRemainingMs: (resetMiniTimers[0]?.duration ?? 0) * 1000 || focusMinutes * 60_000, miniTimers: resetMiniTimers }
    })
  }

  const toggleSession = () => {
    if (running) {
      setTimer(current => ({ ...current, running: false }))
      return
    }
    setTimer(current => startFocusTimer(current,focusMinutes*60000))
  }

  const phaseLabel = phase === 'focus' ? 'Focus' : 'Break'
  const activeMini = miniTimers.find((timer) => timer.id === activeMiniId)
  const sessionRemaining = Math.ceil(sessionRemainingMs / 1000)
  const currentDuration = phase === 'break' ? breakMinutes * 60 : activeMini?.duration ?? (timer.sessionStarted ? focusMinutes * 60 : miniTimers[0]?.duration ?? focusMinutes * 60)

  return (
    <section className="content focus-view" id="pomodoro">
      <header className="topbar focus-header"><div><p className="eyebrow">Deep work</p><h1>Focus session</h1></div></header>
      {!owned&&<p role="status">{warning} <button type="button" onClick={retryOwnership}>Retry timer ownership</button></p>}
      <section className={`card focus-panel ${phase === 'break' ? 'break-phase' : ''}`} aria-labelledby="focus-clock-heading">
        <div className="focus-panel-top">
          <div><p className="eyebrow">Current phase</p><h2 id="focus-clock-heading">{phaseLabel}</h2></div>
          <button className="settings-button" type="button" aria-label="Timer settings" onClick={() => { if (running) toggleSession(); setSettingsOpen(true) }}>⚙</button>
        </div>
        <output className="focus-time" data-testid="session-time" aria-live="off">{formatTime(sessionRemaining)}</output>
        <p className="focus-status">{running ? activeMini ? activeMini.name : phase === 'break' ? 'Take a breath' : 'Stay with the task' : sessionRemaining === 0 ? `${phaseLabel} complete` : `Ready for ${phase === 'focus' ? 'focus' : 'a break'}`}</p>
        <div className="focus-actions"><button className="primary-action" type="button" disabled={!owned||sessionRemainingMs === 0} onClick={toggleSession}>{running ? 'Pause session' : sessionRemainingMs < currentDuration * 1000 ? 'Resume session' : 'Start session'}</button><button className="secondary-action" type="button" disabled={!owned} aria-label="Reset session" onClick={resetSession}>Reset</button></div>

        {miniTimers.length > 0 && <div className="focus-steps" aria-label="Mini timers"><div className="focus-steps-heading"><span>Focus sequence</span><small>{miniTimers.filter((item) => item.remainingMs === 0).length}/{miniTimers.length} complete</small></div>{miniTimers.map((timer) => {
          const active = timer.id === activeMiniId
          return <article className={`mini-timer ${active ? 'active' : ''}`} key={timer.id}><div><strong>{timer.name}</strong><span>{active ? 'Active focus' : timer.remainingMs === 0 ? 'Complete' : 'Ready'}</span></div><output data-testid="mini-time">{formatTime(Math.ceil(timer.remainingMs / 1000))}</output></article>
        })}</div>}
      </section>

      {settingsOpen && <AccessibleDialog labelledBy="timer-setup-heading" onClose={()=>setSettingsOpen(false)}><section className="timer-dialog">
        <div className="dialog-heading"><div><p className="eyebrow">Pomodoro</p><h2 id="timer-setup-heading">Timer setup</h2></div><button type="button" aria-label="Close timer settings" onClick={() => setSettingsOpen(false)}>×</button></div>
        <div className="duration-settings"><NumberStepper id="focus-minutes" label="Focus timer (minutes)" actionName="focus timer" value={focusMinutes} min={1} max={180} onChange={(value) => setDuration('focus', value)} /><NumberStepper id="break-minutes" label="Break timer (minutes)" actionName="break timer" value={breakMinutes} min={1} max={60} onChange={(value) => setDuration('break', value)} /></div>
        <div className="dialog-divider" />
        <div className="dialog-section-heading"><div><p className="eyebrow">Optional</p><h3>Mini timers</h3></div><span className="task-count">{miniTimers.length}</span></div>
        <form className="mini-form" onSubmit={(event) => { event.preventDefault(); addMiniTimer() }}><label htmlFor="mini-name">Mini timer name</label><input id="mini-name" value={miniName} onChange={(event) => setMiniName(event.target.value)} placeholder="e.g. Outline the chapter" /><div className="mini-duration-row"><NumberStepper id="mini-minutes" label="Mini timer minutes" actionName="mini timer" value={miniMinutes} min={1} max={120} onChange={setMiniMinutes} /><button type="submit">Add mini timer</button></div></form>
        {miniTimers.length > 0 && <><p className="local-note">{canReorder ? 'Drag the grip to reorder, or focus it and use ↑ / ↓.' : 'Reset the session to change its order.'}</p><div className="settings-mini-list" ref={timerListRef}>{miniTimers.map((timer, index) => <div key={timer.id} data-timer-id={timer.id} className={dragging === timer.id ? 'timer-dragging' : dragPreview?.target === timer.id ? (index < miniTimers.findIndex(item => item.id === dragging) ? 'timer-drop-before' : 'timer-drop-after') : ''}>
          <button type="button" className="timer-grip" aria-label={`Reorder ${timer.name}`} title="Drag to reorder · ↑ / ↓" disabled={!canReorder}
            onPointerDown={event => { if (event.button !== 0) return; const rect = event.currentTarget.closest('[data-timer-id]')!.getBoundingClientRect(); event.currentTarget.setPointerCapture(event.pointerId); setDragging(timer.id); setDragPreview({ left: rect.left, top: rect.top, width: rect.width, height: rect.height, offsetX: event.clientX - rect.left, offsetY: event.clientY - rect.top, target: null }) }}
            onPointerMove={event => { if (!dragPreview || dragging !== timer.id) return; const target = document.elementFromPoint(event.clientX, event.clientY)?.closest<HTMLElement>('[data-timer-id]')?.dataset.timerId ?? null; setDragPreview({ ...dragPreview, left: event.clientX - dragPreview.offsetX, top: event.clientY - dragPreview.offsetY, target }) }}
            onPointerUp={event => { const target = document.elementFromPoint(event.clientX, event.clientY)?.closest<HTMLElement>('[data-timer-id]')?.dataset.timerId; if (dragging && target) moveTimer(timer.id, target); clearDrag() }}
            onPointerCancel={clearDrag}
            onLostPointerCapture={clearDrag}
            onKeyDown={event => { if (event.key !== 'ArrowUp' && event.key !== 'ArrowDown') return; event.preventDefault(); const target = miniTimers[index + (event.key === 'ArrowUp' ? -1 : 1)]; if (target) moveTimer(timer.id, target.id) }}><svg width="16" height="20" viewBox="0 0 16 20" aria-hidden="true" fill="currentColor">{[5, 10, 15].flatMap(y => [5, 11].map(x => <circle key={`${x}-${y}`} cx={x} cy={y} r="1.2" />))}</svg></button>
          <span>{timer.name}</span><small>{formatTime(timer.duration)}</small><button type="button" aria-label={`Remove ${timer.name}`} onClick={() => setTimer(current => ({ ...current, miniTimers: current.miniTimers.filter(item => item.id !== timer.id), activeMiniId: current.activeMiniId === timer.id ? null : current.activeMiniId }))}>Remove</button></div>)}</div><p className="sr-only" role="status">{orderNotice}</p></>}
        <button className="dialog-done" type="button" onClick={() => setSettingsOpen(false)}>Done</button>
      </section>
      {dragging && dragPreview && <div aria-hidden="true" data-testid="timer-drag-preview" className="timer-drag-preview" style={{ left: dragPreview.left, top: dragPreview.top, width: dragPreview.width, height: dragPreview.height }}><span>{miniTimers.find(timer => timer.id === dragging)?.name}</span><span>{formatTime(miniTimers.find(timer => timer.id === dragging)?.duration ?? 0)}</span></div>}
      </AccessibleDialog>}
      <p className="focus-footnote">Timer state stays in this browser tab and resumes from saved elapsed time after reload. {warning}</p>
    </section>
  )
}

export function Workspace() {
  const [previewView, setPreviewView] = useState<PreviewView>(() => viewFromPath(window.location.pathname))
  const session=useWorkspaceSession()
  const offlineSession=session?.offline===true
  const chat=useHermesChatAccess(offlineSession?null:session?.owner??null)
  const chatVisible=!!chat&&previewView==='home'
  const mail=useMail(!offlineSession&&(previewView==='today'||previewView==='home'&&!chat||previewView==='inbox'))
  const preferencesState = usePreferences()
  const planner = usePlanner()
  const serverTasks=useServerTasks()
  const [showSampleData, setShowSampleData] = useState(false)
  const [sidebarCollapsed,setSidebarCollapsed]=useState(()=>localStorage.getItem('dcc.fold')==='true')

  const navigate = (view: PreviewView) => {
    const path = VIEW_PATHS[view]
    if (window.location.pathname !== path) window.history.pushState({}, '', path)
    setPreviewView(view)
  }

  useEffect(() => {
    const followHistory = () => setPreviewView(viewFromPath(window.location.pathname))
    window.addEventListener('popstate', followHistory)
    return () => window.removeEventListener('popstate', followHistory)
  }, [])

  const onHermesCreated=(scope?:HermesScope)=>{
    if(scope!=='calendar')void planner.sync(true)
    window.dispatchEvent(new Event(scope==='tasks'?'dcc-task-actions-applied':scope==='projects'?'dcc-project-actions-applied':scope==='calendar'?'dcc-calendar-actions-saved':'dcc-hermes-created'))
  }

  const name=preferencesState.preferences.name.trim()||'Workspace'
  const items:[PreviewView,string,string][]=[['today','Today','sun'],['home',chat?'Hermes':'Home',''],['inbox','Inbox','mail'],['pomodoro','Focus','timer'],['projects','Projects','folder'],['tickets','Tickets','list'],['settings','Settings','gear']]
  const sidebar=<aside className="side" data-slim={sidebarCollapsed}>
   <nav aria-label="Main navigation">{items.map(([id,label,icon])=><a key={id} href={VIEW_PATHS[id]} className="item" title={label} aria-label={label} aria-current={previewView===id||id==='today'&&previewView==='prepare'||id==='settings'&&previewView==='jira'?'page':undefined} onClick={e=>{if(e.metaKey||e.ctrlKey||e.altKey||e.shiftKey)return;e.preventDefault();navigate(id)}}>{icon?<Icon name={icon} size={22}/>:<Mark/>}<span className="lb">{label}</span></a>)}</nav>
   <div className="foot"><b>{name[0].toUpperCase()}</b><div className="lb"><b>{name}</b><span>{offlineSession?'Offline':'Connected'}</span></div><button className="fold" aria-label={sidebarCollapsed?'Show menu names':'Hide menu names'} onClick={()=>{setSidebarCollapsed(!sidebarCollapsed);try{localStorage.setItem('dcc.fold',String(!sidebarCollapsed))}catch{/* optional preference */}}}><Icon name={sidebarCollapsed?'next':'back'}/></button></div>
  </aside>

  return (
    <>
      {import.meta.env.DEV && <DevToolbar view={previewView} sampleData={showSampleData} onViewChange={navigate} onSampleDataChange={setShowSampleData} />}
         <main className={`app-shell chat-navigation ${chatVisible?'chat-shell':''}`}>
          {sidebar}
          {chat&&<div className="chat-route" hidden={!chatVisible}><HermesChat key={chat.owner} access={chat} visible={chatVisible} onCreated={onHermesCreated} legacy={<TellHermes onCreated={onHermesCreated}/>}/></div>}
          {chatVisible?null:previewView==='prepare'?<Schedule date={new Date().toLocaleDateString('en-CA')} planner={planner} prepare/>:previewView==='jira'?<JiraConnections/>:previewView==='tickets'?<Tickets key={session?.owner} accounts={()=>navigate('jira')}/>:previewView === 'prices' ? <section className="content"><h1>Feature retired</h1><p>Price tracking is no longer available. Stored history is preserved; no checks are scheduled.</p></section> : previewView === 'projects' ? <Projects planner={planner}/> : previewView === 'settings' ? <Settings {...preferencesState} /> : previewView === 'inbox' ? (
            offlineSession?<section className="content"><h1>Inbox</h1><p>Connect to open Inbox.</p></section>:<Inbox mail={mail} />
          ) : previewView === 'pomodoro' ? (
            <PomodoroView />
          ) : (
<Today planner={planner} serverTasks={serverTasks} mail={offlineSession?undefined:mail} showSampleData={showSampleData}>{previewView==='home'&&<TellHermes onCreated={onHermesCreated}/>}</Today>
          )}
         </main>
    </>
  )
}

export default function App(){return <AuthGate><BrowserTimerProvider><Workspace/></BrowserTimerProvider></AuthGate>}
