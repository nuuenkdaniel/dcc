import { DraftReview } from './Parts'
import type { Planner } from './usePlanner'
import { useState } from 'react'
export function PlannerStatus({
  planner: p,
  showScheduling = true,
}: {
  planner: Planner
  showScheduling?: boolean
}) {
  return (
    <div className="planner-status">
      {showScheduling && <SchedulingWarnings planner={p} />}
      <p role="status">
        {p.message ||
          (!p.disabled && p.pending ? 'Saving…' : p.loadState === 'offline' ? 'Connect to make changes' : '')}
      </p>
      {p.legacyChanges?.length > 0 && (
        <DraftReview title="Review previous device drafts">
          {p.legacyChanges.map((change) => (
            <div key={change.data.id}>
              <p>{change.data.title}</p>
              <button
                type="button"
                disabled={p.disabled || p.pendingIds?.has(change.data.id)}
                onClick={() => p.save(change.kind, change.data, change.version)}
              >
                Save this draft
              </button>
            </div>
          ))}
        </DraftReview>
      )}
    </div>
  )
}
function SchedulingWarnings({ planner: p }: { planner: Planner }) {
  return (
    <>
      {p.actions.some((a) => a.needsRescheduling && !a.completed && !a.dismissed) && (
        <details className="planner-conflict">
          <summary className="disclosure">
            Needs rescheduling ·{' '}
            {p.actions
              .filter((a) => a.needsRescheduling && !a.completed && !a.dismissed)
              .reduce((n, a) => n + a.minutes, 0)}{' '}
            min could not fit
          </summary>
          <p>
            These steps remain saved, but have no feasible date before their deadline. Reduce scope, adjust the
            deadline or free calendar time; the morning rollover retries them.
          </p>
          {p.actions
            .filter((a) => a.needsRescheduling && !a.completed && !a.dismissed)
            .map((a) => (
              <p key={a.id}>
                {a.title} · {a.minutes} min
              </p>
            ))}
        </details>
      )}
    </>
  )
}
export function PlanControls({ planner: p }: { planner: Planner }) {
  const [requesting, setRequesting] = useState(false)
  const timestamp = p.status.last_success
  const validTime = timestamp && Number.isFinite(Date.parse(timestamp))
  return (
    <details className="planner-details">
      <summary className="disclosure">
        Planning{p.status.error ? ' · needs attention' : p.status.requested ? ' · generating…' : ''}
      </summary>
      <div className="planning-control-row">
        <div>
          <strong>Daily planning</strong>
          <p>Replan today’s exam study only. Ask Hermes directly to add project tasks.</p>
        </div>
        <button
          className="secondary-action"
          type="button"
          disabled={p.disabled || requesting || p.status.requested}
          aria-busy={requesting}
          onClick={async () => {
            setRequesting(true)
            try {
              await p.refresh()
            } finally {
              setRequesting(false)
            }
          }}
        >
          {requesting ? 'Requesting…' : p.status.requested ? 'Planning queued…' : 'Plan today again'}
        </button>
      </div>
      {p.status.error && (
        <p role="alert" className="planner-error">
          Planning failed: {p.status.error}
        </p>
      )}
      {p.status.requested && (
        <p className="local-note" role="status">
          Waiting for the planner. Your saved tasks remain available.
        </p>
      )}
      <section className="planning-sync-section" aria-label="Data synchronization">
        <strong>Data sync</strong>
        <p className="planning-hint">Projects and tasks update automatically.</p>
        <PlannerStatus planner={p} showScheduling={false} />
      </section>
      <SchedulingWarnings planner={p} />
      {p.status.summary && (
        <details className="planner-history">
          <summary>Last planner explanation</summary>
          <div className="planner-history-meta">
            {validTime ? (
              <time dateTime={timestamp}>
                {new Date(timestamp).toLocaleString('en-US', {
                  timeZone: 'America/New_York',
                  month: 'short',
                  day: 'numeric',
                  year: 'numeric',
                  hour: 'numeric',
                  minute: '2-digit',
                })}{' '}
                ET
              </time>
            ) : (
              'Generation time unavailable'
            )}
          </div>
          <p>{p.status.summary}</p>
          <p className="planning-hint">
            Historical context, not a live capacity check. Assignment breakdowns and later scheduling changes are
            tracked separately.
          </p>
        </details>
      )}
    </details>
  )
}
