import { useEffect, useState } from 'react'
import { EmailSettings } from './EmailSummary'
import { LogoutAction } from './LogoutAction'
import type { usePreferences } from './usePreferences'
import { Header, Switcher, Toggle, Panel, go } from './Parts'
import { Icon } from './TicketIcon'
import { protectedFetch } from './auth'
import type { Snapshot } from './Schedule'
import type { MailSnapshot } from './useMail'
import { accountLabel } from './useMail'
import type { Account } from './jira'
import './settings.css'

function elapsed(s?: string | null) {
  return s ? Math.max(0, Math.floor((Date.now() - Date.parse(s)) / 60000)) + ' min ago' : ''
}
export function Settings({ preferences: p, update, error }: ReturnType<typeof usePreferences>) {
  const [dialog, D] = useState(''),
    [cal, C] = useState<Snapshot>(),
    [mail, M] = useState<MailSnapshot['accounts']>(),
    [jira, J] = useState<Account[]>()
  const [hidden, H] = useState<string[]>(() => {
    try {
      const a = JSON.parse(localStorage.getItem('daymark.hidden-calendars') || '[]')
      return Array.isArray(a) ? a : []
    } catch {
      return []
    }
  })
  const [failure, F] = useState<string[]>([])
  useEffect(() => {
    const controller = new AbortController()
    for (const path of ['mail/page', 'calendar/snapshot', 'jira/snapshot']) {
      void protectedFetch('/api/v1/' + path, { signal: controller.signal })
        .then(async (r) => {
          if (!r.ok) throw Error()
          const v = await r.json()
          if (path === 'calendar/snapshot') C(v)
          else if (path === 'mail/page') M(v.accounts)
          else J(v.accounts.filter((a: Account) => a.synced))
        })
        .catch(() => {
          if (!controller.signal.aborted) F((old) => [...old, path])
        })
    }
    return () => controller.abort()
  }, [])
  const row = (name: string, icon: string, line: string, bad: boolean, connected: boolean) => (
    <button className="conn" onClick={() => (name === 'Jira' ? go('/settings/jira') : D(name))}>
      <Icon name={icon} size={22} />
      <span className="fill">
        {name}
        <small className={bad && name === 'Jira' ? 'attention' : undefined}>{line}</small>
      </span>
      {name === 'Jira' ? <span className="manage">Manage</span> : (
        <span style={{ color: bad ? 'var(--bad)' : 'var(--personal)' }}>
          {bad ? 'Needs attention' : connected ? 'Connected' : 'Not connected'}
        </span>
      )}
    </button>
  )
  const expired = jira?.filter((a) => a.error === 'token').length
  const checked = mail
    ?.map((a) => a.last_success)
    .filter(Boolean)
    .sort()[0]
  return (
    <section className="in prefs">
      <Header title="Settings" line="Saved in this browser as you change them" />
      {error && <p role="status">Preferences could not be saved. Changes apply for this session only.</p>}
      <div className="cols">
        <div className="stack half">
          <section className="stack tile">
            <h2>Appearance</h2>
            <Switcher
              options={['Dark', 'Light']}
              value={p.mode === 'light' ? 'Light' : 'Dark'}
              change={(value) => update({ ...p, mode: value === 'Light' ? 'light' : 'dark' })}
            />
            <div>
              <small className="mu">Color</small>
              <div className="row wrap">
                {['violet', 'blue', 'sage'].map((theme) => (
                  <button
                    className="chip"
                    key={theme}
                    aria-pressed={p.theme === theme}
                    onClick={() => update({ ...p, theme })}
                  >
                    <i className="dot" style={{ background: 'var(--' + theme + ')' }} />
                    {theme[0].toUpperCase() + theme.slice(1)}
                  </button>
                ))}
              </div>
            </div>
            <Toggle
              label="Reduce motion"
              on={p.reducedMotion}
              change={(reducedMotion) => update({ ...p, reducedMotion })}
            />
          </section>
          <section className="stack tile">
            <h2>You</h2>
            <label>
              Display name
              <input
                maxLength={80}
                value={p.name}
                placeholder="What should we call you?"
                onChange={(e) => update({ ...p, name: e.target.value })}
              />
            </label>
            <small>Only shown in this browser.</small>
          </section>
          <section className="stack tile">
            <h2>Account</h2>
            <div className="row">
              <Icon name="shield" />
              <div>
                Signed in<small>Your dcc server</small>
              </div>
            </div>
            <LogoutAction className="sign-out" />
          </section>
        </div>
        <div className="stack half">
          <section className="stack tile">
            <h2>Connections</h2>
            <div>
              {row(
                'Jira',
                'list',
                jira ? jira.length + ' accounts' + (expired ? ', ' + expired + ' needs a new token' : '') : '',
                failure.includes('jira/snapshot') || !!jira?.some((a) => a.failed),
                !!jira?.length,
              )}
              {row(
                'Email',
                'mail',
                new Intl.ListFormat('en-GB').format(mail?.map((a) => accountLabel(a.account)) ?? []) +
                  (checked ? ' · checked ' + elapsed(checked) : ''),
                failure.includes('mail/page') || !!mail?.some((a) => a.error),
                !!checked,
              )}
              {row(
                'Calendar',
                'cal',
                cal?.calendars
                  ? cal.calendars.length +
                      ' calendars' +
                      (cal.lastSuccess ? ' · synced ' + elapsed(cal.lastSuccess) : '')
                  : '',
                failure.includes('calendar/snapshot') || !!cal?.error,
                !!cal?.lastSuccess,
              )}
            </div>
          </section>
          <EmailSettings />
        </div>
      </div>
      {dialog && (
        <Panel title={dialog} close={() => D('')}>
          {dialog === 'Email'
            ? mail?.map((a) => (
                <div key={a.account}>
                  {accountLabel(a.account)} ·{' '}
                  {a.last_success ? new Date(a.last_success).toLocaleString() : 'Initial import pending'}
                  {a.error && <p className="bad">{a.error}</p>}
                </div>
              ))
            : cal?.calendars?.map((c) => (
                <Toggle
                  key={c.id}
                  label={c.name + (c.readOnly ? ' · Read-only' : '')}
                  on={!hidden.includes(c.id)}
                  change={(visible) => {
                    const next = visible ? hidden.filter((id) => id !== c.id) : [...hidden, c.id]
                    try {
                      localStorage.setItem('daymark.hidden-calendars', JSON.stringify(next))
                      H(next)
                    } catch {
                      F((a) => [...a, 'storage'])
                    }
                  }}
                />
              ))}
          {failure.includes('storage') && <p role="alert">Calendar visibility could not be saved</p>}
        </Panel>
      )}
    </section>
  )
}
