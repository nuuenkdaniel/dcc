import {JiraConnections} from './JiraConnections'
import {Tickets} from './Tickets'
import {Icon} from './TicketIcon'
import {useServerTasks} from './useServerTasks'
import {useWorkspaceSession} from './workspaceSession'
import {TellHermes} from './TellHermes'
import {HermesChat,type HermesScope} from './HermesChat'
import {useHermesChatAccess} from './useHermesChatAccess'
import {useMail} from './useMail'
import {EmailSummary} from './EmailSummary'
import {usePlanner,studyCardCount,visibleActionGroups,visiblePlanGroups} from './usePlanner'
import {Projects,ActionCard,StudyCard,PlanControls} from './Projects'
import { useEffect, useMemo, useRef, useState } from 'react'
import './App.css'
import { AuthGate } from './AuthGate'
import { Schedule } from './Schedule'
import { Inbox } from './Inbox'
import { Settings } from './Settings'
import { usePreferences } from './usePreferences'
import { type MiniTimer } from './focusTimer'
import {BrowserTimerProvider} from './browserTimer'
import {useBrowserTimer} from './timerContext'
import {startFocusTimer,canReorderFocusTimers,reorderFocusTimers} from './focusTimer'
import { LogoutAction } from './LogoutAction'
import {AccessibleDialog} from './AccessibleDialog'
import {equalSharedTask,validSharedTask} from './sharedTasks'

type Task = { id: string; title: string; date: string; notes: string; completed: boolean; sample?: boolean; important?: boolean; deleted?: boolean }
type PreviewView = 'jira' | 'tickets' | 'home' | 'today' | 'inbox' | 'pomodoro' | 'login' | 'settings' | 'projects' | 'prices'

