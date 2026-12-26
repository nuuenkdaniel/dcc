import { DraftReview } from './Parts'
import { go } from './Parts'
import { Icon } from './TicketIcon'
import type { CSSProperties } from 'react'
import { PreparationPanel } from './PreparationPanel'
import type { Planner, Exam } from './usePlanner'
import { useState, useCallback, useRef, useEffect } from 'react'
import { CalendarEditor, type EditableEvent } from './CalendarEditor'
import { protectedFetch } from './auth'
import { pending, type Change } from './calendarOutbox'
import { useWorkspaceSession } from './workspaceSession'
import { useAutomaticRead, useWorkspaceWrites } from './workspaceWrites'
import { projectCalendarChanges, snapshotConfirmsChange, type CalendarEvent } from './calendarProjection'
type Calendar = { id: string; name: string; readOnly?: boolean }
type Event = Exam & CalendarEvent
export type Snapshot = {
  calendars: Calendar[]
  events: Event[]
  lastSuccess: string | null
  error?: string
  coverageStart?: string
  coverageEnd?: string
}
const empty: Snapshot = { calendars: [], events: [], lastSuccess: null }
export function Schedule({
  date,
  planner,
  onData,
  prepare,
}: {
  prepare?: boolean
  date: string
  planner: Planner
  onData?: (v: Snapshot) => void
}) {
  const session = useWorkspaceSession()
  const key = session?.owner ? `dcc.confirmed.calendar.${session.owner}` : null
  const [narrow, narrowTo] = useState(() => window.innerWidth <= 800)
  useEffect(() => {
    const change = () => narrowTo(window.innerWidth <= 800)
    window.addEventListener('resize', change)
    return () => window.removeEventListener('resize', change)
  }, [])
  const [now, tick] = useState(() => new Date())
  useEffect(() => {
    const t = setInterval(() => tick(new Date()), 60000)
    return () => clearInterval(t)
  }, [])
  const [editing, setEditing] = useState<{ hour?: number; event?: EditableEvent; draft?: Change } | null>(null)
  const [snapshot, setSnapshot] = useState<Snapshot>(() => {
    try {
      return key ? (JSON.parse(localStorage.getItem(key) ?? 'null') ?? empty) : empty
    } catch {
      return empty
    }
  })
  const ref = useRef(snapshot)
  const generation = useRef(0)
  const [status, setStatus] = useState('Loading schedule…')
  const [ready, setReady] = useState(false)
  const [oldDrafts, setOldDrafts] = useState<Awaited<ReturnType<typeof pending>>>([])
  useEffect(() => {
    if (!session?.owner || session.offline) return
    let mounted = true
    void pending()
      .then((items) => {
        if (mounted) setOldDrafts(items)
      })
      .catch(() => {})
    return () => {
      mounted = false
    }
  }, [session])
  const [hidden] = useState<string[]>(() => {
    try {
      const v = JSON.parse(localStorage.getItem('daymark.hidden-calendars') ?? '[]')
      return Array.isArray(v) ? v.filter((x) => typeof x === 'string') : []
    } catch {
      return []
    }
  })
  useEffect(
    () => onData?.({ ...snapshot, events: snapshot.events.filter((e) => !hidden.includes(e.calendarId)) }),
    [onData, snapshot, hidden],
  )
  const publish = useCallback(
    (data: Snapshot) => {
      if (session?.signal.aborted) return
      ref.current = data
      setSnapshot(data)
      try {
        if (key) localStorage.setItem(key, JSON.stringify(data))
      } catch {
        /* The current view remains available. */
      }
    },
    [key, session],
  )
  const refresh = useCallback(async () => {
    if (!key) return
    const id = ++generation.current
    try {
      const timeout = AbortSignal.timeout(12000)
      const r = await protectedFetch('/api/v1/calendar/snapshot', {
        signal: session ? AbortSignal.any([timeout, session.signal]) : timeout,
      })
      if (!r.ok) throw Error()
      const data: Snapshot = await r.json()
      if (id !== generation.current || session?.signal.aborted) return
      if (!Array.isArray(data.events) || !Array.isArray(data.calendars)) throw Error()
      publish(data)
      setStatus(data.error ?? '')
      setReady(true)
    } catch {
      if (id === generation.current && !session?.signal.aborted) {
        setStatus('Calendar connection unavailable')
        setReady(false)
      }
    }
  }, [key, publish, session])
  useAutomaticRead(() => void refresh(), ['dcc-hermes-created', 'dcc-calendar-actions-saved'])
  const [deleted, restore] = useState<Event>()
  useEffect(() => {
    if (!deleted) return
    const timer = setTimeout(() => restore(undefined), 6000)
    return () => clearTimeout(timer)
  }, [deleted])
  const writes = useWorkspaceWrites<Change>('calendar', (receipt) => {
    if (receipt.state === 'saved') {
      const event = receipt.event as Event | null | undefined
      const data = ref.current
      if (!event && receipt.previousEventId) restore(data.events.find((e) => e.id === receipt.previousEventId))
      publish({
        ...data,
        events: [
          ...data.events.filter((current) => current.id !== receipt.previousEventId && current.id !== event?.id),
          ...(event ? [event] : []),
        ],
      })
    }
    void refresh()
  })
  const writable = snapshot.calendars.filter((c) => !c.readOnly)
  const canWrite = ready && writes.online
  const submit = (change: Change) => canWrite && writes.submit(change.eventId ?? change.id, change, change.id)
  const pendingItems = writes.jobs.flatMap((job) => (job.payload ? [{ change: job.payload }] : []))
  const reopen = (draft: Change) => {
    const event = draft.eventId ? snapshot.events.find((item) => item.id === draft.eventId) : undefined
    if (draft.eventId && !event) {
      setStatus('The original event is unavailable. Your draft was retained.')
      return
    }
    setEditing({ event, draft })
  }
  const dayStart = new Date(`${date}T00:00:00`),
    dayEnd = new Date(dayStart)
  dayEnd.setDate(dayEnd.getDate() + 1)
  const projected = projectCalendarChanges(snapshot.events, pendingItems) as Event[]
  const events = projected
    .filter(
      (e) =>
        !hidden.includes(e.calendarId) &&
        (e.allDay
          ? e.start <= date && e.end > date
          : new Date(e.start) < dayEnd &&
            (new Date(e.end) > dayStart || (e.start === e.end && new Date(e.start) >= dayStart))),
    )
    .sort((a, b) => Number(b.allDay) - Number(a.allDay) || a.start.localeCompare(b.start))
  const covered =
    !snapshot.coverageStart ||
    !snapshot.coverageEnd ||
    (dayStart >= new Date(snapshot.coverageStart) && dayEnd <= new Date(snapshot.coverageEnd))
  const target = snapshot.events.find((e) => e.id === new URLSearchParams(location.search).get('event'))
  if (prepare)
    return target && planner.loadState !== 'loading' ? (
      <PreparationPanel key={target.id} planner={planner} event={target} onClose={() => go('/today')} />
    ) : (
      <div className="in">
        <button onClick={() => go('/today')}>Today</button>
        {ready && !target ? 'Event unavailable' : status || 'Loading…'}
      </div>
    )
  const times = layout(events, dayStart)
  const first = Math.min(8, ...times.map((t) => Math.floor(t.a))),
    last = Math.max(22, ...times.map((t) => Math.ceil(t.b)))
  const colour = (e: Event) => {
    const name = snapshot.calendars.find((c) => c.id === e.calendarId)?.name.toLowerCase()
    return 'var(--' + (name && ['personal', 'school', 'work', 'club'].includes(name) ? name : 'ac') + ')'
  }
  const show = (e: Event) => setEditing({ event: e })
  const item = (e: Event, style: CSSProperties = {}, compact = false) => (
    <button
      key={e.id}
      disabled={!!e.pendingMutationId}
      aria-label={e.title + ', ' + span(e, date)}
      className={'slot ' + (compact ? 'compact' : '')}
      style={{ ...style, '--event': colour(e) } as CSSProperties}
      onClick={() => show(e)}
    >
      <b>
        <i className="dot" />
        {e.title || 'Untitled event'}
      </b>
      <small>{e.pendingMutationId ? 'Saving…' : span(e, date)}</small>
      {!compact && e.location && <small>{e.location}</small>}
    </button>
  )
  return (
    <section className="tile stack timeline" aria-labelledby="schedule-heading">
      <div className="row">
        <h2 id="schedule-heading" style={{ marginRight: 'auto' }}>
          Schedule
        </h2>
        {writable.length > 0 && (
          <button
            className="text"
            aria-label="New event"
            disabled={!canWrite}
            onClick={() => setEditing({ hour: 15 })}
          >
            <Icon name="plus" />
            Event
          </button>
        )}
      </div>
      {deleted && (
        <div className="notice" role="status">
          Event deleted
          <button
            disabled={!canWrite}
            onClick={() => {
              const { title, calendarId, start, end, allDay, description, location } = deleted
              if (
                submit({ id: crypto.randomUUID(), title, calendarId, start, end, allDay, description, location })
              )
                restore(undefined)
            }}
          >
            Undo
          </button>
        </div>
      )}
      {editing && (
        <CalendarEditor
          date={date}
          calendars={snapshot.calendars}
          locked={!canWrite}
          hour={editing.hour}
          event={editing.event}
          draft={editing.draft}
          onClose={() => setEditing(null)}
          onSave={submit}
          prepare={() => go('/today/prepare?event=' + encodeURIComponent(editing.event!.id))}
        />
      )}
      {status || writes.message || writes.jobs.length ? (
        <p role="status">{writes.message || (writes.jobs.length ? 'Saving…' : status)}</p>
      ) : null}
      {writes.failed && (
        <button disabled={!canWrite} onClick={() => reopen(writes.failed!)}>
          Edit failed event
        </button>
      )}
      {oldDrafts.some((item) => !snapshotConfirmsChange(item, snapshot)) && (
        <DraftReview title="Previous calendar drafts">
          {oldDrafts
            .filter((item) => !snapshotConfirmsChange(item, snapshot))
            .map((item) => (
              <div key={item.change.id}>
                <span>{item.change.title}</span>
                {!item.awaitingConfirmation && item.change.operation !== 'delete' && (
                  <button disabled={!canWrite} onClick={() => reopen(item.change)}>
                    Review draft
                  </button>
                )}
              </div>
            ))}
        </DraftReview>
      )}

      {!covered ? (
        <p>This date is outside the synced calendar.</p>
      ) : (
        <>
          {narrow ? (
            <div className="agenda">
              {events.length ? (
                events.map((e) => (
                  <button
                    key={e.id}
                    className="agenda-event"
                    disabled={!!e.pendingMutationId}
                    onClick={() => show(e)}
                  >
                    <span>{span(e, date)}</span>
                    <i className="dot" style={{ background: colour(e) }} />
                    <span className="fill">
                      {e.title || 'Untitled event'}
                      <small>{e.pendingMutationId ? 'Saving…' : e.location}</small>
                    </span>
                  </button>
                ))
              ) : (
                <p>No visible events for this day.</p>
              )}
            </div>
          ) : (
            <div className="hours">
              {events.filter((e) => e.allDay).map((e) => item(e, { height: 32 }, true))}
              <div style={{ position: 'relative' }}>
                {Array.from({ length: last - first }, (_, i) => {
                  const hour = first + i,
                    name = (hour % 12 || 12) + (hour < 12 ? ' AM' : ' PM')
                  return (
                    <button
                      key={hour}
                      className="hour"
                      disabled={!canWrite || !writable.length}
                      aria-label={'Add an event at ' + name}
                      onClick={() => setEditing({ hour })}
                    >
                      <span>{name}</span>
                      <i />
                    </button>
                  )
                })}
                <div className="slots">
                  {times.map((t) =>
                    item(
                      t.e,
                      {
                        left: (100 * t.col) / t.count + '%',
                        width: 'calc(' + 100 / t.count + '% - 4px)',
                        top: (t.a - first) * 52 + 1,
                        height: Math.max(24, (t.b - t.a) * 52 - 2),
                      },
                      t.b - t.a < 0.75,
                    ),
                  )}
                  {now >= dayStart && now < dayEnd && now.getHours() >= first && now.getHours() < last && (
                    <i className="now" style={{ top: (now.getHours() + now.getMinutes() / 60 - first) * 52 }} />
                  )}
                </div>
              </div>
            </div>
          )}
        </>
      )}
    </section>
  )
}
function span(e: Event, date: string) {
  if (e.allDay) return 'All day'
  const time = (s: string) => {
    const d = new Date(s)
    return d.toLocaleString('en-US', {
      ...(d.toLocaleDateString('en-CA') !== date ? { month: 'short', day: 'numeric' } : {}),
      hour: 'numeric',
      minute: '2-digit',
    })
  }
  const a = time(e.start),
    b = time(e.end)
  return (a.slice(-2) === b.slice(-2) ? a.slice(0, -3) : a) + ' to ' + b
}
export function layout<T extends CalendarEvent>(events: T[], day: Date) {
  const hour = (s: string) => {
    const d = new Date(s)
    return d < day ? 0 : d.toDateString() !== day.toDateString() ? 24 : d.getHours() + d.getMinutes() / 60
  }
  const list = events
    .filter((e) => !e.allDay)
    .map((e) => ({ e, a: hour(e.start), b: hour(e.end), col: 0, count: 1 }))
    .sort((a, b) => a.a - b.a)
  let group: typeof list = [],
    ends: number[] = []
  for (const t of list) {
    if (ends.every((end) => end <= t.a)) {
      group = []
      ends = []
    }
    const free = ends.findIndex((end) => end <= t.a)
    t.col = free < 0 ? ends.length : free
    ends[t.col] = Math.max(t.b, t.a + 24 / 52)
    group.push(t)
    for (const member of group) member.count = ends.length
  }
  return list
}
