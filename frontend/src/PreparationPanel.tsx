import { Header, More, Toggle, Round } from './Parts'
import { Mark } from './Mark'
import { Icon } from './TicketIcon'
import { useState } from 'react'
import type { Planner, Preparation, Exam, Topic } from './usePlanner'
import { PlannerStatus } from './PlannerStatus'
import { protectedFetch } from './auth'
async function post(path: string, data: unknown) {
  const r = await protectedFetch('/api/v1/planner/' + path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  })
  const result = await r.json()
  if (!r.ok) throw Error(result.error ?? 'Could not connect')
  return result
}
export function PreparationPanel({
  event,
  planner: p,
  onClose,
}: {
  event: Exam
  planner: Planner
  onClose: () => void
}) {
  const existing = p.preparations.find(
    (x) =>
      x.event.calendarId === event.calendarId &&
      x.event.uid === event.uid &&
      x.event.recurrenceId === event.recurrenceId,
  )
  const key = 'daymark.study-draft.' + event.calendarId + ':' + event.uid + ':' + event.recurrenceId
  const [draft, setDraft] = useState<Preparation>(() => {
    try {
      const saved = JSON.parse(localStorage.getItem(key) ?? 'null')
      if (saved?.draft?.event?.uid === event.uid) return saved.draft
    } catch {
      /* retain accessible server version */
    }
    return (
      existing ?? {
        id: crypto.randomUUID(),
        title: event.title,
        event,
        startDate: '',
        status: 'active',
        topics: [],
        progress: '',
      }
    )
  })
  const [baseVersion] = useState(() => {
    try {
      const saved = JSON.parse(localStorage.getItem(key) ?? 'null')
      if (Number.isInteger(saved?.baseVersion)) return saved.baseVersion
    } catch {
      /* use current revision */
    }
    return p.versionOf(existing?.id ?? '')
  })
  const [text, setText] = useState(() => {
    try {
      return JSON.parse(localStorage.getItem(key) ?? 'null')?.text ?? ''
    } catch {
      return ''
    }
  })
  const [session, setSession] = useState(''),
    [busy, setBusy] = useState(false),
    [message, setMessage] = useState(''),
    [reviewed, setReviewed] = useState(false)
  const update = (next: Preparation, source = text) => {
    setDraft(next)
    setText(source)
    setReviewed(false)
    try {
      localStorage.setItem(key, JSON.stringify({ draft: next, text: source, baseVersion }))
    } catch {
      setMessage('Browser storage unavailable. Keep this panel open until you save.')
    }
  }
  const run = async (fn: () => Promise<void>) => {
    setBusy(true)
    setMessage('')
    try {
      await fn()
    } catch (e) {
      setMessage(e instanceof Error ? e.message : 'Could not complete request')
    } finally {
      setBusy(false)
    }
  }
  const topic = (id: string, patch: Partial<Topic>) =>
    update({ ...draft, topics: draft.topics.map((t) => (t.id === id ? { ...t, ...patch } : t)) })
  const deadline = event.allDay
    ? event.start.slice(0, 10)
    : new Intl.DateTimeFormat('en-CA', {
        timeZone: 'America/New_York',
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
      }).format(new Date(event.start))
  const history = p.actions.filter((a) => a.preparationId === draft.id)
  const [more, M] = useState(false)
  const total = draft.topics.reduce((n, t) => n + t.minutes, 0)
  const duration = (m: number) =>
    [m >= 60 ? Math.floor(m / 60) + ' h' : '', m % 60 ? (m % 60) + ' min' : ''].filter(Boolean).join(' ')
  const when = new Date(event.start.length === 10 ? event.start + 'T12:00' : event.start).toLocaleString('en-US', {
    weekday: 'long',
    month: 'long',
    day: 'numeric',
    ...(!event.allDay ? { hour: 'numeric', minute: '2-digit' } : {}),
  })
  return (
    <section className="in prepare" aria-label="Event preparation">
      <button className="text" style={{ alignSelf: 'start', padding: 0 }} onClick={onClose}>
        <Icon name="back" />
        Today
      </button>
      <Header title={event.title} line={when + '. Hermes spreads these topics over the days before it.'} />
      <div className="cols">
        <div className="stack fill">
          <div className="row section-title">
            <h2>Topics</h2>
            <span className="fill" />
            {duration(total)} in all
          </div>
          {draft.topics.map((t, i) => (
            <div key={t.id} className="tile stack">
              <div className="row">
                <b>{i + 1}</b>
                <input
                  className="fill"
                  aria-label="Topic"
                  value={t.title}
                  maxLength={240}
                  onChange={(e) => topic(t.id, { title: e.target.value })}
                />
                <Round
                  label="Remove topic"
                  icon="trash"
                  onClick={() => update({ ...draft, topics: draft.topics.filter((x) => x.id !== t.id) })}
                />
              </div>
              <div className="row wrap">
                <input
                  aria-label="References and definition of done"
                  className="fill"
                  value={t.notes}
                  maxLength={4000}
                  onChange={(e) => topic(t.id, { notes: e.target.value })}
                />
                <button
                  className="round"
                  aria-label="Less time"
                  onClick={() => topic(t.id, { minutes: Math.max(5, t.minutes - 15) })}
                >
                  −
                </button>
                <span className="topic-time">{duration(t.minutes)}</span>
                <button
                  className="round"
                  aria-label="More time"
                  onClick={() => topic(t.id, { minutes: Math.min(1800, t.minutes + 15) })}
                >
                  +
                </button>
              </div>
            </div>
          ))}
          <button
            className="quiet"
            disabled={draft.topics.length >= 60}
            onClick={() =>
              update({
                ...draft,
                topics: [...draft.topics, { id: crypto.randomUUID(), title: '', notes: '', minutes: 45 }],
              })
            }
          >
            <Icon name="plus" /> Add a topic
          </button>
        </div>
        <div className="aside stack">
          <div className="tile stack">
            <h3>Your material</h3>
            <label className="upload">
              <Icon name="clip" />
              Upload notes
              <input
                type="file"
                accept=".pdf,.txt,.md"
                disabled={busy}
                onChange={(e) => {
                  const file = e.target.files?.[0]
                  if (!file) return
                  void run(async () => {
                    if (file.size > 5 * 1024 * 1024) throw Error('Maximum file size is 5 MB')
                    const bytes = new Uint8Array(await file.arrayBuffer())
                    let binary = ''
                    for (const value of bytes) binary += String.fromCharCode(value)
                    const result = await post('material', { name: file.name, content: btoa(binary) })
                    if (text.length + result.text.length > 100000)
                      throw Error('Combined context exceeds 100,000 characters. Split or shorten it.')
                    update(draft, text + '\n' + result.text)
                    setMessage('Text extracted. Review it below before asking Hermes.')
                  })
                }}
              />
              <small>PDF, TXT or Markdown, up to 5 MB</small>
            </label>
            <label>
              Notes and weak spots
              <textarea rows={5} maxLength={100000} value={text} onChange={(e) => update(draft, e.target.value)} />
            </label>
            <button
              className="secondary-action"
              disabled={busy || !text.trim()}
              onClick={() =>
                void run(async () => {
                  const result = await post('extract', { title: event.title, text })
                  update({ ...draft, topics: result.topics, progress: result.progress })
                  setMessage(
                    'Review the proposed topics, estimates and progress below. Nothing is saved to your plan yet.',
                  )
                })
              }
            >
              <Mark /> Suggest topics from this
            </button>
            {busy && <p role="status">Working with your selected material…</p>}
            {message && <p role="status">{message}</p>}
          </div>
          <div className="tile stack">
            <label>
              Start studying
              <input
                type="date"
                required
                max={deadline}
                value={draft.startDate}
                onChange={(e) => update({ ...draft, startDate: e.target.value })}
              />
            </label>
            <label style={{ display: 'flex' }}>
              <input type="checkbox" checked={reviewed} onChange={(e) => setReviewed(e.target.checked)} />I checked
              the topics and times
            </label>
            <More open={more} change={M} />
            {more && (
              <>
                <Toggle
                  label="Pause this plan"
                  on={draft.status === 'paused'}
                  change={(b) => update({ ...draft, status: b ? 'paused' : 'active' })}
                />
                <label>
                  What you already know
                  <textarea
                    maxLength={4000}
                    value={draft.progress}
                    onChange={(e) => update({ ...draft, progress: e.target.value })}
                  />
                </label>
                <label>
                  Hermes session ID (optional)
                  <input
                    value={session}
                    onChange={(e) => {
                      setSession(e.target.value)
                      setReviewed(false)
                    }}
                    placeholder="Exact session ID"
                  />
                </label>
                <button
                  className="secondary-action"
                  disabled={busy || !session}
                  onClick={() =>
                    void run(async () => {
                      const result = await post('session', { sessionId: session })
                      if (text.length + result.text.length > 100000)
                        throw Error('Combined context too long. Paste the relevant excerpts instead.')
                      update(draft, text + '\n[Session ' + session + ']\n' + result.text)
                      setMessage(result.notice)
                    })
                  }
                >
                  Load selected session excerpts
                </button>
                {history.length > 0 && (
                  <details>
                    <summary className="disclosure">Study history</summary>
                    {history.map((a) => (
                      <p key={a.id}>
                        {a.date} · {a.title} ·{' '}
                        {a.completed ? 'Completed' : a.dismissed ? 'Dismissed' : 'Not completed'}
                        {a.feedback ? ' · ' + a.feedback : ''}
                      </p>
                    ))}
                  </details>
                )}
              </>
            )}
            <button
              className="solid"
              disabled={
                p.disabled ||
                busy ||
                !reviewed ||
                !draft.startDate ||
                draft.startDate >= deadline ||
                !draft.topics.length ||
                draft.topics.some((t) => !t.title.trim() || t.minutes < 5 || t.minutes > 1800)
              }
              onClick={() => {
                if (p.save('preparation', { ...draft, event }, baseVersion)) {
                  try {
                    localStorage.removeItem(key)
                  } catch {
                    /* queued data remains */
                  }
                  onClose()
                }
              }}
            >
              Save study plan
            </button>
            <small className="mu">
              {!draft.startDate || draft.startDate >= deadline
                ? 'Choose a start date before the exam.'
                : !draft.topics.length || draft.topics.some((t) => !t.title.trim())
                  ? 'Name each topic before saving.'
                  : !reviewed
                    ? 'Check the topics and times before saving.'
                    : ''}
            </small>
          </div>
          <PlannerStatus planner={p} />
        </div>
      </div>
    </section>
  )
}
