import { Header, Panel, More, Round, Switcher, go, useQuery } from './Parts'
import { TaskRow, TaskDialog } from './Tasks'
import { Icon } from './TicketIcon'
import { Mark } from './Mark'
import { PlannerStatus } from './PlannerStatus'
import './projects.css'
import { useEffect, useRef, useState } from 'react'
import type { Planner, Project, Action } from './usePlanner'
import { protectedFetch } from './auth'
function followTicket(event: React.MouseEvent<HTMLAnchorElement>) {
  if (event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return
  event.preventDefault()
  go(event.currentTarget.pathname + event.currentTarget.search)
}
type Suggestion = { id: string; selected: boolean; title: string; date: string; minutes: number; notes: string }
const emptyManual = (projectId: string): Action => ({
  id: crypto.randomUUID(),
  source: 'manual-project',
  projectId,
  title: '',
  date: '',
  minutes: 30,
  notes: '',
  completed: false,
  dismissed: false,
})
const validSuggestion = (suggestion: Suggestion) => {
  if (
    !suggestion.title.trim() ||
    suggestion.title.length > 240 ||
    !/^\d{4}-\d{2}-\d{2}$/.test(suggestion.date) ||
    !Number.isInteger(suggestion.minutes) ||
    suggestion.minutes < 5 ||
    suggestion.minutes > 180 ||
    suggestion.notes.length > 4000
  )
    return false
  const parsed = new Date(suggestion.date + 'T00:00:00Z')
  return Number.isFinite(parsed.getTime()) && parsed.toISOString().slice(0, 10) === suggestion.date
}
function ProjectCard({ project, planner: p, onEdit }: { project: Project; planner: Planner; onEdit: () => void }) {
  const archived = project.status === 'archived'
  const actions = p.actions.filter((action) => action.projectId === project.id && !action.dismissed)
  const complete = actions.filter((action) => action.completed).length
  const [prompt, setPrompt] = useState(''),
    [windowStart, setWindowStart] = useState(''),
    [windowEnd, setWindowEnd] = useState('')
  const [suggestions, setSuggestions] = useState<Suggestion[]>([]),
    [previewing, setPreviewing] = useState(false),
    [previewError, setPreviewError] = useState('')
  const previewRequest = useRef<{ id: number; controller: AbortController } | null>(null),
    requestId = useRef(0)
  const queuedSuggestionIds = useRef(new Set<string>())
  const cancelPreview = () => {
    requestId.current++
    previewRequest.current?.controller.abort()
    previewRequest.current = null
    setPreviewing(false)
  }
  useEffect(() => () => cancelPreview(), [])
  const preview = async () => {
    cancelPreview()
    setPreviewError('')
    setPreviewing(true)
    const id = ++requestId.current,
      controller = new AbortController(),
      timer = window.setTimeout(() => controller.abort(), 150000)
    previewRequest.current = { id, controller }
    try {
      const dateWindow = windowStart || windowEnd ? { start: windowStart, end: windowEnd } : undefined
      const response = await protectedFetch('/api/v1/planner/custom-project-preview', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ projectId: project.id, prompt, ...(dateWindow ? { dateWindow } : {}) }),
        signal: controller.signal,
      })
      const result = (await response.json()) as {
        suggestions?: Omit<Suggestion, 'id' | 'selected'>[]
        error?: string
      }
      if (id !== requestId.current) return
      if (!response.ok || !Array.isArray(result.suggestions))
        throw Error(result.error ?? 'Could not preview suggestions')
      setSuggestions(
        result.suggestions.map((item) => ({
          ...item,
          id: crypto.randomUUID(),
          selected: validSuggestion({ ...item, id: '', selected: true }),
        })),
      )
    } catch (error) {
      if (id === requestId.current && !(error instanceof DOMException && error.name === 'AbortError'))
        setPreviewError(error instanceof Error ? error.message : 'Could not preview suggestions')
    } finally {
      window.clearTimeout(timer)
      if (id === requestId.current) {
        previewRequest.current = null
        setPreviewing(false)
      }
    }
  }
  const saveSuggestions = () => {
    const saved = new Set<string>()
    for (const suggestion of suggestions) {
      if (!suggestion.selected || queuedSuggestionIds.current.has(suggestion.id)) continue
      if (
        p.save(
          'action',
          {
            id: suggestion.id,
            source: 'manual-project',
            origin: 'hermes',
            projectId: project.id,
            title: suggestion.title,
            date: suggestion.date,
            minutes: suggestion.minutes,
            notes: suggestion.notes,
            completed: false,
            dismissed: false,
          },
          0,
        )
      ) {
        queuedSuggestionIds.current.add(suggestion.id)
        saved.add(suggestion.id)
      }
    }
    setSuggestions((current) =>
      current.filter((suggestion) => !saved.has(suggestion.id) && !queuedSuggestionIds.current.has(suggestion.id)),
    )
  }
  const [taskVersion, version] = useState<number>()
  const [asking, setAsking] = useState(false),
    [more, M] = useState(false),
    [title, T] = useState(''),
    [edit, E] = useState<Action>(),
    [added, A] = useState<Action>(),
    [undo, U] = useState<Action>()
  const today = new Date().toLocaleDateString('en-CA')
  const selected = suggestions.filter((t) => t.selected && validSuggestion(t))
  const jira = !!project.jiraSite || !!project.jiraKey
  const close = () => {
    if (prompt && !confirm('Discard changes?')) return
    cancelPreview()
    setAsking(false)
    setPrompt('')
    setSuggestions([])
    M(false)
  }
  const group = (t: Action) =>
    t.completed ? 'Done' : !t.date || t.needsRescheduling ? 'Needs a day' : t.date <= today ? 'Today' : 'Coming up'
  useEffect(() => {
    const id = setTimeout(() => {
      A(undefined)
      U(undefined)
    }, 6000)
    return () => clearTimeout(id)
  }, [added, undo])
  const pending = p.pendingIds?.has(project.id)
  const minutes =
    actions.filter((a) => !a.completed).reduce((n, t) => n + t.minutes, 0) || project.remainingMinutes
  return (
    <article className="detail tile stack">
      <button className="narrow text" onClick={() => go('/projects')}>
        <Icon name="back" />
        Projects
      </button>
      <div className="row wrap">
        <div className="fill">
          <Category project={project} />
          {project.origin === 'hermes' && ' · Added by Hermes'}
        </div>
        <Round icon="edit" label={'Edit ' + project.title} disabled={pending || p.disabled} onClick={onEdit} />
        <button
          className="quiet"
          disabled={p.disabled || pending}
          onClick={() =>
            p.save('project', { ...project, status: archived ? 'active' : 'archived' }, p.versionOf(project.id))
          }
        >
          <Icon name="archive" />
          {archived ? 'Restore' : 'Archive'}
        </button>
      </div>
      <h2>{project.title}</h2>
      {project.description && <p className="project-description">{project.description}</p>}
      {project.planSummary && <p className="mu">{project.planSummary}</p>}
      {project.planError && <p className="banner bad">{project.planError}</p>}
      <div className="row stats">
        {[
          ['Due', project.deadline ? dateLabel(project.deadline) : 'None'],
          jira
            ? ['Open', actions.length - complete + ' tickets']
            : ['Time left', Math.floor(minutes / 60) + ' h ' + (minutes % 60) + ' min'],
          ['Priority', priorities[project.importance - 1]],
        ].map(([key, value]) => (
          <div key={key} className="fill">
            <small>{key}</small>
            <b>{value}</b>
          </div>
        ))}
      </div>
      <Progress project={project} actions={actions} detail />
      {jira ? (
        <>
          <div className="row">
            <h3>Your tickets</h3>
            <span className="fill" />
            <a onClick={followTicket} href="/tickets">Open Tickets</a>
          </div>
          <div className="ticket-links">
          {actions.map((t) => (
            <a
              className="row ticket-link"
              key={t.id}
              onClick={followTicket} href={'/tickets?ticket=' + encodeURIComponent(t.jiraSite + ':' + t.jiraKey)}
            >
              <i aria-hidden className={'mark ' + (t.completed ? 'done' : /^(to do|backlog|selected|open|new)$/i.test(t.jiraStatus ?? '') ? 'new' : 'indeterminate')} />
              <span className={t.completed ? 'mu' : undefined}>{t.title}
                <small>{t.jiraKey} · {t.jiraStatus}</small>
              </span>
            </a>
          ))}
          </div>
        </>
      ) : (
        <>
          {!archived && (
            <div className="row wrap project-add">
              <form
                className="row add-row"
                onSubmit={(e) => {
                  e.preventDefault()
                  if (!title.trim()) return
                  const task = { ...emptyManual(project.id), title: title.trim(), date: today }
                  if (p.save('action', task, 0)) {
                    T('')
                    A(task)
                  }
                }}
              >
                <Icon name="plus" />
                <input
                  value={title}
                  maxLength={240}
                  aria-label="Add a task"
                  placeholder="Add a task"
                  onChange={(e) => T(e.target.value)}
                />
                <button className="text" disabled={p.disabled}>
                  Add
                </button>
              </form>
              <button className="text" disabled={p.disabled} onClick={() => setAsking(true)}>
                <Mark />
                Ask Hermes to plan
              </button>
            </div>
          )}
          {['Today', 'Needs a day', 'Coming up', 'Done'].map((label) => {
            const list = actions.filter((a) => group(a) === label).sort((a, b) => a.date.localeCompare(b.date))
            return list.length ? (
              <section key={label}>
                <h3>{label}</h3>
                {list.map((t) =>
                  t.source === 'jira' ? (
                    <div className="row" key={t.id}>
                      <span>Jira</span> <a onClick={followTicket} href={'/tickets?ticket=' + t.jiraSite + ':' + t.jiraKey}>{t.jiraKey}</a>
                      {t.title} {t.jiraStatus}
                    </div>
                  ) : (
                    <TaskRow
                      key={t.id}
                      task={t}
                      pending={!!p.pendingIds?.has(t.id)}
                      disabled={p.disabled || p.pendingIds?.has(t.id)}
                      edit={() => {
                        version(p.versionOf(t.id))
                        E(t)
                      }}
                      save={(next) => p.save('action', next as Action)}
                      source={actions.some((a) => a.source === 'jira') ? 'Manual' : undefined}
                      day={t.date === today ? 'Today' : t.date ? dateLabel(t.date) : 'No day yet'}
                      late={!!t.date && t.date < today && !t.completed}
                    />
                  ),
                )}
              </section>
            ) : null
          })}
          {!actions.length && <p>No tasks yet.</p>}
        </>
      )}
      {project.resources?.map((r, i) => (
        <div className="row attachment" key={i}>
          <Icon name="clip" />
          {r.name}
        </div>
      ))}
      {p.failed?.kind === 'action' && (p.failed.data as Action).projectId === project.id && (
        <button
          onClick={() => {
            version(p.versionOf(p.failed!.data.id))
            E(p.failed!.data as Action)
          }}
        >
          Edit failed task
        </button>
      )}
      {edit && (
        <TaskDialog
          task={edit}
          disabled={p.disabled || !!p.pendingIds?.has(edit.id)}
          save={(t, del) => {
            if (p.save('action', t as Action, taskVersion)) {
              if (del) U(edit)
              E(undefined)
            }
          }}
          close={() => E(undefined)}
        />
      )}
      {added && !p.pendingIds?.has(added.id) && actions.some((t) => t.id === added.id) && (
        <div role="status" className="notice">
          Added for today
          <button
            onClick={() => {
              version(p.versionOf(added.id))
              E(added)
              A(undefined)
            }}
          >
            Edit
          </button>
        </div>
      )}
      {undo && (
        <div className="notice" role="status">
          Task removed
          <button
            disabled={!!p.pendingIds?.has(undo.id)}
            onClick={() => {
              if (p.save('action', undo)) U(undefined)
            }}
          >
            Undo
          </button>
        </div>
      )}
      {asking && (
        <Panel title="Plan with Hermes" close={close}>
          <p className="mu">Hermes suggests tasks for {project.title}. Nothing is added until you say so.</p>
          <label>
            What should it plan?
            <textarea required maxLength={4000} value={prompt} onChange={(e) => setPrompt(e.target.value)} />
          </label>
          {previewing ? (
            <button onClick={cancelPreview}>Cancel</button>
          ) : (
            <button
              className="quiet suggest-tasks"
              disabled={p.disabled || !prompt.trim() || !!windowStart !== !!windowEnd || windowStart > windowEnd}
              onClick={preview}
            >
              <Mark /> Suggest tasks
            </button>
          )}
          <More open={more} change={M} />
          {more && (
            <div className="row">
              <label className="fill">
                From
                <input type="date" value={windowStart} onChange={(e) => setWindowStart(e.target.value)} />
              </label>
              <label className="fill">
                To
                <input type="date" value={windowEnd} onChange={(e) => setWindowEnd(e.target.value)} />
              </label>
            </div>
          )}
          {previewError && <p role="alert">{previewError}</p>}
          {!!suggestions.length && <div className="suggestions">
          {suggestions.map((t) => (
            <label key={t.id} className="suggest">
              <input
                type="checkbox"
                disabled={!validSuggestion(t)}
                checked={t.selected}
                onChange={() =>
                  setSuggestions((items) =>
                    items.map((v) => (v.id === t.id ? { ...v, selected: !v.selected } : v)),
                  )
                }
              />
              {t.title}
              <small>
                {validSuggestion(t)
                  ? dateLabel(t.date) + ' · ' + t.minutes + ' min'
                  : 'Needs a valid title, date, notes and 5–180 minutes.'}
              </small>
            </label>
          ))}
          </div>}
          {!!suggestions.length && (
            <button
              className="solid"
              disabled={!selected.length || previewing || p.disabled}
              onClick={saveSuggestions}
            >
              Add {selected.length} {selected.length === 1 ? 'task' : 'tasks'}
            </button>
          )}
        </Panel>
      )}
    </article>
  )
}
const priorities = ['Low', 'Medium', 'High']
const dateLabel = (v: string, weekday = true) =>
  new Date(v + 'T12:00').toLocaleDateString('en-US', {
    weekday: weekday ? 'short' : undefined,
    day: 'numeric',
    month: 'short',
  })
