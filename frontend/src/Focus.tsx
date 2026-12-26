import { useRef, useState, useEffect } from 'react'
import { Header, Round } from './Parts'
import { Icon } from './TicketIcon'
import { type MiniTimer } from './focusTimer'
import { useBrowserTimer } from './timerContext'
import { startFocusTimer, canReorderFocusTimers, reorderFocusTimers } from './focusTimer'
const formatTime = (seconds: number) =>
  `${String(Math.floor(seconds / 60)).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')}`
export function PomodoroView() {
  const {
    document: { timer, focusMinutes, breakMinutes },
    setTimer,
    setFocusMinutes,
    setBreakMinutes,
    warning,
    owned,
    retryOwnership,
  } = useBrowserTimer()
  const { phase, sessionRemainingMs, running, miniTimers, activeMiniId } = timer
  const [miniName, setMiniName] = useState('')
  const [miniMinutes, setMiniMinutes] = useState(25)
  const timerListRef = useRef<HTMLDivElement>(null)
  const pendingTimerScroll = useRef<string | null>(null)
  const [orderNotice, setOrderNotice] = useState('')
  const canReorder = owned && canReorderFocusTimers(timer)
  useEffect(() => {
    const id = pendingTimerScroll.current
    if (!id) return
    pendingTimerScroll.current = null
    timerListRef.current
      ?.querySelector<HTMLElement>(`[data-timer-id="${CSS.escape(id)}"]`)
      ?.scrollIntoView?.({ block: 'nearest' })
  }, [miniTimers])
  const moveTimer = (id: string, target: string) => {
    let notice = ''
    const applied = setTimer((current) => {
      const next = reorderFocusTimers(current, id, target)
      if (next !== current) {
        const index = next.miniTimers.findIndex((item) => item.id === id)
        notice = `${next.miniTimers[index].name} moved to position ${index + 1}`
      }
      return next
    })
    setOrderNotice(applied ? notice : '')
  }

  const addMiniTimer = () => {
    const name = miniName.trim()
    const minutes = Math.min(120, Math.max(1, miniMinutes))
    if (!name) return
    const miniTimer: MiniTimer = {
      id: crypto.randomUUID(),
      name,
      duration: minutes * 60,
      remainingMs: minutes * 60_000,
    }
    pendingTimerScroll.current = miniTimer.id
    setTimer((current) => ({
      ...current,
      sessionRemainingMs:
        current.miniTimers.length === 0 &&
        current.phase === 'focus' &&
        !current.running &&
        current.sessionStarted !== true
          ? miniTimer.duration * 1000
          : current.sessionRemainingMs,
      miniTimers: [...current.miniTimers, miniTimer],
    }))
    setMiniName('')
  }

  const setDuration = (kind: 'focus' | 'break', value: number) => {
    const maximum = kind === 'focus' ? 180 : 60
    const minutes = Math.min(maximum, Math.max(1, value || 1))
    if (kind === 'focus') {
      setFocusMinutes(minutes)
      if (phase === 'focus' && !running && miniTimers.length === 0)
        setTimer((current) => ({ ...current, sessionRemainingMs: minutes * 60_000 }))
    } else {
      setBreakMinutes(minutes)
      if (phase === 'break' && !running)
        setTimer((current) => ({ ...current, sessionRemainingMs: minutes * 60_000 }))
    }
  }

  const resetSession = () => {
    setTimer((current) => {
      const resetMiniTimers = current.miniTimers.map((item) => ({ ...item, remainingMs: item.duration * 1000 }))
      return {
        ...current,
        running: false,
        sessionStarted: false,
        phase: 'focus',
        activeMiniId: null,
        sessionRemainingMs: (resetMiniTimers[0]?.duration ?? 0) * 1000 || focusMinutes * 60_000,
        miniTimers: resetMiniTimers,
      }
    })
  }

  const toggleSession = () => {
    if (running) {
      setTimer((current) => ({ ...current, running: false }))
      return
    }
    setTimer((current) => startFocusTimer(current, focusMinutes * 60000))
  }

  const phaseLabel = phase === 'focus' ? 'Focus' : 'Break'
  const activeMini = miniTimers.find((timer) => timer.id === activeMiniId)
  const sessionRemaining = Math.ceil(sessionRemainingMs / 1000)
  const currentDuration =
    phase === 'break'
      ? breakMinutes * 60
      : (activeMini?.duration ??
        (timer.sessionStarted ? focusMinutes * 60 : (miniTimers[0]?.duration ?? focusMinutes * 60)))

  const total = miniTimers.reduce((n, t) => n + t.duration / 60, 0)
  const step = activeMini || (!timer.sessionStarted ? miniTimers[0] : undefined)
  const length = (label: string, n: number, max: number, by: number, change: (n: number) => void) => (
    <div className="row wrap length">
      <span className="fill">{label}</span>
      <div className="row">
        <button
          aria-label={'Decrease ' + label}
          disabled={!owned || n <= 1}
          onClick={() => change(Math.max(1, Math.ceil(n / by) * by - by))}
        >
          −
        </button>
        <span>{n} min</span>
        <button
          aria-label={'Increase ' + label}
          disabled={!owned || n >= max}
          onClick={() => change(Math.min(max, Math.floor(n / by) * by + by))}
        >
          +
        </button>
      </div>
    </div>
  )
  return (
    <section className="in focus-new" id="pomodoro">
      <Header
        title="Focus"
        line={
          total
            ? (total >= 60 ? Math.floor(total / 60) + ' h ' : '') +
              (total % 60) +
              ' min in ' +
              miniTimers.length +
              ' steps'
            : focusMinutes + ' min'
        }
      />
      {(!owned || warning) && (
        <p className="banner" role="status">
          {warning}
          {!owned && <button onClick={retryOwnership}>Use it here</button>}
        </p>
      )}
      <div className="cols">
        <section className="fill clock stack" aria-label="Timer">
          <div className="dial">
            <svg viewBox="0 0 360 360" aria-hidden="true" fill="none" strokeWidth="16">
              <circle stroke="var(--sf2)" cx="180" cy="180" r="160" />
              <circle
                stroke="var(--ac)"
                strokeLinecap="round"
                strokeDasharray={320 * Math.PI}
                strokeDashoffset={320 * Math.PI * (1 - sessionRemainingMs / (currentDuration * 1000))}
                cx="180"
                cy="180"
                r="160"
              />
            </svg>
            <div className="stack">
              <span id="focus-clock-heading">
                {phase === 'break' || !step
                  ? phaseLabel
                  : 'Step ' + (miniTimers.indexOf(step) + 1) + ' of ' + miniTimers.length}
              </span>
              <output data-testid="session-time" aria-live="off">
                {formatTime(sessionRemaining)}
              </output>
              <span className="focus-status">
                {phase === 'break'
                  ? 'Take a breath'
                  : step?.name || (timer.sessionStarted ? 'Stay with the task' : 'One session')}
              </span>
            </div>
          </div>
          <div className="row">
            <Round icon="reset" label="Start over" disabled={!owned} onClick={resetSession} />
            <button className="solid" disabled={!owned || sessionRemainingMs === 0} onClick={toggleSession}>
              <Icon name={running ? 'pause' : 'play'} size={22} />
              {running
                ? 'Pause'
                : sessionRemainingMs < currentDuration * 1000 || (timer.sessionStarted && phase === 'focus')
                  ? 'Resume'
                  : 'Start'}
            </button>
          </div>
          <p className="mu">The timer keeps its place if you reload this tab.</p>
        </section>
        <div className="stack aside">
          <section className="tile stack" ref={timerListRef}>
            <h3>Steps</h3>
            <div hidden={!miniTimers.length}>
              {miniTimers.map((t, i) => (
                <div key={t.id} className="step-meter">
                  <div className="row timer-step" data-timer-id={t.id}>
                    <div className="fill">
                      <b className={t.remainingMs === 0 ? 'finished-step' : t === step ? 'current-step' : undefined}>{t.name}</b>
                      <small aria-label={formatTime(Math.ceil(t.remainingMs / 1000))}>
                        {t.duration / 60} min{' '}
                        <b style={{ color: t.remainingMs === 0 ? 'var(--personal)' : 'var(--ac)' }}>
                          {t.remainingMs === 0 ? 'Done' : t === step ? 'Now' : ''}
                        </b>
                      </small>
                    </div>
                    {[-1, 1].map((dir) => (
                      <Round
                        key={dir} size={16}
                        label={'Move ' + t.name + (dir < 0 ? ' up' : ' down')}
                        icon={dir < 0 ? 'up' : 'down'}
                        disabled={!canReorder || !miniTimers[i + dir]}
                        onClick={() => moveTimer(t.id, miniTimers[i + dir].id)}
                      />
                    ))}
                    <Round
                      icon="x" size={16}
                      label={'Remove ' + t.name}
                      disabled={!owned || running}
                      onClick={() =>
                        setTimer((current) => ({
                          ...current,
                          miniTimers: current.miniTimers.filter((x) => x.id !== t.id),
                          activeMiniId: current.activeMiniId === t.id ? null : current.activeMiniId,
                        }))
                      }
                    />
                  </div>
                  <div className="step-progress">
                    <div style={{ width: 100 * Math.max(0, 1 - t.remainingMs / (t.duration * 1000)) + '%' }} />
                  </div>
                </div>
              ))}
            </div>
            {!canReorder && miniTimers.length > 0 && <small className="mu">Start over to change the order.</small>}
            <span role="status" className="sr-only">
              {orderNotice}
            </span>
            <form
              className="add-row row"
              onSubmit={(e) => {
                e.preventDefault()
                if (owned) addMiniTimer()
              }}
            >
              <Icon name="plus" />
              <input
                maxLength={120}
                placeholder="Add a step"
                aria-label="Add a step"
                value={miniName}
                onChange={(e) => setMiniName(e.target.value)}
              />
              <button className="text" disabled={!owned}>
                Add
              </button>
            </form>
          </section>
          <section className="tile stack">
            <h3>Lengths</h3>
            {length('Step length', miniMinutes, 120, 5, setMiniMinutes)}
            {length('Focus on its own', focusMinutes, 180, 5, (n) => setDuration('focus', n))}
            {length('Break', breakMinutes, 60, 1, (n) => setDuration('break', n))}
          </section>
        </div>
      </div>
    </section>
  )
}
