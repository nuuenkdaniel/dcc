import { PomodoroView } from './Focus'
export { PomodoroView } from './Focus'
import { Schedule } from './Schedule'
import { Today } from './Today'
import { Mark } from './Mark'
import { JiraConnections } from './JiraConnections'
import { Tickets } from './Tickets'
import { Icon } from './TicketIcon'
import { useServerTasks } from './useServerTasks'
import { useWorkspaceSession } from './workspaceSession'
import { TellHermes } from './TellHermes'
import { HermesChat, type HermesScope } from './HermesChat'
import { useHermesChatAccess } from './useHermesChatAccess'
import { useMail } from './useMail'
import { usePlanner } from './usePlanner'
import { Projects } from './Projects'
import { useEffect, useState } from 'react'
import './App.css'
import { AuthGate } from './AuthGate'
import { Inbox } from './Inbox'
import { Settings } from './Settings'
import { usePreferences } from './usePreferences'
import { BrowserTimerProvider } from './browserTimer'
import { LogoutAction } from './LogoutAction'

type PreviewView =
  | 'prepare'
  | 'jira'
  | 'tickets'
  | 'home'
  | 'today'
  | 'inbox'
  | 'pomodoro'
  | 'login'
  | 'settings'
  | 'projects'
  | 'prices'

