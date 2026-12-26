import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import {readAppearance,applyAppearance} from './usePreferences'
import App from './App.tsx'

import './index.css'
applyAppearance(readAppearance())
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)

if (import.meta.env.PROD && 'serviceWorker' in navigator) {
  // Bump the URL when the worker changes so a cached script cannot delay rollout.
  void navigator.serviceWorker.register('/workspace-offline.js?v=4')
    .then(() => navigator.serviceWorker.ready)
    .then(registration => registration.active?.postMessage('retain-workspace-shell'))
    .catch(() => {})
}