const VIEW_PATHS: Record<PreviewView, string> = {
  home: '/hermes',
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

const STORAGE_KEY = 'productivity-app.tasks.v1'
const localDate = (date: Date) => `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
const today = () => localDate(new Date())
const formatMonth = (date: Date) => new Intl.DateTimeFormat('en', { month: 'long', year: 'numeric' }).format(date)
const formatDay = (date: string) => new Intl.DateTimeFormat('en', { weekday: 'long', month: 'long', day: 'numeric' }).format(new Date(`${date}T12:00:00`))
const formatTime = (seconds: number) => `${String(Math.floor(seconds / 60)).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')}`

const readTasks = (): { tasks: Task[]; error: boolean } => {
  try {
    const parsed = JSON.parse(window.localStorage.getItem(STORAGE_KEY) ?? '[]')
    if (!Array.isArray(parsed) || !parsed.every(validSharedTask) || new Set(parsed.map(task=>task.id)).size!==parsed.length) return { tasks: [], error: true }
    return { tasks: parsed, error: false }
  } catch {
    return { tasks: [], error: true }
  }
}

function calendarDays(month: Date) {
  const start = new Date(month.getFullYear(), month.getMonth(), 1)
  const offset = (start.getDay() + 6) % 7
  const count = new Date(month.getFullYear(), month.getMonth() + 1, 0).getDate()
  return Array.from({ length: Math.ceil((offset + count) / 7) * 7 }, (_, index) => {
    const day = new Date(month.getFullYear(), month.getMonth(), index - offset + 1)
    return { date: localDate(day), day: day.getDate(), current: day.getMonth() === month.getMonth() }
  })
}

function sampleTasks(date: string): Task[] {
  return [
    { id: 'sample-calendar', title: 'Review calendar integration', date, notes: 'Confirm the calendar states and event layout.', completed: false, sample: true },
    { id: 'sample-study', title: 'Study session · operating systems', date, notes: '45 minutes · review scheduling notes and practice questions.', completed: true, sample: true },
  ]
}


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
  const tasks:Task[]=serverTasks.tasks
  const [legacyTasks]=useState(readTasks)
  const [legacyBase]=useState(()=>{
    try{
      const value:unknown=JSON.parse(localStorage.getItem('dcc.manual-tasks.base.v1')??'[]')
      return Array.isArray(value)?value.filter(validSharedTask):[]
    }catch{return []}
  })
  const legacyChanges=legacyTasks.tasks.filter(task=>!equalSharedTask(task,legacyBase.find(base=>base.id===task.id))&&!equalSharedTask(task,serverTasks.confirmed.find(remote=>remote.id===task.id)))
  const readError=!serverTasks.online||!serverTasks.ready||serverTasks.unavailable
  const pendingTaskIds=new Set(serverTasks.jobs.map(job=>job.watch.key))
  const [deletedTask,setDeletedTask]=useState<Task|null>(null)
  const [failedDraft,setFailedDraft]=useState<Task|null>(null)
  const [selectedDate, setSelectedDate] = useState(today)
  const [followingToday,setFollowingToday]=useState(true)
  useEffect(()=>{if(!followingToday)return;const update=()=>{const day=today();setSelectedDate(previous=>{if(previous!==day){const now=new Date();now.setDate(1);setMonth(now)}return day})};const timer=setInterval(update,30000);window.addEventListener('focus',update);document.addEventListener('visibilitychange',update);return()=>{clearInterval(timer);window.removeEventListener('focus',update);document.removeEventListener('visibilitychange',update)}},[followingToday])
  const [month, setMonth] = useState(() => { const date = new Date(); date.setDate(1); return date })
  const [title, setTitle] = useState('')
  const [expanded, setExpanded] = useState<string | null>(null)
  const [showSampleData, setShowSampleData] = useState(false)
  const [taskFilter, setTaskFilter] = useState('All')
  const [taskSearch, setTaskSearch] = useState('')
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false)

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

  const days = useMemo(() => calendarDays(month), [month])
  const displayedTasks = [...tasks.filter(task=>!task.deleted), ...(showSampleData ? sampleTasks(selectedDate) : [])]
  const curatedCount = studyCardCount(planner.actions.filter(a=>a.date===selectedDate&&!a.dismissed))
  const selectedTasks = displayedTasks.filter((task) => task.date === selectedDate)
  const planGroups = visiblePlanGroups(planner,selectedDate,taskFilter,taskSearch)
  const unplacedActions=planner.actions.filter(action=>action.needsRescheduling&&!action.completed&&!action.dismissed)
  const unplacedGroups=visibleActionGroups(planner,unplacedActions,taskFilter,taskSearch)
  const unplacedCount=unplacedGroups.reduce((count,group)=>count+group.length,0)
  const visibleTasks = selectedTasks.filter(task => (!taskSearch || task.title.toLowerCase().includes(taskSearch.toLowerCase())) && (taskFilter === 'All' || (taskFilter === 'Open' && !task.completed) || (taskFilter === 'Completed' && task.completed) || (taskFilter === 'Important' && task.important))).sort((a, b) => Number(Boolean(b.important)) - Number(Boolean(a.important)))
  const addTask = () => {
    const clean = title.trim()
    if (!clean||readError) return
    if(serverTasks.save({id:crypto.randomUUID(),title:clean,date:selectedDate,notes:'',completed:false}))setTitle('')
  }
  const updateTask = (id: string, update: Partial<Task>) => {
    const task=tasks.find(item=>item.id===id)
    return !!task&&!readError&&serverTasks.save({...task,...update})
  }

  const onHermesCreated=(scope?:HermesScope)=>{
    if(scope!=='calendar')void planner.sync(true)
    window.dispatchEvent(new Event(scope==='tasks'?'dcc-task-actions-applied':scope==='projects'?'dcc-project-actions-applied':scope==='calendar'?'dcc-calendar-actions-saved':'dcc-hermes-created'))
  }

  const sidebar = (
    <aside className={`sidebar ${sidebarCollapsed ? 'collapsed' : ''}`}>
      <nav aria-label="Main navigation">
        <button type="button" aria-label="Today" title="Today" aria-current={previewView==='today'?'page':undefined} className={`nav-item ${previewView==='today'?'active':''}`} onClick={()=>navigate('today')}><Icon name="sun" size={22}/><span className="nav-label">Today</span></button>
        <button type="button" aria-label={chat?'Hermes':'Home'} title={sidebarCollapsed?(chat?'Hermes':'Home'):undefined} aria-current={previewView==='home'?'page':undefined} className={`nav-item ${previewView === 'home' ? 'active' : ''}`} onClick={() => navigate('home')}><Icon name="hermes-mark-dark" size={22}/><span className="nav-label">{chat?'Hermes':'Home'}</span></button>
        <button type="button" aria-label="Inbox" title={sidebarCollapsed ? 'Inbox' : undefined} className={`nav-item ${previewView === 'inbox' ? 'active' : ''}`} onClick={() => navigate('inbox')}><Icon name="mail" size={22}/><span className="nav-label">Inbox</span></button>
        <button type="button" aria-label="Focus" title={sidebarCollapsed ? 'Focus' : undefined} className={`nav-item ${previewView === 'pomodoro' ? 'active' : ''}`} onClick={() => navigate('pomodoro')}><Icon name="timer" size={22}/><span className="nav-label">Focus</span></button>
        <button type="button" aria-label="Projects" title="Projects" className={`nav-item ${previewView === 'projects' ? 'active' : ''}`} onClick={()=>navigate('projects')}><Icon name="folder" size={22}/><span className="nav-label">Projects</span></button>
        <button type="button" aria-label="Tickets" title="Tickets" className={`nav-item ${previewView==='tickets'?'active':''}`} onClick={()=>navigate('tickets')}><Icon name="list" size={22}/><span className="nav-label">Tickets</span></button>
      </nav>
      <div className="sidebar-utilities">
      <button type="button" className={`nav-item settings-nav ${['settings','jira'].includes(previewView) ? 'active' : ''}`} aria-label="Settings" title="Settings" onClick={() => navigate('settings')}><Icon name="gear" size={22}/><span className="nav-label">Settings</span></button>
      <button className="sidebar-toggle" type="button" aria-label={sidebarCollapsed ? 'Expand sidebar' : 'Collapse sidebar'} aria-expanded={!sidebarCollapsed} onClick={() => setSidebarCollapsed((collapsed) => !collapsed)}>{sidebarCollapsed ? '›' : '‹'}</button>
      </div>
      <div className="sidebar-foot"><span className="status-dot" /> Workspace</div>
    </aside>
  )

  return (
    <>
      {import.meta.env.DEV && <DevToolbar view={previewView} sampleData={showSampleData} onViewChange={navigate} onSampleDataChange={setShowSampleData} />}
         <main className={`app-shell chat-navigation ${chatVisible?'chat-shell':''}`}>
          {sidebar}
          {chat&&<div className="chat-route" hidden={!chatVisible}><HermesChat key={chat.owner} access={chat} visible={chatVisible} onCreated={onHermesCreated} legacy={<TellHermes onCreated={onHermesCreated}/>}/></div>}
          {chatVisible?null:previewView==='jira'?<JiraConnections/>:previewView==='tickets'?<Tickets key={session?.owner} accounts={()=>navigate('jira')}/>:previewView === 'prices' ? <section className="content"><h1>Feature retired</h1><p>Price tracking is no longer available. Stored history is preserved; no checks are scheduled.</p></section> : previewView === 'projects' ? <Projects planner={planner}/> : previewView === 'settings' ? <Settings {...preferencesState} /> : previewView === 'inbox' ? (
            offlineSession?<section className="content"><h1>Inbox</h1><p>Connect to open Inbox.</p></section>:<Inbox mail={mail} />
          ) : previewView === 'pomodoro' ? (
            <PomodoroView />
          ) : (
            <section className="content" id="home">
              <header className="topbar"><div><p className="eyebrow">Personal workspace</p><h1>{preferencesState.preferences.name.trim() ? `${preferencesState.preferences.name.trim()}’s day` : 'Your day, at a glance.'}</h1></div><div className="date-chip">{formatDay(selectedDate)}</div></header>
              {previewView==='home'&&<TellHermes onCreated={onHermesCreated}/>}
              <div className="layout-grid">
                <section className="card calendar-card" aria-labelledby="calendar-heading">
                  <div className="section-heading"><div><p className="eyebrow">Planning</p><h2 id="calendar-heading">{formatMonth(month)}</h2></div><div className="calendar-actions"><button onClick={() => setMonth(new Date(month.getFullYear(), month.getMonth() - 1, 1))} aria-label="Previous month">←</button><button className="today-button" onClick={() => { const now = new Date(); now.setDate(1); setMonth(now); setFollowingToday(true);setSelectedDate(today()) }}>Today</button><button onClick={() => setMonth(new Date(month.getFullYear(), month.getMonth() + 1, 1))} aria-label="Next month">→</button></div></div>
                  <div className="weekdays">{['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'].map((day) => <span key={day}>{day}</span>)}</div>
                  <div className="calendar-grid">{days.map(({ date, day, current }) => <button key={date} className={`calendar-day ${current ? '' : 'outside'} ${date === selectedDate ? 'selected' : ''}`} onClick={() => {setFollowingToday(false);setSelectedDate(date)}} aria-pressed={date === selectedDate} aria-current={date === today() ? 'date' : undefined} aria-label={formatDay(date)}><span>{day}</span></button>)}</div>
                  <Schedule planner={planner} date={selectedDate} />
                </section>
                <section className="card tasks-card" aria-labelledby="tasks-heading">
                  <div className="section-heading"><div><p className="eyebrow">{formatDay(selectedDate)}</p><h2 id="tasks-heading">Daily plan</h2></div><span className="task-count">{selectedTasks.length+curatedCount}</span></div>
                  <form className="task-form" onSubmit={(event) => { event.preventDefault(); addTask() }}><label htmlFor="task-title">Task title</label><div className="form-row"><input id="task-title" value={title} onChange={(event) => setTitle(event.target.value)} placeholder="Add a daily action…" /><button type="submit" disabled={readError}>Add task</button></div></form>
                  <div className="task-filters"><div className="filter-tabs">{['All', 'Open', 'Important', 'Completed'].map(filter => <button key={filter} aria-pressed={taskFilter === filter} onClick={() => setTaskFilter(filter)}>{filter}</button>)}</div><input aria-label="Search tasks" placeholder="Search tasks" value={taskSearch} onChange={event => setTaskSearch(event.target.value)} /></div>
                  <div className="task-list">{planGroups.map(group=>(group[0].preparationId||group[0].assignmentStep)?<StudyCard key={group[0].preparationId??group[0].projectId} actions={group} planner={planner}/>:<ActionCard key={group[0].id} action={group[0]} planner={planner}/>)}{visibleTasks.length === 0 && planGroups.length === 0 ? <div className="empty-state"><span className="empty-icon">○</span><p>{selectedTasks.length+curatedCount ? 'No matching tasks' : planner.loadState==='loading'?'Loading tasks…':planner.loadState==='signed-out'?'Sign in to load generated tasks':planner.loadState==='offline'?'Unable to refresh tasks — showing cached data':planner.loadState==='storage-error'?'Task storage needs attention':'No tasks for this day'}</p><small>Start with one clear, achievable step.</small></div> : visibleTasks.map((task) => <article className={`task-card ${task.completed ? 'completed' : ''} ${task.sample ? 'sample' : ''}`} key={task.id}><div className="task-summary"><input type="checkbox" checked={task.completed} disabled={task.sample||readError||pendingTaskIds.has(task.id)} onChange={() => updateTask(task.id, { completed: !task.completed })} aria-label={`Complete ${task.title}`} /><button className="task-title" aria-expanded={expanded === task.id} onClick={() => setExpanded(expanded === task.id ? null : task.id)} aria-label={`${expanded === task.id ? 'Collapse' : 'Expand'} ${task.title}`}>{task.title}</button><span className="task-state">{!task.sample&&'Manual · '}{task.sample ? 'Sample' : pendingTaskIds.has(task.id) ? 'Saving…' : task.completed ? 'Completed' : task.important ? 'Important' : 'Open'}</span></div>{expanded === task.id && <div className="task-details"><div className="task-edit-grid"><label>Name<input aria-label={`${task.title} name`} key={task.title} defaultValue={task.title} disabled={task.sample||readError||pendingTaskIds.has(task.id)} onBlur={event => { if (event.target.value.trim()&&event.target.value!==task.title) updateTask(task.id, { title: event.target.value }) }} /></label></div><label className="priority-toggle"><input type="checkbox" checked={Boolean(task.important)} disabled={task.sample||readError||pendingTaskIds.has(task.id)} onChange={event => updateTask(task.id, { important: event.target.checked })} />Important</label><textarea aria-label={`${task.title} notes`} key={task.notes} defaultValue={task.notes} disabled={task.sample||readError||pendingTaskIds.has(task.id)} placeholder="Add context or notes" onBlur={(event) => {if(event.target.value!==task.notes)updateTask(task.id,{notes:event.target.value})}} /><button className="delete-task" disabled={task.sample||readError||pendingTaskIds.has(task.id)} onClick={() => { if(updateTask(task.id,{deleted:true}))setDeletedTask(task) }}>Delete task</button></div>}</article>)}</div>
                  {deletedTask&&serverTasks.confirmed.some(task=>task.id===deletedTask.id&&task.deleted)&&<div className="undo-message" role="status">Task removed. <button disabled={readError} onClick={()=>{if(updateTask(deletedTask.id,{deleted:false}))setDeletedTask(null)}}>Undo</button></div>}
                  {serverTasks.message&&<p role="status">{serverTasks.message}</p>}
                  {serverTasks.failed&&!failedDraft&&<button onClick={()=>setFailedDraft(serverTasks.failed!.task)}>Edit failed task</button>}
                  {failedDraft&&<form className="task-edit-grid" onSubmit={event=>{event.preventDefault();if(serverTasks.save(failedDraft))setFailedDraft(null)}}>
                    <label>Task title<input value={failedDraft.title} onChange={event=>setFailedDraft({...failedDraft,title:event.target.value})} required maxLength={240}/></label>
                    <label>Notes<textarea value={failedDraft.notes} onChange={event=>setFailedDraft({...failedDraft,notes:event.target.value})} maxLength={4000}/></label>
                    <button type="submit" disabled={readError}>Save task</button><button type="button" onClick={()=>setFailedDraft(null)}>Cancel</button>
                  </form>}
                  {legacyTasks.error&&<p role="alert">Previous device tasks could not be read. The original data is retained.</p>}
                  {serverTasks.ready&&legacyChanges.length>0&&<details><summary>Review previous device tasks</summary>{legacyChanges.map(task=><div key={task.id}><span>{task.title}{task.deleted?' (previous deletion)':''}</span>{!task.deleted&&<button disabled={readError||pendingTaskIds.has(task.id)} onClick={()=>serverTasks.save(task)}>Save this version</button>}</div>)}</details>}
                  {showSampleData && <p className="sample-note">Sample cards are temporary and cannot change your saved tasks.</p>}
                  {readError&&<p role="status">{!serverTasks.online||serverTasks.unavailable?'Connect to make changes':'Loading tasks…'}</p>}
                  {planner.loadState==='signed-out'&&<button className="primary-action" onClick={()=>navigate('login')}>Sign in</button>}
                   {unplacedActions.length>0&&<details className="rescheduling-details"><summary><span>Needs rescheduling</span><span className="rescheduling-count">{unplacedCount} {unplacedCount===1?'task':'tasks'}</span></summary><div className="rescheduling-content"><p>Unfinished tasks without a scheduled day. They stay saved until completed, dismissed, or rescheduled.</p>{unplacedGroups.length>0?<div className="rescheduling-list">{unplacedGroups.map(group=>(group[0].preparationId||group[0].assignmentStep)?<StudyCard key={group[0].preparationId??group[0].projectId} actions={group} planner={planner}/>:<ActionCard key={group[0].id} action={group[0]} planner={planner}/>)}</div>:<p className="rescheduling-empty">No unfinished tasks match the current filters.</p>}</div></details>}
                  <PlanControls planner={planner}/>
                </section>
              </div>
              {!offlineSession&&<EmailSummary mail={mail}/>}
            </section>
          )}
         </main>
    </>
  )
}

export default function App(){return <AuthGate><BrowserTimerProvider><Workspace/></BrowserTimerProvider></AuthGate>}