const VIEW_PATHS: Record<PreviewView, string> = {
  prepare: '/today/prepare',
  home: '/hermes',
  today: '/today',
  projects: '/projects',
  tickets: '/tickets',
  jira: '/settings/jira',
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

function DevToolbar({
  view,
  sampleData,
  onViewChange,
  onSampleDataChange,
}: {
  view: PreviewView
  sampleData: boolean
  onViewChange: (view: PreviewView) => void
  onSampleDataChange: (enabled: boolean) => void
}) {
  return (
    <div className="dev-toolbar" role="toolbar" aria-label="Development tools">
      <div className="dev-toolbar-inner">
        <strong>
          <span aria-hidden="true">◇</span> Development
        </strong>
        <div className="dev-view-switcher" aria-label="Preview view">
          {(['today', 'inbox', 'pomodoro'] as const).map((option) => (
            <button
              key={option}
              type="button"
              aria-label={`${option[0].toUpperCase()}${option.slice(1)} view`}
              aria-pressed={view === option}
              onClick={() => onViewChange(option)}
            >
              {option[0].toUpperCase()}
              {option.slice(1)}
            </button>
          ))}
        </div>
        <label className="dev-toggle">
          <input
            type="checkbox"
            checked={sampleData}
            onChange={(event) => onSampleDataChange(event.target.checked)}
          />
          <span>Sample data</span>
        </label>
        <span className="dev-note">Development only · performs a real logout</span>
        <LogoutAction className="dev-logout" label="Sign out / test login" />
      </div>
    </div>
  )
}

export function Workspace() {
  const [previewView, setPreviewView] = useState<PreviewView>(() => viewFromPath(window.location.pathname))
  const session = useWorkspaceSession()
  const offlineSession = session?.offline === true
  const chat = useHermesChatAccess(offlineSession ? null : (session?.owner ?? null))
  const chatVisible = !!chat && previewView === 'home'
  const mail = useMail(
    !offlineSession && (previewView === 'today' || (previewView === 'home' && !chat) || previewView === 'inbox'),
  )
  const preferencesState = usePreferences()
  const planner = usePlanner()
  const serverTasks = useServerTasks()
  const [showSampleData, setShowSampleData] = useState(false)
  const [sidebarCollapsed, setSidebarCollapsed] = useState(() => localStorage.getItem('dcc.fold') === 'true')

  const navigate = (view: PreviewView) => {
    const path = VIEW_PATHS[view]
    if (window.location.pathname + window.location.search !== path) {
      window.history.pushState({}, '', path)
      window.dispatchEvent(new PopStateEvent('popstate'))
    }
    setPreviewView(view)
  }

  useEffect(() => {
    const followHistory = () => setPreviewView(viewFromPath(window.location.pathname))
    window.addEventListener('popstate', followHistory)
    return () => window.removeEventListener('popstate', followHistory)
  }, [])

  const onHermesCreated = (scope?: HermesScope) => {
    if (scope !== 'calendar') void planner.sync(true)
    window.dispatchEvent(
      new Event(
        scope === 'tasks'
          ? 'dcc-task-actions-applied'
          : scope === 'projects'
            ? 'dcc-project-actions-applied'
            : scope === 'calendar'
              ? 'dcc-calendar-actions-saved'
              : 'dcc-hermes-created',
      ),
    )
  }

  const name = preferencesState.preferences.name.trim() || 'Workspace'
  const items: [PreviewView, string, string][] = [
    ['today', 'Today', 'sun'],
    ['home', 'Hermes', ''],
    ['inbox', 'Inbox', 'mail'],
    ['pomodoro', 'Focus', 'timer'],
    ['projects', 'Projects', 'folder'],
    ['tickets', 'Tickets', 'list'],
    ['settings', 'Settings', 'gear'],
  ]
  const sidebar = (
    <aside className="side" data-slim={sidebarCollapsed}>
      <nav aria-label="Main navigation">
        {items.map(([id, label, icon]) => (
          <a
            key={id}
            href={VIEW_PATHS[id]}
            className="item"
            title={label}
            aria-label={label}
            aria-current={
              previewView === id ||
              (id === 'today' && previewView === 'prepare') ||
              (id === 'settings' && previewView === 'jira')
                ? 'page'
                : undefined
            }
            onClick={(e) => {
              if (e.metaKey || e.ctrlKey || e.altKey || e.shiftKey) return
              e.preventDefault()
              navigate(id)
            }}
          >
            {icon ? <Icon name={icon} size={22} /> : <Mark />}
            <span className="lb">{label}</span>
          </a>
        ))}
      </nav>
      <div className="foot">
        <b>{name[0].toUpperCase()}</b>
        <div className="lb">
          <b>{name}</b>
          <span className={offlineSession ? 'disconnected' : undefined}>{offlineSession ? 'Offline' : 'Connected'}</span>
        </div>
        <button
          className="fold"
          aria-label={sidebarCollapsed ? 'Show menu names' : 'Hide menu names'}
          onClick={() => {
            setSidebarCollapsed(!sidebarCollapsed)
            try {
              localStorage.setItem('dcc.fold', String(!sidebarCollapsed))
            } catch {
              /* optional preference */
            }
          }}
        >
          <Icon name={sidebarCollapsed ? 'next' : 'back'} />
        </button>
      </div>
    </aside>
  )

  return (
    <>
      {import.meta.env.DEV && (
        <DevToolbar
          view={previewView}
          sampleData={showSampleData}
          onViewChange={navigate}
          onSampleDataChange={setShowSampleData}
        />
      )}
      <main className={`app-shell chat-navigation ${chatVisible ? 'chat-shell' : ''}`}>
        {sidebar}
        {offlineSession && (
          <div className="offline banner" role="status">
            <Icon name="cloud" size={20} />
            <span className="fill">You’re offline. This is your last saved copy. Connect to make changes.</span>
            <button onClick={() => window.dispatchEvent(new Event('online'))}>Try again</button>
          </div>
        )}
        {chat && (
          <div className="chat-route" hidden={!chatVisible}>
            <HermesChat
              key={chat.owner}
              access={chat}
              visible={chatVisible}
              onCreated={onHermesCreated}
              legacy={<TellHermes onCreated={onHermesCreated} />}
            />
          </div>
        )}
        {chatVisible ? null : previewView === 'prepare' ? (
          <Schedule date={new Date().toLocaleDateString('en-CA')} planner={planner} prepare />
        ) : previewView === 'jira' ? (
          <JiraConnections />
        ) : previewView === 'tickets' ? (
          <Tickets key={session?.owner} accounts={() => navigate('jira')} />
        ) : previewView === 'prices' ? (
          <section className="content">
            <h1>Feature retired</h1>
            <p>Price tracking is no longer available. Stored history is preserved; no checks are scheduled.</p>
          </section>
        ) : previewView === 'projects' ? (
          <Projects planner={planner} />
        ) : previewView === 'settings' ? (
          <Settings {...preferencesState} />
        ) : previewView === 'inbox' ? (
          offlineSession ? (
            <section className="content">
              <h1>Inbox</h1>
              <p>Connect to open Inbox.</p>
            </section>
          ) : (
            <Inbox mail={mail} />
          )
        ) : previewView === 'pomodoro' ? (
          <PomodoroView />
        ) : (
          <Today
            planner={planner}
            serverTasks={serverTasks}
            mail={!offlineSession || mail.snapshot.briefing.length ? mail : undefined}
            showSampleData={showSampleData}
          >
            {previewView === 'home' && <TellHermes onCreated={onHermesCreated} />}
          </Today>
        )}
      </main>
    </>
  )
}

export default function App() {
  return (
    <AuthGate>
      <BrowserTimerProvider>
        <Workspace />
      </BrowserTimerProvider>
    </AuthGate>
  )
}
