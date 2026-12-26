import {SettingsLink} from './Parts'
import { TicketForm } from './TicketForm'
import { useEffect, useRef, useState } from 'react'
import { AccessibleDialog } from './AccessibleDialog'
import { useWorkspaceSession } from './workspaceSession'
import './tickets.css'

import { Icon } from './TicketIcon'
import {
  jira,
  uid,
  ago,
  detail,
  due,
  tone,
  days,
  short,
  groupNames,
  sorted,
  type Snapshot,
  type Ticket,
  type Move,
} from './jira'
export function Choices({ t, pick }: { t: Ticket; pick?: (m: Move) => void }) {
  const choices = [
    { ...t, id: t.statusId, fields: [] },
    ...(t.moves ?? []).filter((m) => m.statusId !== t.statusId),
  ].sort(
    (a, b) =>
      ['new', 'indeterminate', 'done'].indexOf(a.category) -
        ['new', 'indeterminate', 'done'].indexOf(b.category) || Number(a.id) - Number(b.id),
  )
  return (
    <div className="jchoices">
      {choices.map((m) => (
        <button
          key={m.statusId + '-' + m.id}
          disabled={!pick || m.statusId === t.statusId}
          className={m.statusId === t.statusId ? 'current' : ''}
          onClick={() => pick?.(m)}
        >
          <i className={'mark ' + m.category} />
          {m.status}
          {m.statusId === t.statusId && <Icon name="check" />}
        </button>
      ))}
    </div>
  )
}
function Facts({ t }: { t: Ticket }) {
  return (
    <>
      <dl>
        {[
          ['Due', t.due && short(t.due)],
          ['Priority', t.priority],
          ['Type', t.type],
          ['Updated', t.updated && ago(t.updated)],
        ].map(
          ([label, v]) =>
            v && (
              <div key={label}>
                <dt>{label}</dt>
                <dd className={label === 'Due' ? tone(t) : ''}>{v}</dd>
              </div>
            ),
        )}
      </dl>
      {t.description && <p className="description">{t.description}</p>}
    </>
  )
}
const blank: Snapshot = { accounts: [], tickets: [] }
export function Tickets({ accounts }: { accounts: () => void }) {
  const session = useWorkspaceSession(),
    cache = session?.owner ? 'dcc.confirmed.jira.' + session.owner : ''
  const [snapshot, set] = useState<Snapshot>(() => {
    try {
      return (cache && JSON.parse(localStorage.getItem(cache) ?? 'null')) || blank
    } catch {
      return blank
    }
  })
  const [query, search] = useState(''),
    [filter, select] = useState(''),
    [selected, open] = useState(new URLSearchParams(location.search).get('ticket') ?? '')
  const [hidden, hide] = useState(localStorage.getItem('jira.hide') === 'true'),
    [offline, off] = useState(!navigator.onLine || !!session?.offline)
  const [detailError, failDetail] = useState('')
  const [info, show] = useState<Ticket>(),
    [checking, check] = useState(false),
    [wide, resize] = useState(innerWidth >= 1100)
  const generation = useRef(0)
  const { tickets, accounts: sites } = snapshot
  const linked = sites.filter((s) => s.synced)
  async function refresh(sync = false) {
    if (session?.offline || !navigator.onLine) return
    const n = ++generation.current
    if (sync) check(true)
    try {
      if (sync) await Promise.allSettled(linked.map((s) => jira('', { site: s.site })))
      const data = await jira<Snapshot>('/snapshot', undefined, session?.signal)
      if (n !== generation.current || session?.signal.aborted || !Array.isArray(data.tickets)) return
      set(data)
      off(!navigator.onLine)
      if (cache)
        try {
          localStorage.setItem(cache, JSON.stringify(data))
        } catch {
          /* Storage may be disabled. */
        }
    } catch {
      if (n === generation.current) off(true)
    } finally {
      if (n === generation.current) check(false)
    }
  }
  useEffect(() => {
    const online = () => void refresh(),
      lost = () => {
        generation.current++
        off(true)
        check(false)
      },
      size = () => resize(innerWidth >= 1100)
    online()
    window.addEventListener('online', online)
    window.addEventListener('offline', lost)
    window.addEventListener('resize', size)
    return () => {
      generation.current++
      window.removeEventListener('online', online)
      window.removeEventListener('offline', lost)
      window.removeEventListener('resize', size)
    }
  }, [session?.offline, cache])
  const project = (t: Ticket) => t.site + ':' + t.project.id
  const filters = [
    '',
    ...new Set(
      linked
        .flatMap((s) => s.projects.map((p) => s.site + ':' + p.id))
        .filter((id) => tickets.some((t) => project(t) === id)),
    ),
  ]
  const visible = tickets.filter(
    (t) =>
      (!filter || project(t) === filter) &&
      (t.title + ' ' + t.key).toLowerCase().includes(query.trim().toLowerCase()),
  )
  const available = visible.filter((t) => !hidden || t.category !== 'done')
  const current = available.find((t) => uid(t) === selected) ?? (wide ? available[0] : undefined)
  useEffect(() => {
    let active = true
    if (current && !offline && current.status !== 'Saving…')
      detail(current)
        .then((data) => {
          if (active && data.key) {
            show(data)
            failDetail('')
          }
        })
        .catch(() => {
          if (active) {
            show(undefined)
            failDetail(uid(current))
          }
        })
    return () => {
      active = false
    }
  }, [current, offline])
  const t =
    current?.status === 'Saving…' ? current : current && info && uid(info) === uid(current) ? info : current
  const oldest =
    linked
      .filter((s) => !s.failed)
      .map((s) => s.synced!)
      .sort()[0] ?? linked.map((s) => s.synced!).sort()[0]
  const syncText = checking
    ? 'Checking Jira…'
    : (offline ? 'Offline · last synced ' : 'Synced ') + (oldest ? ago(oldest) : '—')
  const [menu, popup] = useState<{ row: Ticket; anchor: HTMLElement }>(),
    [creating, newTicket] = useState(false)
  const [reason, ask] = useState<{ row: Ticket; move: Move; fields: Record<string, string> }>()
  const [notice, say] = useState<{ text: string; action?: string; run?: () => void; failed?: boolean }>()
  const [saving, lock] = useState(''),
    [drafts, draft] = useState<Record<string, { text: string; id: string }>>({}),
    [sending, send] = useState(false)
  const menuBox = useRef<HTMLDivElement>(null)
  const can = (row: Ticket) => linked.some((s) => s.site === row.site && s.writable && !s.failed)
  useEffect(() => {
    if (!notice || notice.failed) return
    const timer = setTimeout(() => say(undefined), 6000)
    return () => clearTimeout(timer)
  }, [notice])
  useEffect(() => {
    if (!menu) return
    const close = (e: PointerEvent) => {
      if (!menuBox.current?.contains(e.target as Node)) {
        popup(undefined)
        menu.anchor.focus()
      }
    }
    function keys(e: KeyboardEvent) {
      if (e.key === 'Escape') {
        popup(undefined)
        menu?.anchor.focus()
      }
      if (['ArrowUp', 'ArrowDown'].includes(e.key)) {
        e.preventDefault()
        const choices = Array.from(menuBox.current?.querySelectorAll('button:enabled') ?? []) as HTMLElement[]
        const i = choices.indexOf(document.activeElement as HTMLElement)
        choices[(i + (e.key === 'ArrowDown' ? 1 : i < 0 ? 0 : -1) + choices.length) % choices.length]?.focus()
      }
    }
    document.addEventListener('pointerdown', close)
    document.addEventListener('keydown', keys)
    return () => {
      document.removeEventListener('pointerdown', close)
      document.removeEventListener('keydown', keys)
    }
  }, [menu])
  function options(row: Ticket, anchor: HTMLElement) {
    if (offline || saving || checking) return
    popup({ row: { ...row, moves: undefined }, anchor })
    if (can(row))
      detail(row)
        .then((result) => popup((old) => (old?.anchor === anchor ? { row: result, anchor } : old)))
        .catch(() => {
          popup(undefined)
          say({ failed: true, text: 'Couldn’t load choices.' })
        })
  }
  async function change(row: Ticket, m: Move, fields: Record<string, string> = {}) {
    if (saving || offline || checking) return
    popup(undefined)
    menu?.anchor.focus()
    if (!navigator.onLine) return
    if (m.fields.some((f) => !fields[f.id])) {
      ask({ row, move: m, fields })
      return
    }
    ask(undefined)
    say(undefined)
    lock(uid(row))
    generation.current++
    const replace = (v: Ticket) =>
      set((prev) => ({ ...prev, tickets: prev.tickets.map((x) => (uid(x) === uid(row) ? v : x)) }))
    replace({ ...row, category: m.category, status: 'Saving…' })
    try {
      const result = await jira<{ ticket: Ticket; moves: Move[] }>('/status', {
        key: row.key,
        site: row.site,
        transition: m.id,
        statusId: row.statusId,
        fields,
      })
      replace(result.ticket)
      const back = result.moves.find((v) => v.statusId === row.statusId && !v.fields.length)
      say({
        text: row.key + ' moved to ' + result.ticket.status,
        ...(back ? { action: 'Undo', run: () => change(result.ticket, back) } : {}),
      })
    } catch (e) {
      const fresh = (e as { ticket?: Ticket }).ticket
      replace(fresh ?? row)
      const unknown = !(e instanceof Error) || e.message === 'unknown' || e instanceof TypeError
      say({
        failed: true,
        text: unknown
          ? "Couldn't confirm. Check the ticket before trying again."
          : fresh
            ? row.key + ' changed in Jira.'
            : 'Jira didn’t save that. ' + row.key + ' is still ' + row.status + '.',
        ...(!unknown && !fresh ? { action: 'Try again', run: () => change(row, m, fields) } : {}),
      })
    } finally {
      lock('')
      void refresh()
    }
  }
  async function comment(row: Ticket) {
    const value = drafts[uid(row)]
    if (offline || sending || !value?.text.trim()) return
    send(true)
    try {
      await jira('/comment', { site: row.site, key: row.key, text: value.text, requestId: value.id })
      draft((old) => ({ ...old, [uid(row)]: { text: '', id: crypto.randomUUID() } }))
      void refresh()
    } catch {
      say({ failed: true, text: "Couldn't confirm. Check the ticket before trying again." })
    } finally {
      send(false)
    }
  }
  const bounds = menu?.anchor.getBoundingClientRect()
  const required = reason?.move.fields.find((f) => !reason.fields[f.id])
  function choices(row: Ticket) {
    return (
      <>
        <Choices t={row} pick={can(row) && !offline && !saving ? (m) => change(row, m) : undefined} />
        {!can(row) ? (
          <small>
            This account can only read. <button onClick={accounts}>Allow changes</button>
          </small>
        ) : (
          !offline &&
          (!row.moves ? (
            <small>{detailError === uid(row) ? 'Couldn’t load choices.' : 'Loading choices…'}</small>
          ) : !row.moves.length ? (
            <small>Jira doesn’t allow a change from here.</small>
          ) : null)
        )}
      </>
    )
  }
  const panel = t && (
    <aside className="jpanel" aria-label="Selected ticket">
      <div className="between secondary">
        <span>{t.key} · {t.site}</span>
        <a href={'https://' + t.site + '.atlassian.net/browse/' + t.key} target="_blank" rel="noreferrer">
          Open in Jira <Icon name="next" size={14} />
        </a>
        {!wide && (
          <button className="jclose" aria-label="Close ticket" onClick={() => open('')}>
            <Icon name="x" size={22} />
          </button>
        )}
      </div>
      <h2>{t.title}</h2>
      <div>
        <div className="jlabel">Status</div>
        {choices(t)}
      </div>
      <Facts t={t} />
      <section className="comments">
        <b>Comments</b>
        <form
          className="jcomment"
          onSubmit={(e) => {
            e.preventDefault()
            void comment(t)
          }}
        >
          <input
            aria-label="Add a comment"
            placeholder="Add a comment"
            disabled={offline || sending || !can(t)}
            value={drafts[uid(t)]?.text ?? ''}
            onChange={(e) => draft({ ...drafts, [uid(t)]: { text: e.target.value, id: crypto.randomUUID() } })}
          />
          <button
            aria-label="Post comment to Jira"
            disabled={offline || sending || !can(t) || !drafts[uid(t)]?.text.trim()}
          >
            <Icon name="send" size={20} />
          </button>
        </form>
        {t.comments?.map((c) => (
          <div key={c.id}>
            <div className="secondary">
              <strong>{c.author}</strong> · {days(c.created) === -1 ? 'Yesterday' : short(c.created)}
            </div>
            <p>{c.text}</p>
          </div>
        ))}
        {t.older && 'Older comments are in Jira'}
      </section>
      {!wide && notice && (
        <div role="status" className="jnotice">
          {notice.text}
          {notice.run && (
            <button disabled={offline} onClick={notice.run}>
              {notice.action}
            </button>
          )}
          <button aria-label="Dismiss" onClick={() => say(undefined)}>
            ×
          </button>
        </div>
      )}
    </aside>
  )
  return (
    <section className="jira">
      <header className="between">
        <div>
          <SettingsLink/><h1>Tickets</h1>
          <p>{tickets.filter((t) => t.category !== 'done').length} open, assigned to you</p>
        </div>
        <div className="jtools">
          <button className="secondary" disabled={offline || checking || !!saving} onClick={() => refresh(true)}>
            <Icon name="refresh" />
            {syncText}
          </button>
          <button
            className="primary"
            disabled={offline || !linked.some((s) => s.writable && !s.failed && s.projects.length)}
            onClick={() => newTicket(true)}
          >
            <Icon name="plus" />
            New ticket
          </button>
        </div>
      </header>
      {linked.some((s) => s.failed) && (
        <div className="jbanner">
          {linked
            .filter((s) => s.failed)
            .map(
              (s) =>
                s.site +
                (s.error === 'token'
                  ? ' hasn’t synced since ' + short(s.synced!) + '. Its tickets may be out of date.'
                  : ' is temporarily unavailable.'),
            )
            .join(' ')}
          <button onClick={accounts}>Fix</button>
        </div>
      )}
      {!sites.length ? (
        <div role="status">{offline ? 'Offline' : 'Checking Jira…'}</div>
      ) : !linked.length ? (
        <div>
          Connect Jira to see your tickets here.<button onClick={accounts}>Connect Jira</button>
        </div>
      ) : (
        <>
          <div className="jfilters">
            {filters.map((id) => {
              const rows = tickets.filter((t) => !id || project(t) === id),
                done = rows.filter((t) => t.category === 'done').length
              return (
                <button key={id} aria-pressed={filter === id} onClick={() => select(id)}>
                  <span className="between">
                    <b>{id ? rows[0].project.key : 'All projects'}</b>
                    <small>
                      {id ? rows[0].site : linked.length + ' Jira site' + (linked.length === 1 ? '' : 's')}
                    </small>
                  </span>
                  <span className="segments">
                    {['done', 'indeterminate', 'new'].map((k) => {
                      const n = rows.filter((t) => t.category === k).length
                      return n > 0 && <i key={k} className={k} style={{ flex: n }} />
                    })}
                  </span>
                  <span className="between">
                    {rows.length - done} open
                    <span className="secondary">
                      {done} of {rows.length} done
                    </span>
                  </span>
                </button>
              )
            })}
          </div>
          <div className="jgrid">
            <div className="jlist">
              <label className="jsearch">
                <Icon name="search" size={20} />
                <input
                  aria-label="Find a ticket"
                  placeholder="Find by title or number"
                  value={query}
                  onChange={(e) => search(e.target.value)}
                />
              </label>
              {!visible.length && (
                <div>
                  No tickets match.
                  <button
                    onClick={() => {
                      search('')
                      select('')
                    }}
                  >
                    Show all tickets
                  </button>
                </div>
              )}
              {Object.entries(groupNames).map(([k, label]) => {
                const rows = sorted(visible.filter((t) => t.category === k))
                return (
                  !!rows.length && (
                    <section key={k}>
                      <div className="jgroup">
                        <h2>{label}</h2>
                        {rows.length}
                        {k === 'done' && (
                          <>
                            {' '}
                            in the last 14 days
                            <button
                              onClick={() => {
                                localStorage.setItem('jira.hide', String(!hidden))
                                hide(!hidden)
                              }}
                            >
                              {hidden ? 'Show' : 'Hide'}
                            </button>
                          </>
                        )}
                      </div>
                      {(!hidden || k !== 'done') &&
                        rows.map((row) => (
                          <div key={uid(row)} className={'jrow ' + (row === current ? 'selected' : '')}>
                            <button className={'jtitle ' + k} onClick={() => open(uid(row))}>
                              {row.title}
                              <small>
                                {row.key} · <span className={tone(row)}>{due(row)}</span>
                              </small>
                            </button>
                            <button
                              disabled={offline || checking || !!saving}
                              onClick={(e) => options(row, e.currentTarget)}
                              className={'jstatus ' + k}
                              aria-label={'Status of ' + row.key + ': ' + row.status + '. Change'}
                            >
                              <i className={'mark ' + k} />
                              {row.status}
                              <Icon name="down" size={14} />
                            </button>
                          </div>
                        ))}
                    </section>
                  )
                )
              })}
            </div>
            {wide
              ? panel
              : panel && (
                  <AccessibleDialog className="jira jdialog" label="Ticket" onClose={() => open('')}>
                    {panel}
                  </AccessibleDialog>
                )}
          </div>
        </>
      )}
      {menu && bounds && (
        <div
          className="jmenu"
          ref={menuBox}
          style={{
            left: Math.max(8, bounds.right - 220),
            ...(innerHeight - bounds.bottom < 220
              ? { bottom: innerHeight - bounds.top + 4 }
              : { top: bounds.bottom + 4 }),
          }}
        >
          {choices(menu.row)}
        </div>
      )}
      {reason && required && (
        <AccessibleDialog
          className="jira jdialog resolve"
          label="How was it resolved?"
          onClose={() => ask(undefined)}
        >
          <section className="jnew">
            <div className="between">
              <h2>How was it resolved?</h2>
              <button className="jclose" aria-label="Close" onClick={() => ask(undefined)}>
                <Icon name="x" size={22} />
              </button>
            </div>
            <p>{reason.row.key} needs a reason before Jira will close it.</p>
            <div className="reasons">
              {required.options.length
                ? required.options.map((o) => (
                    <button
                      key={o.id}
                      onClick={() => change(reason.row, reason.move, { ...reason.fields, [required.id]: o.id })}
                    >
                      {o.name}
                    </button>
                  ))
                : 'Open this ticket in Jira to finish this change.'}
            </div>
          </section>
        </AccessibleDialog>
      )}
      {creating && (
        <TicketForm
          offline={offline}
          sites={linked}
          filter={filter}
          close={() => newTicket(false)}
          created={(ticket, message) => {
            newTicket(false)
            if (ticket) {
              search('')
              select('')
              open(uid(ticket))
              set((prev) => ({
                ...prev,
                tickets: [ticket, ...prev.tickets.filter((t) => uid(t) !== uid(ticket))],
              }))
            }
            say({ text: message!, failed: !ticket })
            void refresh()
          }}
        />
      )}
      {notice && (wide || !panel) && (
        <div role="status" className="jnotice">
          {notice.text}
          {notice.run && (
            <button disabled={offline} onClick={notice.run}>
              {notice.action}
            </button>
          )}
          {notice.failed && (
            <button aria-label="Dismiss" onClick={() => say(undefined)}>
              <Icon name="x" />
            </button>
          )}
        </div>
      )}
    </section>
  )
}
