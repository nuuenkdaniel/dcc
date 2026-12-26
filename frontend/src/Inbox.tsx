import { useEffect, useState } from 'react'
import { ago } from './jira'
import { Header, Switcher, Panel, go, useQuery } from './Parts'
import { Icon } from './TicketIcon'
import { Mark } from './Mark'
import './mail.css'
import { EmailBody } from './EmailBody'
import { EmailHtmlCacheProvider } from './EmailHtmlCacheProvider'
import { accountLabel, isImportant, type MailMessage, type MailState } from './useMail'

export function Inbox(props: { mail: MailState }) {
  return (
    <EmailHtmlCacheProvider>
      <InboxContent {...props} />
    </EmailHtmlCacheProvider>
  )
}
function InboxContent({ mail }: { mail: MailState }) {
  const selected = useQuery('message')
  const [account, setAccount] = useState('all'),
    [search, setSearch] = useState(''),
    [filter, setFilter] = useState('all'),
    [showCachedOlder, setShowCachedOlder] = useState(false)
  useEffect(() => {
    const timer = window.setTimeout(
      () => void mail.setFilters({ account, search, important: filter === 'important' }),
      search ? 250 : 0,
    )
    return () => window.clearTimeout(timer)
  }, [account, filter, mail.setFilters, search])
  const query = search.trim().toLowerCase()
  const rows = mail.snapshot.messages.filter(
    (m) =>
      (account === 'all' || m.data.account === account) &&
      (filter === 'all' || (filter === 'unread' && m.data.unread) || (filter === 'important' && isImportant(m))) &&
      (!query || `${m.data.subject} ${m.data.sender}`.toLowerCase().includes(query)),
  )
  const cachedRows = mail.cachedOlderMessages.filter((m) => filter !== 'unread' || m.data.unread)

  const more = !!mail.nextCursor || mail.snapshot.messages.length < mail.total
  const found = [...mail.snapshot.messages, ...mail.snapshot.briefing, ...cachedRows].find(
    (m) => m.data.id === selected,
  )
  const [pinned, pin] = useState<MailMessage>()
  useEffect(() => {
    if (found || pinned?.data.id !== selected) pin(found)
  }, [found, pinned, selected])
  const current = found ?? (pinned?.data.id === selected ? pinned : undefined)
  const unread = mail.snapshot.messages.filter((m) => m.data.unread).length
  const checks = mail.snapshot.accounts
    .flatMap((a) => (a.last_success ? [Date.parse(a.last_success)] : []))
    .filter(Number.isFinite)
  const line =
    unread +
    (more ? '+' : '') +
    ' unread' +
    (checks.length
      ? ' · checked ' + ago(new Date(Math.min(...checks)).toISOString())
      : '')
  const open = (id: string) => go('/inbox?message=' + encodeURIComponent(id))
  const card = (m: MailMessage) => (
    <button
      key={m.data.id}
      className="email-card"
      aria-current={selected === m.data.id}
      onClick={() => open(m.data.id)}
    >
      <i className="dot" style={{ background: 'var(--' + m.data.account + ',var(--ac))' }} />
      <span className="fill">
        <span className="row">
          <span className="fill" style={{ fontWeight: m.data.unread ? 700 : 500 }}>
            {sender(m)}
          </span>
          <small>{when(m)}</small>
        </span>
        <span className="row">
          <span className="fill">{m.data.subject || '(no subject)'}</span>
          {!!m.data.attachments?.length && <Icon name="clip" size={16} />}
          {isImportant(m) && <span className="gold"><Icon name="star" size={16} /></span>}
        </span>
      </span>
    </button>
  )
  return (
    <section className="in mail-page inbox-view">
      <Header title="Inbox" line={line} />
      <p
        className={mail.message.startsWith('Email cache up to date') || !mail.message ? 'sr-only' : ''}
        role="status"
      >
        {mail.message}
      </p>
      <div className="md" data-open={!!selected}>
        <div className="list stack">
          <div className="row find">
            <Icon name="search" size={20} />
            <input
              aria-label="Search email"
              placeholder="Search email"
              value={search}
              onChange={(e) => {
                setSearch(e.target.value)
                setShowCachedOlder(false)
              }}
            />
          </div>
          <div className="row wrap">
            {['all', 'school', 'work', 'personal'].map((a) => (
              <button
                className="chip"
                key={a}
                aria-pressed={a === account}
                onClick={() => {
                  setAccount(a)
                  setShowCachedOlder(false)
                }}
              >
                {a !== 'all' && <i className="dot" style={{ background: 'var(--' + a + ')' }} />}
                {a === 'all' ? 'All' : accountLabel(a)}
              </button>
            ))}
          </div>
          <Switcher
            value={filter[0].toUpperCase() + filter.slice(1)}
            options={['All', 'Unread', 'Important']}
            change={(val) => {
              setFilter(val.toLowerCase())
              setShowCachedOlder(false)
            }}
          />
          {!rows.length && <p>{mail.busy ? 'Loading…' : 'No matching emails'}</p>}
          <div aria-label={mail.total + ' current mailbox messages'}>{rows.map(card)}</div>
          {more && (
            <button className="quiet" disabled={mail.loadingMore} onClick={() => void mail.loadMore()}>
              {mail.loadingMore ? 'Loading…' : 'Load more'}
            </button>
          )}
          {cachedRows.length > 0 && (
            <section className="cached-mail" aria-label="Cached older mail">
              <button
                className="quiet"
                aria-expanded={showCachedOlder}
                onClick={() => setShowCachedOlder(!showCachedOlder)}
              >
                {showCachedOlder ? 'Hide' : 'Show'} older saved mail ({cachedRows.length})
              </button>
              <p className="mu">
                Saved on this device from the previous mailbox cache. These messages are separate from the current
                server count and may no longer be present online.
              </p>
              {showCachedOlder && cachedRows.map(card)}
            </section>
          )}
        </div>
        <section className="detail tile stack" aria-label="Reading">
          {selected ? (
            <>
              {current ? (
                <Reader key={current.data.id} mail={mail} message={current} />
              ) : mail.busy ? (
                'Loading…'
              ) : more ? (
                <button disabled={mail.loadingMore} onClick={() => mail.loadMore()}>
                  Load more
                </button>
              ) : (
                'Message unavailable'
              )}
            </>
          ) : (
            <>
              <h2 className="row">
                <Mark />
                Today’s brief
              </h2>
              {mail.snapshot.briefing.map((m) => (
                <button className="brief-item" key={m.data.id} onClick={() => open(m.data.id)}>
                  {m.analysis?.summary || m.data.subject}
                  <small className="row">
                    <i className="dot" style={{ background: 'var(--' + m.data.account + ',var(--ac))' }} />
                    {sender(m)}
                    {m.analysis?.reason && ' · ' + m.analysis.reason}
                  </small>
                </button>
              ))}
              {!mail.snapshot.briefing.length && <p>No important emails today.</p>}
              <p className="mu">Opening an email here doesn’t mark it as read in your mailbox.</p>
            </>
          )}
        </section>
      </div>
    </section>
  )
}
const sender = (m: MailMessage) => m.data.sender.split('<')[0].trim() || m.data.address
function when(m: MailMessage) {
  const d = new Date(m.data.receivedAt),
    y = new Date()
  y.setDate(y.getDate() - 1)
  return d.toDateString() === new Date().toDateString()
    ? d.toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' })
    : d.toDateString() === y.toDateString()
      ? 'Yesterday'
      : d.toLocaleDateString('en-US', { month: 'short', day: 'numeric' })
}
function Reader({ message: m, mail }: { message: MailMessage; mail: MailState }) {
  const [details, D] = useState(false),
    [busy, B] = useState(false)
  const important = isImportant(m)
  return (
    <>
      <div className="row">
        <button className="round narrow" aria-label="Back to Inbox" onClick={() => go('/inbox')}>
          <Icon name="back" />
        </button>
        <span className="fill account" style={{ color: 'var(--' + m.data.account + ',var(--ac))' }}>
          <i className="dot" />{accountLabel(m.data.account)}
        </span>
        <button
          className="quiet importance"
          disabled={busy}
          aria-pressed={important}
          onClick={async () => {
            B(true)
            try {
              await mail.feedback(m.data.id, !important)
            } finally {
              B(false)
            }
          }}
        >
          <Icon name="star" />
          {busy ? 'Saving…' : important ? 'Important' : 'Not important'}
        </button>
      </div>
      <h2>{m.data.subject}</h2>
      <div className="row">
        <b className="round" style={{color: 'var(--' + m.data.account + ',var(--ac))'}}>{sender(m)?.[0]}</b>
        <div>
          <b>{sender(m)}</b>
          <p className="mu address">
            {m.data.address} · {when(m)}
          </p>
        </div>
      </div>
      {m.analysis?.summary && (
        <div className="row mail-summary">
          <Mark />
          {m.analysis.summary}
        </div>
      )}
      <OnDemandBody mail={mail} message={m} />
      <button className="text message-details" onClick={() => D(true)}>
        Details
      </button>
      {details && (
        <Panel title="About this email" close={() => D(false)}>
          <p>
            <span className="mail-label">From</span>
            {m.data.sender}
          </p>
          <p>
            <span className="mail-label">To</span>
            {m.data.to}
          </p>
          <p><span className="mail-label">Received</span>{new Date(m.data.receivedAt).toLocaleString()}</p>
          <p className="privacy">{m.data.bodyNotice}</p>
          <h3>Privacy details</h3>
          <p className="privacy">
            Remote images load directly from your browser without a proxy and can reveal your IP. Basic URL checks
            do not verify reputation, DNS results, or redirects. Embedded CID images remain unavailable.
          </p>
        </Panel>
      )}
      {m.data.attachments?.map((a) => (
        <div className="row attachment" key={a.part}>
          <Icon name="clip" />
          <span className="fill">{a.name}</span>
          <a href={'/api/v1/mail/attachment/' + encodeURIComponent(m.data.id) + '/' + encodeURIComponent(a.part)}>
            Save
          </a>
        </div>
      ))}
    </>
  )
}
function OnDemandBody({ mail, message }: { mail: MailState; message: MailState['snapshot']['messages'][number] }) {
  const [attempt, setAttempt] = useState(0),
    [loaded, setLoaded] = useState<string>(),
    body = message.data.body ?? loaded,
    state = mail.bodyStates[message.data.id]
  useEffect(() => {
    let active = true
    if (body === undefined) void mail.loadBody(message.data.id, attempt > 0)
      .then(text => { if (active) setLoaded(text) }).catch(() => {})
    return () => { active = false }
  }, [attempt, body, mail.loadBody, message.data.id])
  if (body !== undefined)
    return <EmailBody id={message.data.id} body={body} hasHtml={message.data.hasHtml} privacyInDetails open />
  if (state?.status === 'error')
    return (
      <div className="email-privacy-note">
        <span role="alert">{state.error}</span>{' '}
        <button type="button" onClick={() => setAttempt((value) => value + 1)}>
          Retry body
        </button>
      </div>
    )
  return (
    <p className="email-privacy-note" role="status">
      Loading message body…
    </p>
  )
}
