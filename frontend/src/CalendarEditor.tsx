import { useRef, useState } from 'react'
import { Icon } from './TicketIcon'
import { Panel, Toggle, More } from './Parts'
import type { Change } from './calendarOutbox'
export type EditableEvent = {
  id: string
  calendarId: string
  etag?: string
  title: string
  start: string
  end: string
  allDay: boolean
  description: string
  location: string
  attendees?: unknown[]
}
export function addDays(day: string, n: number) {
  const d = new Date(day + 'T00:00Z')
  d.setUTCDate(d.getUTCDate() + n)
  return d.toISOString().slice(0, 10)
}
function local(value: string) {
  const d = new Date(value)
  return new Date(+d - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16)
}
export function CalendarEditor({
  date,
  calendars,
  event,
  draft,
  onClose,
  onSave,
  prepare,
  hour = 9,
  locked,
}: {
  date: string
  calendars: { id: string; name: string; readOnly?: boolean }[]
  event?: EditableEvent
  draft?: Change
  onClose: () => void
  onSave: (change: Change) => boolean
  prepare?: () => void
  hour?: number
  locked?: boolean
}) {
  const src = draft ?? event,
    ro = locked || calendars.some((c) => c.id === event?.calendarId && c.readOnly)
  const init = (end: boolean) =>
    src
      ? src.allDay
        ? addDays(src[end ? 'end' : 'start'].slice(0, 10), end ? -1 : 0) + 'T' + (end ? '10' : '09') + ':00'
        : local(src[end ? 'end' : 'start'])
      : local(new Date(new Date(date + 'T00:00').setHours(hour + Number(end))).toISOString())
  const [start, S] = useState(() => init(false)),
    [end, E] = useState(() => init(true)),
    [all, A] = useState(!!src?.allDay)
  const [title, T] = useState(src?.title ?? ''),
    [place, L] = useState(src?.location ?? ''),
    [notes, N] = useState(src?.description ?? ''),
    [calendar, C] = useState(src?.calendarId ?? calendars.find((c) => !c.readOnly)?.id ?? '')
  const [more, M] = useState(false),
    [confirming, D] = useState(false),
    [error, B] = useState(''),
    [dirty, F] = useState(false)
  const school = calendars.find((c) => c.id === calendar)?.name.toLowerCase() === 'school'
  const day = start.slice(0, 10),
    last = end.slice(0, 10)
  const lastValidStart = useRef(start)
  function moveStart(next: string) {
    S(next)
    if (!Number.isFinite(Date.parse(next))) return
    const previous = lastValidStart.current
    lastValidStart.current = next
    if (all && last) {
      const days = (Date.parse(next.slice(0, 10)) - Date.parse(previous.slice(0, 10))) / 86400000
      E(addDays(last, days) + end.slice(10))
    } else if (Number.isFinite(Date.parse(end))) {
      E(local(new Date(Date.parse(end) + Date.parse(next) - Date.parse(previous)).toISOString()))
    }
  }
  const close = () => {
    if (!dirty || confirm('Discard changes?')) onClose()
  }
  function save(del = false) {
    if (
      !day ||
      !last ||
      (!all && (!start.slice(11) || !end.slice(11))) ||
      (all ? last < day : !(new Date(end) > new Date(start)))
    ) {
      B('End must be after start.')
      M(true)
      return
    }
    const change: Change = {
      id: crypto.randomUUID(),
      ...(del ? { operation: 'delete' } : {}),
      calendarId: calendar,
      title,
      start: all ? day : new Date(start).toISOString(),
      end: all ? addDays(last, 1) : new Date(end).toISOString(),
      allDay: all,
      description: notes,
      location: place,
      ...(event ? { eventId: event.id, etag: event.etag ?? '' } : {}),
    }
    if (onSave(change)) onClose()
    else B('Connect to save, or wait for this event’s current save.')
  }
  return (
    <Panel title={event ? 'Edit event' : 'New event'} close={close}>
      <form
        className="stack event-form"
        onChange={() => F(true)}
        onSubmit={(e) => {
          e.preventDefault()
          if (!ro && !confirming) save()
        }}
      >
        <fieldset disabled={ro} className="stack">
          <label>
            Title
            <input
              required
              maxLength={500}
              value={title}
              placeholder="What’s happening?"
              onChange={(e) => T(e.target.value)}
            />
          </label>
          <label>
            Date
            <input
              type="date"
              required
              value={day}
              onChange={(e) => {
                moveStart(e.target.value + start.slice(10))
              }}
            />
          </label>
          {!all && (
            <div className="row wrap">
              <label className="fill">
                Starts
                <input
                  required
                  type="time"
                  value={start.slice(11)}
                  onChange={(e) => moveStart(day + 'T' + e.target.value)}
                />
              </label>
              <label className="fill">
                Ends
                <input
                  required
                  type="time"
                  value={end.slice(11)}
                  onChange={(e) => E(last + 'T' + e.target.value)}
                />
              </label>
            </div>
          )}
          <div className="caption">
            Calendar
            <div className="row wrap">
              {calendars
                .filter((c) => !c.readOnly || c.id === calendar)
                .map((c) => (
                  <button
                    key={c.id}
                    type="button"
                    className="chip"
                    disabled={!!event}
                    aria-pressed={c.id === calendar}
                    onClick={() => {
                      C(c.id)
                      F(true)
                    }}
                  >
                    <i className="dot" style={{ background: 'var(--' + c.name.toLowerCase() + ',var(--ac))' }} />
                    {c.name}
                  </button>
                ))}
            </div>
          </div>
          <label>
            Place
            <input value={place} placeholder="Optional" maxLength={1000} onChange={(e) => L(e.target.value)} />
          </label>
        </fieldset>
        {!confirming && <More open={more} change={M} />}
        {more && (
          <fieldset className="stack" disabled={ro}>
            <Toggle
              label="All day"
              on={all}
              change={(b) => {
                A(b)
                F(true)
              }}
            />
            <label>
              Ends on
              <input type="date" required value={last} onChange={(e) => E(e.target.value + end.slice(10))} />
            </label>
            <label>
              Notes
              <textarea maxLength={20000} value={notes} onChange={(e) => N(e.target.value)} />
            </label>
          </fieldset>
        )}
        {!confirming && event && prepare && (school || more) && (
          <button
            type="button"
            className="quiet plan-study"
            onClick={() => {
              if (!dirty || confirm('Discard changes?')) prepare()
            }}
          >
            <Icon name="book" /> Plan study for this {school ? 'exam' : 'event'}
          </button>
        )}
        {error && <p role="alert">{error}</p>}
        {ro ? (
          <p>{locked ? 'Connect to make changes' : 'This calendar is read-only.'}</p>
        ) : confirming ? (
          <div className="stack">
            <b>Delete this event? Anyone invited may be told.</b>
            <div className="row">
              <button type="button" className="danger fill" onClick={() => save(true)}>
                Delete event
              </button>
              <button type="button" className="quiet keep-event" onClick={() => D(false)}>
                Keep it
              </button>
            </div>
          </div>
        ) : (
          <>
            <div className="row">
              <button className="solid fill" disabled={!calendar || !title.trim()}>
                Save event
              </button>
              {event && (
                <button
                  type="button"
                  className="danger"
                  onClick={() => {
                    M(false)
                    D(true)
                  }}
                >
                  Delete
                </button>
              )}
            </div>
            {event && event.attendees?.length !== 0 && (
              <small className="mu">Editing an invited event may notify its participants.</small>
            )}
          </>
        )}
      </form>
    </Panel>
  )
}
