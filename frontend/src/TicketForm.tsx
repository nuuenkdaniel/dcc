import { useEffect, useState } from 'react'
import { AccessibleDialog } from './AccessibleDialog'
import { Icon } from './TicketIcon'
import { jira, type Account, type Field, type Ticket } from './jira'
type Option = { id: string; name: string }
type Form = { type: string; types: Option[]; fields: Field[]; unsupported: boolean }
function Chips({
  label,
  options,
  value,
  set,
}: {
  label: string
  options: Option[]
  value: string
  set: (v: string) => void
}) {
  return (
    <div className="jfield">
      {label}
      <div className="chips">
        {options.map((o) => (
          <button type="button" key={o.id} aria-pressed={o.id === value} onClick={() => set(o.id)}>
            {o.name}
          </button>
        ))}
      </div>
    </div>
  )
}
export function TicketForm({
  sites,
  filter,
  close,
  created,
  offline,
}: {
  sites: Account[]
  filter: string
  close: () => void
  created: (t?: Ticket, message?: string) => void
  offline: boolean
}) {
  const projects = sites
    .filter((a) => a.writable && !a.failed)
    .flatMap((a) => a.projects.map((p) => ({ ...p, site: a.site, value: a.site + ':' + p.id })))
  const [project, pick] = useState(
    projects.find((p) => p.value === (filter || localStorage.getItem('jira.project')))?.value ??
      projects[0]?.value,
  )
  const [title, set] = useState(''),
    [type, select] = useState(''),
    [meta, form] = useState<Form>(),
    [values, fill] = useState<Record<string, string>>({})
  const [busy, save] = useState(false),
    [error, say] = useState(''),
    [requestId] = useState(() => crypto.randomUUID())
  const p = projects.find((v) => v.value === project)
  useEffect(() => {
    let active = true
    if (p)
      jira<Form>('/form', { site: p.site, project: p.id, ...(type ? { type } : {}) })
        .then((m) => {
          if (active) form(m)
        })
        .catch((e) => {
          if (active)
            say(
              e.message === 'unsupported'
                ? 'This project needs a field dcc can’t fill in'
                : 'Couldn’t load the Jira form.',
            )
        })
    return () => {
      active = false
    }
  }, [project, type])
  function dismiss() {
    if (!busy && (!(title || Object.values(values).some(Boolean)) || confirm('Discard this ticket?'))) close()
  }
  const field = (f: Field) => {
    const value = values[f.id] ?? f.initial ?? ''
    const change = (v: string) => fill({ ...values, [f.id]: v })
    const label =
      ({ description: 'Details', priority: 'Priority', duedate: 'Due date' } as Record<string, string>)[f.id] ??
      f.name + (f.required ? ' (required by this project)' : '')
    return f.options.length ? (
      <Chips label={label} key={f.id} value={value} set={change} options={f.options} />
    ) : (
      <label key={f.id}>
        {label}
        {f.kind === 'document' ? (
          <textarea
            required={f.required}
            placeholder="Optional"
            value={value}
            onChange={(e) => change(e.target.value)}
          />
        ) : (
          <input type={f.kind} required={f.required} value={value} onChange={(e) => change(e.target.value)} />
        )}
      </label>
    )
  }
  async function submit() {
    if (!meta || !p || offline || busy || meta.unsupported || !navigator.onLine) return
    save(true)
    try {
      const fields = Object.fromEntries(meta.fields.map((f) => [f.id, values[f.id] ?? f.initial ?? '']))
      const result = await jira<{ ticket?: Ticket; created?: string; unassigned?: boolean }>('/create', {
        project: p.id,
        site: p.site,
        title,
        type: meta.type,
        fields,
        requestId,
      })
      try {
        localStorage.setItem('jira.project', project)
      } catch {
        /* Optional preference. */
      }
      created(
        result.ticket,
        result.ticket
          ? result.ticket.key + ' created and assigned to you'
          : result.created +
              (result.unassigned ? ' was created but not assigned.' : ' was created. Check assignment in Jira.'),
      )
    } catch (e) {
      say(
        e instanceof Error && e.message === 'field'
          ? 'Check the required fields.'
          : "Couldn't confirm. Check the ticket before trying again.",
      )
    } finally {
      save(false)
    }
  }
  return (
    <AccessibleDialog className="jira jdialog" label="New ticket" onClose={dismiss}>
      <form
        className="jnew"
        onSubmit={(e) => {
          e.preventDefault()
          void submit()
        }}
      >
        <div className="between">
          <h2>New ticket</h2>
          <button type="button" className="jclose" aria-label="Close" onClick={dismiss}>
            <Icon name="x" size={22} />
          </button>
        </div>
        <label>
          Title
          <input required maxLength={255} value={title} onChange={(e) => set(e.target.value)} />
        </label>
        <div className="jfield">
          Project
          <div className="chips jprojects">
            {projects.map((v) => (
              <button
                key={v.value}
                type="button"
                aria-pressed={project === v.value}
                onClick={() => {
                  if (project !== v.value) {
                    pick(v.value)
                    select('')
                    form(undefined)
                    say('')
                  }
                }}
              >
                <b>{v.key}</b>
                <small>{v.site}</small>
              </button>
            ))}
          </div>
        </div>
        {meta && (
          <>
            <Chips
              label="Type"
              options={meta.types}
              value={meta.type}
              set={(v) => {
                if (v !== meta.type) {
                  select(v)
                  form(undefined)
                  say('')
                }
              }}
            />
            {meta.fields.filter((f) => !['priority', 'duedate', 'description'].includes(f.id)).map(field)}
            {meta.fields.filter((f) => f.id === 'description').map(field)}
            <div className="jpair">
              {meta.fields.filter((f) => ['priority', 'duedate'].includes(f.id)).map(field)}
            </div>
          </>
        )}
        {(meta?.unsupported || error) && (
          <div role="alert">
            {meta?.unsupported ? 'This project needs a field dcc can’t fill in' : error}{' '}
            <a href={'https://' + p?.site + '.atlassian.net'}>Open in Jira</a>
          </div>
        )}
        <div className="assigned">
          <Icon name="check" />
          Assigned to you
        </div>
        <button
          className="primary"
          disabled={
            offline ||
            busy ||
            !meta ||
            meta.unsupported ||
            meta.fields.some((f) => f.required && !(values[f.id] ?? f.initial)?.trim())
          }
        >
          {busy ? 'Creating in Jira…' : 'Create ticket'}
        </button>
      </form>
    </AccessibleDialog>
  )
}
