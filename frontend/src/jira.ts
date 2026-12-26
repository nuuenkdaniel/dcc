import { protectedFetch } from './auth'
export type Project = { id: string; key: string; name: string }
export type Account = {
  site: string
  writable?: boolean
  projects: Project[]
  synced?: string
  failed?: boolean
  error?: string
}
export type Field = {
  id: string
  name: string
  kind: string
  required: boolean
  options: { id: string; name: string }[]
  initial?: string
}
export type Move = { id: string; status: string; statusId: string; category: string; fields: Field[] }
export type Ticket = {
  site: string
  key: string
  id: string
  title: string
  project: Project
  status: string
  statusId: string
  category: string
  due?: string
  finished?: string
  updated?: string
  priority?: string
  type?: string
  description?: string
  comments?: { id: string; author: string; text: string; created: string }[]
  older?: boolean
  moves?: Move[]
}
export type Snapshot = { accounts: Account[]; tickets: Ticket[] }
export const uid = (t: Ticket) => t.site + ':' + t.key
export const groupNames = { indeterminate: 'In progress', new: 'To do', done: 'Done' }
export async function jira<T>(path: string, body?: object, signal?: AbortSignal): Promise<T> {
  if (!navigator.onLine || signal?.aborted) throw Error('Offline')
  const r = await protectedFetch('/api/v1/jira' + path, {
    signal,
    ...(body
      ? { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) }
      : {}),
  })
  const data = await r.json()
  if (!r.ok) throw Object.assign(Error(data.error ?? 'unknown'), { ticket: data.ticket })
  return data
}
export const detail = (t: Ticket) => jira<Ticket>('/details?' + new URLSearchParams({ site: t.site, key: t.key }))
const date = (d: string) => new Date(d.length === 10 ? d + 'T12:00' : d)
export const short = (d: string) => date(d).toLocaleDateString('en-US', { month: 'short', day: 'numeric' })
export function days(d: string) {
  const a = date(d),
    b = new Date()
  return Math.round((a.setHours(0, 0, 0, 0) - b.setHours(0, 0, 0, 0)) / 86400000)
}
export function ago(d: string) {
  const n = Math.max(0, Math.floor((Date.now() - date(d).getTime()) / 60000))
  return n < 1 ? 'just now' : n < 60 ? n + ' min ago' : n < 1440 ? Math.floor(n / 60) + ' h ago' : short(d)
}
export function due(t: Ticket) {
  if (t.category === 'done') return t.finished ? 'Finished ' + short(t.finished) : ''
  if (!t.due) return 'No due date'
  return (days(t.due) < 0 ? 'Overdue, ' : 'Due ') + short(t.due)
}
export function sorted(rows: Ticket[]) {
  return [...rows].sort((a, b) =>
    a.category === 'done'
      ? (b.finished ?? '').localeCompare(a.finished ?? '')
      : (a.due || 'z').localeCompare(b.due || 'z') || (b.updated ?? '').localeCompare(a.updated ?? ''),
  )
}
export const tone = (t: Ticket) =>
  t.due && t.category !== 'done' ? (days(t.due) < 0 ? 'late' : days(t.due) <= 2 ? 'soon' : '') : ''
