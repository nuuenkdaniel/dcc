import { useEffect, useState } from 'react'

type Preferences = { mode?: 'dark' | 'light'; name: string; theme: string; reducedMotion: boolean }
const defaults: Preferences = { mode: 'dark', name: '', theme: 'violet', reducedMotion: false }
export function readAppearance(): Preferences {
  try {
    const saved = JSON.parse(localStorage.getItem('daymark.preferences.v1') ?? '{}')
    return {
      mode: saved?.mode === 'light' ? 'light' : 'dark',
      name: typeof saved?.name === 'string' ? saved.name : '',
      theme: ['violet', 'blue', 'sage'].includes(saved?.theme) ? saved.theme : 'violet',
      reducedMotion: saved?.reducedMotion === true,
    }
  } catch {
    return defaults
  }
}
export function applyAppearance(preferences: Preferences) {
  const root = document.documentElement
  root.dataset.mode = preferences.mode ?? 'dark'
  root.dataset.theme = preferences.theme
  root.dataset.reducedMotion = String(preferences.reducedMotion)
  const meta =
    document.querySelector('meta[name=theme-color]') ?? document.head.appendChild(document.createElement('meta'))
  meta.setAttribute('name', 'theme-color')
  meta.setAttribute('content', getComputedStyle(root).getPropertyValue('--bg').trim())
}
export function usePreferences() {
  const [preferences, setPreferences] = useState(readAppearance)
  const [error, setError] = useState(false)
  useEffect(() => {
    applyAppearance(preferences)
  }, [preferences])
  const update = (next: Preferences) => {
    setPreferences(next)
    try {
      localStorage.setItem('daymark.preferences.v1', JSON.stringify(next))
      setError(false)
    } catch {
      setError(true)
    }
  }
  return { preferences, update, error }
}