function Category({ project }: { project: Project }) {
  return (
    <span
      className="row"
      style={{ color: 'var(--' + project.category + ')', textTransform: 'capitalize', fontSize: 13, gap: 6 }}
    >
      <i className="dot" style={{ background: 'var(--' + project.category + ')' }} />
      {project.category}
    </span>
  )
}
function Progress({ project, actions, detail }: { project: Project; actions: Action[]; detail?: boolean }) {
  const done = actions.filter((t) => t.completed).length
  return (
    <span className="row mu" style={{ fontSize: 13, gap: 12 }}>
      <span className="track fill">
        <i
          style={{
            width: (100 * done) / (actions.length || 1) + '%',
            background: 'var(--' + project.category + ')',
          }}
        />
      </span>
      {done} of {actions.length}
      {detail ? ' done' : ''}
    </span>
  )
}
export function Projects({ planner: p }: { planner: Planner }) {
  const archivedProjects = p.projects.filter((project) => project.status === 'archived')
  const [draft, updateDraft] = useState<Project | null>(null)
  const formVersion = useRef(0)
  function setDraft(next: Project | null) {
    formVersion.current++
    setUploading(false)
    setUploadError('')
    updateDraft(next)
  }
  const [baseVersion, setBaseVersion] = useState(0)
  const [uploading, setUploading] = useState(false),
    [uploadError, setUploadError] = useState('')
  const newProject = () => {
    setBaseVersion(0)
    setDraft({
      id: crypto.randomUUID(),
      title: '',
      category: 'school',
      description: '',
      deadline: '',
      importance: 2,
      remainingMinutes: 60,
      progress: '',
      status: 'active',
    })
  }
  const field = (patch: Partial<Project>) => updateDraft(current => current && { ...current, ...patch })
  const upload = async (file: File) => {
    const version = formVersion.current
    setUploading(true)
    setUploadError('')
    try {
      if (file.size > 5 * 1024 * 1024) throw Error('Maximum file size is 5 MB')
      let binary = ''
      for (const byte of new Uint8Array(await file.arrayBuffer())) binary += String.fromCharCode(byte)
      const response = await protectedFetch('/api/v1/planner/material', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ name: file.name, content: btoa(binary) }),
      })
      if (!response.ok) throw Error('Could not read this file')
      const resource = (await response.json()) as { name: string; text: string }
      if (formVersion.current === version) {
        updateDraft(current => current && { ...current, resources: [...(current.resources ?? []), resource] })
      }
    } catch (error) {
      if (formVersion.current === version) setUploadError(error instanceof Error ? error.message : 'Could not read this file')
    } finally {
      if (formVersion.current === version) setUploading(false)
    }
  }
  const id = useQuery('project')
  const [tab, tabTo] = useState('Active'),
    [more, M] = useState(false),
    [dirty, F] = useState(false)
  const active = p.projects
    .filter((v) => v.status !== 'archived')
    .sort((a, b) => Number(a.status === 'complete') - Number(b.status === 'complete'))
  const target = p.projects.find((project) => project.id === id)
  useEffect(() => {
    if (target) tabTo(target.status === 'archived' ? 'Archived' : 'Active')
  }, [id, target?.status])
  const list = tab === 'Active' ? active : archivedProjects
  const chosen = id ? target : list[0]
  const close = () => {
    if (!dirty || confirm('Discard changes?')) {
      setDraft(null)
      M(false)
      F(false)
      setUploadError('')
    }
  }
  return (
    <section className="in projects-new">
      <Header title="Projects" line={active.length + ' active projects'}>
        <button className="solid" disabled={p.disabled} onClick={newProject}>
          <Icon name="plus" />
          New project
        </button>
      </Header>
      {p.failed?.kind === 'project' && (
        <button
          disabled={p.disabled}
          onClick={() => {
            const failed = p.failed!
            setBaseVersion(p.versionOf(failed.data.id))
            setDraft(failed.data as Project)
          }}
        >
          Edit failed project
        </button>
      )}
      <div className="md" data-open={!!id && !!chosen}>
        <section className="list stack" aria-label="Your projects">
          <Switcher
            options={['Active', 'Archived']}
            value={tab}
            change={(t) => {
              tabTo(t)
              go('/projects')
            }}
          />
          {!list.length && (
            <p>
              {p.loadState === 'loading'
                ? 'Loading…'
                : tab === 'Archived'
                  ? 'No archived projects yet.'
                  : 'No projects here yet.'}
            </p>
          )}
          {list.map((v) => {
            const actions = p.actions.filter((a) => a.projectId === v.id && !a.dismissed)
            const next = actions
              .filter((a) => !a.completed)
              .sort((a, b) => (a.date || '9999').localeCompare(b.date || '9999'))[0]
            return (
              <button
                key={v.id}
                className="project-choice"
                aria-pressed={chosen === v}
                onClick={() => go('/projects?project=' + encodeURIComponent(v.id))}
              >
                <span className="row">
                  <Category project={v} />
                  <span className="fill" />
                  {p.pendingIds?.has(v.id)
                    ? 'Saving…'
                    : v.status === 'complete'
                      ? 'Complete'
                      : v.deadline
                        ? 'Due ' + dateLabel(v.deadline, false)
                        : 'No due date'}
                </span>
                <b>{v.title}</b>
                <Progress actions={actions} project={v} />
                <span className="mu">
                  {next ? 'Next: ' + next.title : v.status === 'complete' ? 'Complete' : 'No open tasks'}
                </span>
              </button>
            )
          })}
        </section>
        {chosen && (
          <ProjectCard
            project={chosen}
            key={chosen.id}
            planner={p}
            onEdit={() => {
              setBaseVersion(p.versionOf(chosen.id))
              setDraft(chosen)
            }}
          />
        )}
      </div>
      {draft && (
        <Panel title={baseVersion ? 'Edit project' : 'New project'} close={close}>
          <form
            className="stack"
            onChange={() => F(true)}
            onSubmit={(e) => {
              e.preventDefault()
              if (p.save('project', draft, baseVersion)) {
                setDraft(null)
                M(false)
                F(false)
                go('/projects?project=' + draft.id)
              }
            }}
          >
            <label>
              Title
              <input
                required
                maxLength={240}
                placeholder="What are you working on?"
                value={draft.title}
                onChange={(e) => field({ title: e.target.value })}
              />
            </label>
            <div className="caption">
              Category
              <div className="row wrap">
                {['personal', 'school', 'work', 'club'].map((category) => (
                  <button
                    className="chip"
                    type="button"
                    key={category}
                    aria-pressed={draft.category === category}
                    onClick={() => {
                      field({ category })
                      F(true)
                    }}
                  >
                    <Category project={{ ...draft, category }} />
                  </button>
                ))}
              </div>
            </div>
            <div className="row wrap priority">
              <label className="fill">
                Due date
                <input type="date" value={draft.deadline} onChange={(e) => field({ deadline: e.target.value })} />
              </label>
              <div className="caption">
                Priority
                <div className="row wrap">
                  {priorities.map((item, i) => (
                    <button
                      className="chip"
                      type="button"
                      key={item}
                      aria-pressed={draft.importance === i + 1}
                      onClick={() => {
                        field({ importance: i + 1 })
                        F(true)
                      }}
                    >
                      {item}
                    </button>
                  ))}
                </div>
              </div>
            </div>
            <label>
              Details
              <textarea
                maxLength={12000}
                placeholder="Optional"
                value={draft.description}
                onChange={(event) => field({ description: event.target.value })}
              />
            </label>
            <label className="upload">
              <Icon name="clip" />
              Attach a brief or notes
              <input
                className="project-file-input"
                type="file"
                accept=".pdf,.txt,.md"
                disabled={uploading}
                onChange={(event) => {
                  const file = event.target.files?.[0]
                  if (file) void upload(file)
                }}
              />
            </label>
            {draft.resources?.map((resource, index) => (
              <small key={`${resource.name}-${index}`}>{resource.name}</small>
            ))}
            {uploadError && <p role="alert">{uploadError}</p>}
            <More open={more} change={M} />
            {more && (
              <>
                {' '}
                <label>
                  Time estimate (minutes, editable)
                  <input
                    type="number"
                    required
                    min={0}
                    max={100000}
                    value={draft.remainingMinutes}
                    onChange={(event) => field({ remainingMinutes: Number(event.target.value) })}
                  />
                </label>
                <label>
                  Progress
                  <textarea
                    maxLength={4000}
                    value={draft.progress}
                    onChange={(event) => field({ progress: event.target.value })}
                  />
                </label>
                <label>
                  Project status
                  <select value={draft.status} onChange={(event) => field({ status: event.target.value })}>
                    <option value="active">Active</option>
                    <option value="complete">Complete</option>
                    <option value="archived">Archived</option>
                  </select>
                </label>
              </>
            )}
            <button disabled={uploading || p.disabled || !draft.title.trim()} className="solid">
              Save project
            </button>
          </form>
        </Panel>
      )}
      <PlannerStatus planner={p} showScheduling={false} />
    </section>
  )
}
