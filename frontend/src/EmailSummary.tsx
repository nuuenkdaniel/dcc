import { go } from './Parts'
import { useEffect, useState } from 'react'
import { type MailState } from './useMail'
import { protectedFetch } from './auth'
export function EmailSummary({ mail }: { mail: MailState }) {
  const rows = mail.snapshot.briefing
  const pending = rows.filter((m) => !m.analysis && m.override === null).length
  return (
    <section className="stack brief daily-email">
      <div className="row section-title">
        <h2>Important email</h2>
        <span className="fill">
          {rows.length} today{pending ? ' · ' + pending + ' awaiting review' : ''}
        </span>
        <button className="text" onClick={() => go('/inbox')}>
          Open Inbox
        </button>
      </div>
      <div className="brief-grid">
        {rows.map(({ data: m, analysis }) => (
          <button
            className="email-brief"
            aria-label={m.subject}
            key={m.id}
            title={analysis?.reason}
            onClick={() => go('/inbox?message=' + encodeURIComponent(m.id))}
          >
            {analysis?.summary || m.subject}
            <small>
              <i className="dot" style={{ background: 'var(--' + m.account + ',var(--ac))' }} />
              {m.sender.split('<')[0].trim() || m.address} ·{' '}
              {new Date(m.receivedAt).toLocaleTimeString('en-US', {
                timeZone: 'America/New_York',
                hour: 'numeric',
                minute: '2-digit',
              })}
            </small>
          </button>
        ))}
      </div>
      {!rows.length && <p className="mu">No important emails identified for today yet.</p>}
    </section>
  )
}
export function EmailSettings() {
  const [rules, setRules] = useState(''),
    [status, setStatus] = useState('Loading email rules…'),
    [loaded, setLoaded] = useState(false)
  useEffect(() => {
    let active = true
    void protectedFetch('/api/v1/mail/preferences')
      .then(async (r) => {
        if (!r.ok) throw Error()
        const v = await r.json()
        if (active) {
          setRules(v.rules)
          setLoaded(true)
          setStatus('')
        }
      })
      .catch(() => {
        if (active) setStatus('Sign in and connect to edit email rules.')
      })
    return () => {
      active = false
    }
  }, [])
  return (
    <section className="stack tile">
      <h2>Mail rules</h2>
      <label>
        What counts as important
        <textarea disabled={!loaded} maxLength={4000} value={rules} onChange={(e) => setRules(e.target.value)} />
      </label>
      <small>Direct requests, deadlines and schedule changes already count. Newsletters don’t.</small>
      <div className="row wrap">
        <button
          className="solid"
          disabled={!loaded}
          onClick={async () => {
            setStatus('Saving…')
            try {
              const r = await protectedFetch('/api/v1/mail/preferences', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ rules }),
              })
              if (!r.ok) throw Error()
              const v = await (await protectedFetch('/api/v1/mail/preferences')).json()
              if (v.rules !== rules) throw Error()
              setStatus(
                'Saved. Today’s automatic classifications will be reconsidered; your explicit choices stay protected.',
              )
            } catch {
              setStatus('Could not save rules. Reconnect and retry.')
            }
          }}
        >
          Save rules
        </button>
        <p role="status">{status}</p>
      </div>
    </section>
  )
}
