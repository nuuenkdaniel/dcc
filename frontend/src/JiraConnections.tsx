import {SettingsLink} from './Parts'
import { useState, useEffect } from 'react'
import { jira, ago, type Account, type Ticket } from './jira'
import { useWorkspaceSession } from './workspaceSession'

export function JiraConnections() {
  const [data, set] = useState<{ accounts: Account[]; tickets: Ticket[] }>({ accounts: [], tickets: [] })
  const [edit, choose] = useState(''),
    [menu, manage] = useState(''),
    [busy, save] = useState(false),
    [error, say] = useState('')
  const [online, connect] = useState(navigator.onLine)
  const session = useWorkspaceSession()
  const offline = !online || session?.offline
  const account = data.accounts.find((a) => a.site === edit)
  async function load() {
    const snapshot = await jira<{ accounts: Account[]; tickets: Ticket[] }>(
      '/snapshot',
      undefined,
      session?.signal,
    )
    if (session?.signal.aborted) return
    set(snapshot)
    if (session?.owner)
      try {
        localStorage.setItem('dcc.confirmed.jira.' + session.owner, JSON.stringify(snapshot))
      } catch {
        /* Optional cache. */
      }
  }
  useEffect(() => {
    const update = () => connect(navigator.onLine)
    window.addEventListener('offline', update)
    window.addEventListener('online', update)
    if (!offline) void load().catch(() => say('Jira is temporarily unavailable.'))
    return () => {
      window.removeEventListener('offline', update)
      window.removeEventListener('online', update)
    }
  }, [offline])
  async function change(site: string, fields: object) {
    if (busy || offline) return
    save(true)
    say('')
    try {
      const result = await jira<{ writable?: boolean }>('', { site, ...fields })
      choose('')
      manage('')
      await load()
      if (result.writable === false) say('This account can only read.')
    } catch (e) {
      say(
        e instanceof Error && ['token', 'permission'].includes(e.message)
          ? 'Check the token and its scopes.'
          : 'Couldn’t confirm. Check Jira access and try again.',
      )
    } finally {
      save(false)
    }
  }
  return (
    <section className="jira">
      <div className="jaccounts">
        <header>
          <SettingsLink/><h1>Jira accounts</h1>
          <p>dcc only shows tickets assigned to you.</p>
        </header>
        <div className="jsites">
          {data.accounts.map((a) => {
            const count = data.tickets.filter((t) => t.site === a.site && t.category !== 'done').length
            const expired = a.error === 'token'
            const label = !a.synced
              ? 'Connect'
              : expired
                ? 'Replace token'
                : a.writable
                  ? 'Manage'
                  : 'Allow changes'
            return (
              <section key={a.site}>
                <div className="jaccount">
                  <i className={'mark ' + (a.failed ? 'invalid' : a.synced ? 'done' : '')} />
                  <div>
                    <b>{a.site}.atlassian.net</b>
                    <div className="secondary">
                      {!a.synced
                        ? 'Not connected'
                        : expired
                          ? 'Token expired. Showing tickets from ' +
                            new Date(a.synced).toLocaleDateString('en-US', { month: 'short', day: 'numeric' }) +
                            '.'
                          : a.failed
                            ? 'Jira is temporarily unavailable.'
                            : count + ' open · synced ' + ago(a.synced) + (a.writable ? '' : ' · can read only')}
                    </div>
                  </div>
                  <button
                    disabled={offline || busy}
                    className={expired || !a.synced ? 'primary' : ''}
                    onClick={() => {
                      manage(label === 'Manage' && menu !== a.site ? a.site : '')
                      choose(label === 'Manage' ? '' : a.site)
                    }}
                  >
                    {label}
                  </button>
                </div>
                {(menu === a.site || (edit === a.site && a.synced && !expired)) && (
                  <div className="chips">
                    <button disabled={busy || offline} onClick={() => change(a.site, {})}>
                      Sync now
                    </button>
                    <button onClick={() => choose(a.site)}>Replace token</button>
                    <button
                      disabled={busy || offline}
                      onClick={() => {
                        if (
                          confirm(
                            'Disconnect ' +
                              a.site +
                              ' and remove its imported tickets? DCC projects and manual tasks will stay.',
                          )
                        )
                          void change(a.site, { disconnect: true })
                      }}
                    >
                      Disconnect
                    </button>
                  </div>
                )}
              </section>
            )
          })}
        </div>
        {account && (
          <form
            className="jtoken"
            key={edit}
            onSubmit={(e) => {
              e.preventDefault()
              void change(edit, Object.fromEntries(new FormData(e.currentTarget)))
            }}
          >
            <b>
              {!account.synced
                ? 'Connect '
                : account.writable || account.error === 'token'
                  ? 'Replace the token for '
                  : 'Allow changes for '}
              {edit}
            </b>
            <ol>
              <li>
                <a
                  target="_blank"
                  rel="noreferrer"
                  href="https://id.atlassian.com/manage-profile/security/api-tokens"
                >
                  Open Atlassian’s token page
                </a>{' '}
                and choose “Create API token with scopes”.
              </li>
              <li>
                Pick Jira, then tick <b>read:jira-work</b>, <b>write:jira-work</b> and <b>read:jira-user</b>.
              </li>
              <li>Paste the new token here.</li>
            </ol>
            {!account.synced && (
              <label>
                Email
                <input type="email" name="email" required />
              </label>
            )}
            <label>
              API token
              <input required type="password" name="token" autoComplete="new-password" placeholder="Paste token" />
            </label>
            <div className="between">
              <button className="primary" disabled={offline || busy}>
                {busy ? 'Checking…' : 'Check and save'}
              </button>
              <span className="secondary">
                dcc checks that it can read, create and change tickets before replacing the old one.
              </span>
            </div>
          </form>
        )}
        <div role="status">{offline ? 'Offline' : error}</div>
      </div>
    </section>
  )
}
