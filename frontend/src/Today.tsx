import { TaskRow, TaskDialog } from './Tasks'
import { useEffect, useState, type ReactNode } from 'react'
import { Schedule, type Snapshot } from './Schedule'
import { type Action, type Planner, visibleActionGroups } from './usePlanner'
import type { useServerTasks } from './useServerTasks'
import type { MailState } from './useMail'
import { EmailSummary } from './EmailSummary'
import { equalSharedTask, validSharedTask } from './sharedTasks'
import { Header, Panel, Switcher, Round, go } from './Parts'
import { Icon } from './TicketIcon'
import { PlanControls } from './PlannerStatus'
import './today.css'
type Task = {
  id: string
  title: string
  date: string
  notes: string
  completed: boolean
  sample?: boolean
  important?: boolean
  deleted?: boolean
}
const STORAGE_KEY = 'productivity-app.tasks.v1'
const localDate = (date: Date) =>
  `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
const today = () => localDate(new Date())
const formatMonth = (date: Date) => new Intl.DateTimeFormat('en', { month: 'long', year: 'numeric' }).format(date)
const formatDay = (date: string) =>
  new Intl.DateTimeFormat('en', { weekday: 'long', month: 'long', day: 'numeric' }).format(
    new Date(`${date}T12:00:00`),
  )
const readTasks = (): { tasks: Task[]; error: boolean } => {
  try {
    const parsed = JSON.parse(window.localStorage.getItem(STORAGE_KEY) ?? '[]')
    if (
      !Array.isArray(parsed) ||
      !parsed.every(validSharedTask) ||
      new Set(parsed.map((task) => task.id)).size !== parsed.length
    )
      return { tasks: [], error: true }
    return { tasks: parsed, error: false }
  } catch {
    return { tasks: [], error: true }
  }
}

function sampleTasks(date: string): Task[] {
  return [
    {
      id: 'sample-calendar',
      title: 'Review calendar integration',
      date,
      notes: 'Confirm the calendar states and event layout.',
      completed: false,
      sample: true,
    },
    {
      id: 'sample-study',
      title: 'Study session · operating systems',
      date,
      notes: '45 minutes · review scheduling notes and practice questions.',
      completed: true,
      sample: true,
    },
  ]
}

export function Today({
  planner: p,
  serverTasks,
  mail,
  showSampleData,
  children,
}: {
  planner: Planner
  serverTasks: ReturnType<typeof useServerTasks>
  mail?: MailState
  showSampleData: boolean
  children?: ReactNode
}) {
  const tasks: Task[] = serverTasks.tasks
  const [legacyTasks] = useState(readTasks)
  const [legacyBase] = useState(() => {
    try {
      const value: unknown = JSON.parse(localStorage.getItem('dcc.manual-tasks.base.v1') ?? '[]')
      return Array.isArray(value) ? value.filter(validSharedTask) : []
    } catch {
      return []
    }
  })
  const legacyChanges = legacyTasks.tasks.filter(
    (task) =>
      !equalSharedTask(
        task,
        legacyBase.find((base) => base.id === task.id),
      ) &&
      !equalSharedTask(
        task,
        serverTasks.confirmed.find((remote) => remote.id === task.id),
      ),
  )
  const readError = !serverTasks.online || !serverTasks.ready || serverTasks.unavailable
  const pendingTaskIds = new Set(serverTasks.jobs.map((job) => job.watch.key))
  const [selectedDate, setSelectedDate] = useState(today)
  const [followingToday, setFollowingToday] = useState(true)
  useEffect(() => {
    if (!followingToday) return
    const update = () => {
      const day = today()
      setSelectedDate((previous) => {
        if (previous !== day) {
          setMonth(false)
        }
        return day
      })
    }
    const timer = setInterval(update, 30000)
    window.addEventListener('focus', update)
    document.addEventListener('visibilitychange', update)
    return () => {
      clearInterval(timer)
      window.removeEventListener('focus', update)
      document.removeEventListener('visibilitychange', update)
    }
  }, [followingToday])
  const [title, setTitle] = useState('')
  const addTask = () => {
    const clean = title.trim()
    if (!clean || readError) return
    if (
      serverTasks.save({ id: crypto.randomUUID(), title: clean, date: selectedDate, notes: '', completed: false })
    )
      setTitle('')
  }

  const [month, setMonth] = useState(false),
    [snapshot, setSnapshot] = useState<Snapshot>(),
    [filter, setFilter] = useState('All'),
    [search, setSearch] = useState('')
  const [review, R] = useState(false)
  const [baseVersion, base] = useState<number>()
  const [edit, setEdit] = useState<Task | Action>(),
    [undo, setUndo] = useState<Task | Action>(),
    [waiting, wait] = useState<string[]>([])
  useEffect(() => {
    if (!undo) return
    const timer = setTimeout(() => setUndo(undefined), 6000)
    return () => clearTimeout(timer)
  }, [undo])
  const pick = (day: string) => {
    setFollowingToday(day === today())
    setSelectedDate(day)
  }
  const dt = new Date(selectedDate + 'T12:00:00')
  const first = new Date(dt)
  if (month) first.setDate(1)
  first.setDate(first.getDate() - ((first.getDay() + 6) % 7))
  const days = Array.from(
    {
      length: month
        ? 7 *
          Math.ceil(
            (((new Date(dt.getFullYear(), dt.getMonth(), 1).getDay() + 6) % 7) +
              new Date(dt.getFullYear(), dt.getMonth() + 1, 0).getDate()) /
              7,
          )
        : 7,
    },
    (_, i) => new Date(first.getFullYear(), first.getMonth(), first.getDate() + i, 12),
  )
  const shift = (n: number) =>
    pick(
      localDate(
        month
          ? new Date(
              dt.getFullYear(),
              dt.getMonth() + n,
              Math.min(dt.getDate(), new Date(dt.getFullYear(), dt.getMonth() + n + 1, 0).getDate()),
            )
          : new Date(dt.getFullYear(), dt.getMonth(), dt.getDate() + 7 * n),
      ),
    )
  const events = (d: string) =>
    snapshot?.events.filter((e) =>
      e.allDay
        ? e.start <= d && e.end > d
        : localDate(new Date(e.start)) <= d &&
          localDate(new Date(Math.max(+new Date(e.start), +new Date(e.end) - 1))) >= d,
    ) ?? []
  const count = events(selectedDate).length
  const dayTasks = [
    ...tasks.filter((t) => !t.deleted),
    ...(showSampleData ? sampleTasks(selectedDate) : []),
    ...p.actions.filter((a) => !a.dismissed && !a.needsRescheduling),
  ].filter((t) => t.date === selectedDate)
  const done = dayTasks.filter((t) => t.completed).length
  const matches = (t: Task) =>
    [t.title, t.notes].join(' ').toLowerCase().includes(search.toLowerCase()) &&
    (filter === 'All' ||
      (filter === 'Open' && !t.completed) ||
      (filter === 'Starred' && t.important) ||
      (filter === 'Done' && t.completed) ||
      waiting.includes(t.id))
  const grouped = (t: Task | Action) => 'projectId' in t && (t.preparationId || t.assignmentStep)
  const order = (t: Task) => +Boolean(t.completed && !waiting.includes(t.id)) * 2 - Number(!!t.important)
  const plain = dayTasks.filter((t) => !grouped(t) && matches(t)).sort((a, b) => order(a) - order(b))
  const groups = visibleActionGroups(
    p,
    p.actions.filter(
      (a) =>
        a.date === selectedDate && !a.dismissed && !a.needsRescheduling && (a.preparationId || a.assignmentStep),
    ),
    'All',
    search,
  )
    .map((g) => g.filter((t) => matches(t) || filter === 'All'))
    .filter((g) => g.length)
  const needs = p.actions.filter((a) => a.needsRescheduling && !a.completed && !a.dismissed && matches(a))
  const lock = (t: Task | Action) =>
    'projectId' in t ? p.disabled || p.pendingIds.has(t.id) : readError || !!t.sample || pendingTaskIds.has(t.id)
  const save = (t: Task | Action) => ('projectId' in t ? p.save('action', t) : serverTasks.save(t))
  function row(t: Task | Action, step = false, late = false) {
    const project = 'projectId' in t ? p.projects.find((x) => x.id === t.projectId) : undefined
    return (
      <TaskRow
        key={t.id}
        task={t}
        disabled={lock(t)}
        pending={pendingTaskIds.has(t.id) || p.pendingIds.has(t.id)}
        edit={() => {
          base(p.versionOf(t.id))
          setEdit(t)
        }}
        save={(next) => {
          if (t.completed !== next.completed) {
            wait((prev) => [...prev, t.id])
            setTimeout(() => wait((prev) => prev.filter((id) => id !== t.id)), 400)
          }
          return save(next)
        }}
        project={step ? undefined : project}
        step={step}
        place={
          late && 'projectId' in t
            ? () => {
                if (
                  save({
                    ...t,
                    date: new Date().toLocaleDateString('en-CA', { timeZone: 'America/New_York' }),
                    needsRescheduling: false,
                  })
                )
                  setUndo(t)
              }
            : undefined
        }
      />
    )
  }
  const now = selectedDate === today()
  return (
    <section className="in today" id="home">
      <Header
        title={dt.toLocaleDateString('en-US', { weekday: 'long' })}
        line={
          dt.toLocaleDateString('en-US', { month: 'long', day: 'numeric' }) +
          ' · ' +
          count +
          ' event' +
          (count === 1 ? '' : 's') +
          ', ' +
          (dayTasks.length - done) +
          ' open task' +
          (dayTasks.length - done === 1 ? '' : 's')
        }
      />
      {children}
      <section className="picker tile" aria-label="Pick a day">
        <div className="row wrap">
          <h2 style={{ fontSize: 15, marginRight: 'auto' }}>
            {month
              ? formatMonth(dt)
              : short(first) +
                ' to ' +
                (days[6].getMonth() === first.getMonth() ? days[6].getDate() : short(days[6]))}
          </h2>
          {!now && (
            <button className="text" onClick={() => pick(today())}>
              Today
            </button>
          )}
          <button className="text" onClick={() => setMonth(!month)}>
            <Icon name="cal" />
            {month ? 'Week' : 'Month'}
          </button>
          <Round icon="back" label={'Previous ' + (month ? 'month' : 'week')} onClick={() => shift(-1)} />
          <Round icon="next" label={'Next ' + (month ? 'month' : 'week')} onClick={() => shift(1)} />
        </div>
        <div className={'day-grid ' + (month ? 'month' : '')}>
          {month && ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'].map((d) => <span key={d}>{d}</span>)}
          {days.map((d) => {
            const key = localDate(d),
              es = events(key)
            return (
              <button
                key={key}
                className={'calendar-day ' + (d.getMonth() !== dt.getMonth() ? 'outside' : '')}
                aria-label={formatDay(key) + ', ' + es.length + ' event' + (es.length === 1 ? '' : 's')}
                aria-pressed={key === selectedDate}
                aria-current={key === today() ? 'date' : undefined}
                onClick={() => pick(key)}
              >
                {!month && <span>{d.toLocaleString('en-US', { weekday: 'short' })}</span>}
                <b>{d.getDate()}</b>
                <i>
                  {es.slice(0, 3).map((e) => (
                    <i
                      key={e.id}
                      style={{
                        background: category(snapshot?.calendars.find((c) => c.id === e.calendarId)?.name),
                      }}
                    />
                  ))}
                </i>
              </button>
            )
          })}
        </div>
      </section>
      <div className="cols today-columns">
        <section className="grow3 stack task-area">
          <section className="stack task-controls">
            <div className="row section-title">
              <h2>Tasks</h2>
              <span>
                {done} of {dayTasks.length} done
              </span>
            </div>
            <form
              className="row add-row"
              onSubmit={(e) => {
                e.preventDefault()
                addTask()
              }}
            >
              <Icon name="plus" size={20} />
              <input
                id="task-title"
                aria-label="Add a task for this day"
                maxLength={240}
                placeholder="Add a task for this day"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
              />
              <button className="text" disabled={readError}>
                Add
              </button>
            </form>
            <div className="row task-filters-new">
              <Switcher options={['All', 'Open', 'Starred', 'Done']} value={filter} change={setFilter} />
              <div className="row find fill">
                <Icon name="search" size={20} />
                <input
                  aria-label="Find a task"
                  placeholder="Find a task"
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                />
              </div>
            </div>
          </section>
          {plain.length > 0 && <div className="task-list-new">{plain.map((t) => row(t))}</div>}
          {!plain.length && !groups.length && (
            <p className="mu">
              {p.loadState === 'loading' || !serverTasks.ready
                ? 'Loading…'
                : dayTasks.length
                  ? 'No matching tasks'
                  : 'No tasks for this day'}
            </p>
          )}
          {groups.map((g) => (
            <Study key={g[0].preparationId || g[0].projectId} group={g} planner={p}>
              {g.map((t) => row(t, true))}
            </Study>
          ))}
          {now && needs.length > 0 && (
            <section>
              <div className="row" style={{ minHeight: 44 }}>
                <h2 style={{ fontSize: 15 }}>Needs a day</h2>
                <span className="mu">{needs.length}</span>
              </div>
              {needs.map((t) => row(t, false, true))}
            </section>
          )}
          {now && mail && <EmailSummary mail={mail} />}
          {serverTasks.message && <p role="status">{serverTasks.message}</p>}
          {p.failed?.kind === 'action' && (
            <button
              onClick={() => {
                base(p.versionOf(p.failed!.data.id))
                setEdit(p.failed!.data as Action)
              }}
            >
              Edit failed task
            </button>
          )}
          {serverTasks.failed && (
            <button onClick={() => setEdit(serverTasks.failed!.task)}>Edit failed task</button>
          )}
          {legacyTasks.error && (
            <p role="alert">Previous device tasks could not be read. The original data is retained.</p>
          )}
          {serverTasks.ready && legacyChanges.length > 0 && (
            <>
              <div className="banner">
                Some changes on this device were never saved<button onClick={() => R(true)}>Review</button>
              </div>
              {review && (
                <Panel title="Review previous device tasks" close={() => R(false)}>
                  {legacyChanges.map((t) => (
                    <div key={t.id}>
                      {t.title}
                      {t.deleted ? (
                        ' (previous deletion)'
                      ) : (
                        <button disabled={lock(t)} onClick={() => save(t)}>
                          Save this version
                        </button>
                      )}
                    </div>
                  ))}
                </Panel>
              )}
            </>
          )}
          {showSampleData && <p>Sample cards are temporary and cannot change your saved tasks.</p>}
          {p.status.error && (
            <div role="alert" className="banner bad">
              {p.status.error}
              <button onClick={() => p.refresh()} disabled={p.disabled || p.status.requested}>
                Plan today again
              </button>
            </div>
          )}
          <PlanControls planner={p} />
        </section>
        <div className="grow2 schedule-wrap">
          <Schedule planner={p} date={selectedDate} onData={setSnapshot} />
        </div>
      </div>
      {edit && (
        <TaskDialog
          task={edit}
          disabled={lock(edit)}
          close={() => setEdit(undefined)}
          save={(t, remove) => {
            if ('projectId' in t ? p.save('action', t, baseVersion) : save(t)) {
              if (remove) setUndo(edit)
              setEdit(undefined)
            }
          }}
        />
      )}
      {undo && (
        <div className="notice" role="status">
          {'needsRescheduling' in undo && undo.needsRescheduling ? 'Moved to today' : 'Task removed'}
          <button
            disabled={lock(undo)}
            onClick={() => {
              if (save('projectId' in undo ? undo : { ...undo, deleted: false })) setUndo(undefined)
            }}
          >
            Undo
          </button>
        </div>
      )}
    </section>
  )
}
function short(d: Date) {
  return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric' })
}
function category(name = '') {
  const c = name.toLowerCase()
  return 'var(--' + (['school', 'personal', 'club', 'work'].includes(c) ? c : 'ac') + ')'
}
function Study({ group, planner: p, children }: { group: Action[]; planner: Planner; children: ReactNode }) {
  const [open, toggle] = useState(true),
    [busy, setBusy] = useState(false)
  const prep = p.preparations.find((x) => x.id === group[0].preparationId),
    project = p.projects.find((x) => x.id === group[0].projectId)
  const date = prep?.event?.start || project?.deadline
  const count = group.filter((t) => t.completed).length
  return (
    <section className="tile study">
      <button className="row" aria-expanded={open} onClick={() => toggle(!open)}>
        <span className="fill">
          <b>{prep?.title || project?.title}</b>
          <small>
            {date &&
              new Date(date.length === 10 ? date + 'T12:00' : date).toLocaleDateString('en-US', {
                weekday: 'short',
                month: 'short',
                day: 'numeric',
              }) + ' · '}
            {group.reduce((n, t) => n + (t.completed ? 0 : t.minutes), 0)} min left
          </small>
        </span>
        <small>
          {count} of {group.length}
        </small>
        <Icon name={open ? 'up' : 'down'} />
      </button>
      <div className="study-track">
        <div style={{ width: (100 * count) / group.length + '%' }} />
      </div>
      {open && (
        <>
          {children}
          <div className="row wrap">
            {prep?.event && (
              <button
                className="text"
                onClick={() => go('/today/prepare?event=' + encodeURIComponent(prep.event.id))}
              >
                Edit study plan
              </button>
            )}
            <button
              className="text"
              disabled={busy || p.disabled || p.status.requested}
              onClick={async () => {
                setBusy(true)
                try {
                  await p.refresh()
                } finally {
                  setBusy(false)
                }
              }}
            >
              {busy ? 'Requesting…' : p.status.requested ? 'Planning queued…' : 'Plan today again'}
            </button>
            {p.status.summary && (
              <details>
                <summary>Why this plan</summary>
                {p.status.summary}
              </details>
            )}
          </div>
        </>
      )}
    </section>
  )
}
