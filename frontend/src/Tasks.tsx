import { useState } from 'react'
import { Toggle, Panel } from './Parts'
import { Icon } from './TicketIcon'
import type { Action, Planner } from './usePlanner'
type Task = {
  id: string
  title: string
  date: string
  notes: string
  completed: boolean
  sample?: boolean
  important?: boolean
  deleted?: boolean
}
function category(name = '') {
  const c = name.toLowerCase()
  return 'var(--' + (['school', 'personal', 'club', 'work'].includes(c) ? c : 'ac') + ')'
}
export function TaskRow({
  task: t,
  edit,
  save,
  disabled,
  pending,
  project,
  step,
  place,
  day,
  late,
  source,
}: {
  source?: string
  day?: string
  late?: boolean
  task: Task | Action
  edit: () => void
  save: (t: Task | Action) => void
  disabled: boolean
  pending: boolean
  project?: Planner['projects'][number]
  step?: boolean
  place?: () => void
}) {
  return (
    <div className="row task-line">
      <button
        className="tick"
        aria-label={(t.completed ? 'Reopen ' : 'Finish ') + t.title}
        aria-pressed={t.completed}
        disabled={disabled}
        onClick={() => save({ ...t, completed: !t.completed })}
      >
        <i>{t.completed && <Icon name="check" size={16} />}</i>
      </button>
      <button className="fill task-name" onClick={edit}>
        <span className={t.completed ? 'finished fill' : 'fill'}>{t.title}</span>
        {pending ? (
          <small>Saving…</small>
        ) : place ? (
          <small className="reschedule-meta">
            {[project?.title, 'minutes' in t ? t.minutes + ' min' : ''].filter(Boolean).join(' · ')}
          </small>
        ) : (
          <>
            {source && <small>{source}</small>}
            {day && <small className={late ? 'bad' : ''}>{day}</small>}
            {project && (
              <small>
                <i className="dot" style={{ background: category(project.category) }} />
                {project.title}
              </small>
            )}
            {'minutes' in t && <small>{t.minutes} min</small>}
          </>
        )}
      </button>
      {place ? (
        <button className="quiet" disabled={disabled} onClick={place}>
          Do today
        </button>
      ) : (
        !step && (
          <button
            className="star"
            aria-label={(t.important ? 'Unstar ' : 'Star ') + t.title}
            aria-pressed={!!t.important}
            disabled={disabled}
            onClick={() => save({ ...t, important: !t.important })}
          >
            <svg
              aria-hidden
              width="20"
              height="20"
              viewBox="0 0 24 24"
              fill={t.important ? 'currentColor' : 'none'}
              stroke="currentColor"
              strokeWidth="1.8"
              strokeLinejoin="round"
            >
              <path d="m12 4 2.4 5 5.6.7-4.1 3.8 1.1 5.5-5-2.8L7 19l1.100-5.500L4 9.700 9.600 9z" />
            </svg>
          </button>
        )
      )}
    </div>
  )
}
export function TaskDialog({
  task,
  save,
  close,
  disabled,
}: {
  task: Task | Action
  save: (t: Task | Action, deleted?: boolean) => void
  close: () => void
  disabled: boolean
}) {
  const [t, set] = useState(task)
  const manual = !('projectId' in t),
    project = 'source' in t && t.source === 'manual-project'
  return (
    <Panel
      title="Edit task"
      close={() => {
        if (t === task || confirm('Discard changes?')) close()
      }}
    >
      <label>
        Title
        <input maxLength={240} value={t.title} onChange={(e) => set({ ...t, title: e.target.value })} />
      </label>
      {(manual || project) && (
        <div className="row">
          <label className="fill">
            Day
            <input type="date" value={t.date} onChange={(e) => set({ ...t, date: e.target.value })} />
          </label>
          {project && (
            <label className="fill">
              Minutes
              <input
                type="number"
                min={5}
                max={180}
                value={t.minutes}
                onChange={(e) => set({ ...t, minutes: +e.target.value })}
              />
            </label>
          )}
        </div>
      )}
      <label>
        Notes
        <textarea
          rows={3}
          maxLength={4000}
          placeholder="Optional"
          value={t.notes}
          onChange={(e) => set({ ...t, notes: e.target.value })}
        />
      </label>
      {manual || project ? (
        <Toggle label="Star this task" on={!!t.important} change={(important) => set({ ...t, important })} />
      ) : (
        t.completed && (
          <div>
            How did it go?{' '}
            <div className="row wrap">
              {['comfortable', 'review'].map((f) => (
                <button
                  key={f}
                  className="chip"
                  aria-pressed={t.feedback === f}
                  onClick={() => set({ ...t, feedback: f })}
                >
                  {f === 'review' ? 'Needs review' : 'Comfortable'}
                </button>
              ))}
            </div>
          </div>
        )
      )}
      <div className="row">
        <button
          className="solid fill"
          disabled={
            disabled ||
            !t.title.trim() ||
            ((manual || project) && !t.date) ||
            (project && (!Number.isInteger(t.minutes) || t.minutes < 5 || t.minutes > 180))
          }
          onClick={() => save(t)}
        >
          Save task
        </button>
        <button
          className="danger"
          disabled={disabled}
          onClick={() =>
            save('projectId' in task ? { ...task, dismissed: true } : { ...task, deleted: true }, true)
          }
        >
          Delete
        </button>
      </div>
    </Panel>
  )
}
