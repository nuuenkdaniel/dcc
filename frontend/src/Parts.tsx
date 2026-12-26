import { useState, useLayoutEffect, useRef } from 'react'
import type { ReactNode } from 'react'
import { Icon } from './TicketIcon'
import { AccessibleDialog } from './AccessibleDialog'

export function go(url: string) {
  if (location.pathname + location.search !== url) history.pushState({}, '', url)
  window.dispatchEvent(new PopStateEvent('popstate'))
}
export function SettingsLink() {
  return (
    <a
      className="round settings-link"
      aria-label="Settings"
      href="/settings"
      onClick={(e) => {
        if (!e.ctrlKey && !e.metaKey) {
          e.preventDefault()
          go('/settings')
        }
      }}
    >
      <Icon name="gear" size={20} />
    </a>
  )
}
export function Header({ title, line, children }: { title: ReactNode; line?: ReactNode; children?: ReactNode }) {
  return (
    <header className="row heading">
      <div className="fill">
        <h1>{title}</h1>
        {line && <p>{line}</p>}
      </div>
      <div className="row">
        {children}
        <SettingsLink />
      </div>
    </header>
  )
}
export function Round({
  icon,
  label,
  size = 20,
  onClick,
  disabled,
}: {
  icon: string
  size?: number
  label: string
  onClick: () => void
  disabled?: boolean
}) {
  return (
    <button type="button" className="round" aria-label={label} disabled={disabled} onClick={onClick}>
      <Icon name={icon} size={size} />
    </button>
  )
}
export function Switcher({
  options,
  value,
  change,
}: {
  options: string[]
  value: string
  change: (s: string) => void
}) {
  const bar = useRef<HTMLDivElement>(null)
  useLayoutEffect(() => {
    const node = bar.current!
    const pill = node.querySelector('i')!
    const active = node.querySelector('button[aria-pressed=true]')
    if (!active) return
    function measure() {
      const selected = active!.getBoundingClientRect()
      pill.style.width = selected.width + 'px'
      pill.style.transform = 'translateX(' + (selected.left - node.getBoundingClientRect().left - 4) + 'px)'
    }
    measure()
    if (typeof ResizeObserver === 'undefined') return
    const observer = new ResizeObserver(measure)
    for (const button of node.querySelectorAll('button')) observer.observe(button)
    return () => observer.disconnect()
  }, [value])
  return (
    <div className="switcher" ref={bar}>
      <i />
      {options.map((o) => (
        <button type="button" key={o} aria-pressed={value === o} onClick={() => change(o)}>
          {o}
        </button>
      ))}
    </div>
  )
}
export function Panel({ title, close, children }: { title: string; close: () => void; children: ReactNode }) {
  return (
    <AccessibleDialog className="panel" label={title} onClose={close}>
      <div className="stack">
        <div className="row">
          <h2>{title}</h2>
          <span className="fill" />
          <Round icon="x" label="Close" onClick={close} />
        </div>
        {children}
      </div>
    </AccessibleDialog>
  )
}
export function DraftReview({ title, children }: { title: string; children: ReactNode }) {
  const [review, setReview] = useState(false)
  return (
    <>
      <div className="banner">
        Some changes on this device were never saved<button onClick={() => setReview(true)}>Review</button>
      </div>
      {review && (
        <Panel title={title} close={() => setReview(false)}>
          <div
            onClick={(e) => {
              if ((e.target as Element).closest('button:enabled')) setReview(false)
            }}
          >
            {children}
          </div>
        </Panel>
      )}
    </>
  )
}
export function More({ open, change }: { open: boolean; change: (b: boolean) => void }) {
  return (
    <button type="button" className="text" aria-expanded={open} onClick={() => change(!open)}>
      {open ? 'Fewer' : 'More'} options <Icon name={open ? 'up' : 'down'} />
    </button>
  )
}
export function Toggle({ label, on, change }: { label: string; on: boolean; change: (b: boolean) => void }) {
  return (
    <button type="button" className="row toggle" role="switch" aria-checked={on} onClick={() => change(!on)}>
      <span className="fill">{label}</span>
      <i />
    </button>
  )
}

import { useSyncExternalStore } from 'react'
const listen = (fn: () => void) => {
  window.addEventListener('popstate', fn)
  return () => window.removeEventListener('popstate', fn)
}
export function useQuery(key: string) {
  return useSyncExternalStore(listen, () => new URLSearchParams(location.search).get(key))
}
