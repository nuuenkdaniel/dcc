import type { Page } from '@playwright/test'
import { sample as s } from './webFixtures'
import { sites, projects, sampleTickets } from './ticketFixtures'
import { freshTimer, TIMER_STORAGE } from '../src/timerState'
import { randomUUID } from 'node:crypto'
const now = Date.parse('2026-12-26T14:20Z'),
  owner = 'a'.repeat(64)
const entry = (data: unknown) => ({ data, version: 1 })
const time = (day: string, h: number) => new Date(Date.parse(day + 'T05:00Z') + h * 3600000).toISOString()
const events = s.events.map((e) => ({
  id: e.id,
  calendarId: e.cat,
  uid: e.id,
  title: e.t,
  recurrenceId: null,
  allDay: false,
  description: '',
  location: e.at,
  start: time(e.d, e.a),
  end: time(e.d, e.b),
  etag: 'sample',
  attendees: [],
}))
const event = events.at(-1)!
const calendar = {
  events,
  calendars: ['Personal', 'School', 'Work', 'Club'].map((name) => ({ id: name.toLowerCase(), name })),
  lastSuccess: '2026-12-26T14:18Z',
}
const prep = {
  id: 'ex',
  title: event.title,
  event,
  startDate: s.start,
  status: 'active',
  progress: s.prog,
  topics: s.topics.map((t) => ({ id: t.id, title: t.t, notes: t.n, minutes: t.m })),
}
const task = (t: (typeof s.tasks)[number]) => ({
  id: t.id,
  title: t.t,
  date: t.d,
  important: !!t.star,
  completed: !!t.done,
  notes: t.n || '',
})
const tickets = sampleTickets()
export const planner = {
  status: {},
  preparations: [entry(prep)],
  projects: s.projects.map((v) =>
    entry({
      id: v.id,
      title: v.t,
      category: v.cat,
      description: v.note,
      resources: v.file ? [{ name: v.file, text: '' }] : [],
      deadline: v.due,
      importance: v.pr === 'High' ? 3 : 2,
      status: v.old ? 'archived' : 'active',
      remainingMinutes: 0,
      progress: '',
      jiraSite: v.jira ? 'issretail' : undefined,
      jiraKey: v.jira,
    }),
  ),
  actions: [
    ...s.tasks
      .filter((t) => t.p || t.g)
      .map((t) =>
        entry({
          ...task(t),
          minutes: t.m,
          projectId: t.p || '',
          preparationId: t.g,
          source: t.p && !t.by ? 'manual-project' : undefined,
          needsRescheduling: !t.d,
          dismissed: false,
        }),
      ),
    ...tickets
      .filter((t) => t.site === 'issretail')
      .map((t) =>
        entry({
          id: t.key,
          title: t.title,
          projectId: 'p4',
          source: 'jira',
          jiraSite: t.site,
          jiraKey: t.key,
          jiraStatus: t.status,
          completed: t.category === 'done',
        }),
      ),
  ],
}
const tasks = { version: 1, data: { tasks: s.tasks.filter((t) => !t.p && !t.g).map(task) } }
const messages = s.mail.map((m) => ({
  data: {
    id: m.id,
    account: m.ac,
    address: m.e,
    sender: m.w,
    subject: m.s,
    to: 'you@example.edu',
    unread: !!m.new,
    receivedAt: time(
      m.at === 'Yesterday' ? '2026-12-25' : '2026-12-26',
      m.at === 'Yesterday' ? 10 : Number(m.at[0]) + Number(m.at.slice(2, 4)) / 60,
    ),
    attachments: m.file ? [{ name: m.file, size: 100, part: '1' }] : [],
    body: m.body.join('\n\n'),
    hasHtml: true,
  },
  override: null,
  analysis: { summary: m.sum, reason: m.why, important: !!m.star },
}))
export async function setup(page: Page, name: string) {
  await page.clock.setFixedTime(new Date(now))
  const focus = freshTimer(now)
  if (name === 'NFocus') {
    const miniTimers = s.timers.map((t) => ({
      id: randomUUID(),
      name: t.t,
      duration: t.m * 60,
      remainingMs: t.m * 60000,
    }))
    focus.timer = { ...focus.timer, miniTimers, sessionRemainingMs: 1800000 }
  } else if (name.endsWith('Focus')) {
    const miniTimers = s.timers.map((t, i) => ({
      id: randomUUID(),
      name: t.t,
      duration: t.m * 60,
      remainingMs: i === 0 ? 0 : i === 1 ? 864000 : t.m * 60000,
    }))
    focus.timer = {
      ...focus.timer,
      miniTimers,
      sessionStarted: true,
      activeMiniId: miniTimers[1].id,
      sessionRemainingMs: 864000,
    }
  }
  const chat = {
    clientId: randomUUID(),
    turns: s.chat.map((t) => {
      const id = randomUUID()
      return {
        id,
        prompt: t.q,
        reply: t.r,
        at: now,
        expires: now + 60000,
        receipt: t.c
          ? {
              version: 1,
              key: id,
              outcome: 'complete',
              line: 'Changes saved',
              expected: 2,
              verified: 2,
              targets: t.c.map((c) => ({
                id: c.t,
                kind: 'task',
                action: c.x,
                title: c.t,
                state: 'applied',
                verification: 'verified',
              })),
            }
          : undefined,
      }
    }),
  }
  await page.addInitScript(
    (v) => {
      if (window !== window.top || sessionStorage.getItem('seeded')) return
      sessionStorage.setItem('seeded', '1')
      localStorage.setItem(
        'daymark.preferences.v1',
        JSON.stringify({
          mode: v.name.startsWith('L') ? 'light' : 'dark',
          theme: ['Blue', 'Sage'].includes(v.name) ? v.name.toLowerCase() : 'violet',
        }),
      )
      localStorage.setItem('dcc.fold', String(v.name === 'Folded'))
      localStorage.setItem(
        'daymark.study-draft.school:e10:null',
        JSON.stringify({ draft: v.prep, text: v.text, baseVersion: 1 }),
      )
      sessionStorage.setItem(v.key, JSON.stringify(v.focus))
      if (v.name.endsWith('Hermes'))
        sessionStorage.setItem('dcc.hermes.chat.v1.' + v.owner, JSON.stringify(v.chat))
      if (v.name === 'Offline') {
        localStorage.setItem('dcc.last-verified-workspace', JSON.stringify({ owner: v.owner, at: v.now }))
        for (const [k, val] of Object.entries(v.cache))
          localStorage.setItem('dcc.confirmed.' + k + '.' + v.owner, JSON.stringify(val))
      }
    },
    { name, focus, key: TIMER_STORAGE, owner, prep, text: s.src, chat, now, cache: { calendar, tasks, planner } },
  )
  const accounts = sites.map((site, i) => ({
    site,
    writable: i !== 1 || !['LAccounts', 'Settings', 'LSettings'].includes(name),
    synced: '2026-12-26T14:18Z',
    projects: [projects[i]],
    ...(i === 2 && ['LAccounts', 'Settings', 'LSettings'].includes(name)
      ? { failed: true, error: 'token', synced: '2026-12-24T14:18Z' }
      : {}),
  }))
  const mock: Record<string, unknown> = {
    'auth/session': { configured: true, authenticated: !name.endsWith('SignIn'), workspaceOwner: owner },
    'hermes/action-capabilities': {
      workspaceOwner: owner,
      conversation: true,
      conversationChatVersion: 1,
      conversationReplyVersion: 1,
    },
    'planner/manual-tasks': tasks,
    'planner/snapshot': planner,
    'calendar/snapshot': calendar,
    'mail/page': {
      accounts: ['school', 'work', 'personal'].map((account) => ({ account, last_success: '2026-12-26T14:15Z' })),
      messages,
      nextCursor: null,
      total: 6,
      briefing: messages.slice(0, 2),
      today: '2026-12-26',
    },
    'mail/preferences': { rules: s.rules },
    'mail/html/m1': { hasHtml: true, html: s.mail[0].body.map((t) => '<p>' + t + '</p>').join('') },
    'jira/snapshot': { accounts, tickets },
    'jira/details': tickets[1],
    'planner/custom-project-preview': {
      suggestions: ['Outline the discussion section', 'Label both graphs', 'Check the references'].map(
        (title, i) => ({ title, minutes: [30, 20, 25][i], date: '2026-12-' + [27, 28, 31][i], notes: '' }),
      ),
    },
    'workspace/writes': { state: 'saved', previousEventId: 'temp', event: null },
    'jira/form': {
      types: ['Task', 'Bug', 'Story'].map((name, i) => ({ name, id: String(i + 1) })),
      fields: [
        {
          id: 'components',
          name: 'Component',
          required: true,
          options: ['Checkout', 'Catalog', 'Reports'].map((name, i) => ({ id: String(i + 1), name })),
        },
        { id: 'description', kind: 'document', options: [] },
        {
          id: 'priority',
          initial: '2',
          options: ['Low', 'Medium', 'High'].map((name, i) => ({ name, id: String(i + 1) })),
        },
        { id: 'duedate', kind: 'date', options: [] },
      ],
    },
  }
  if (name === 'Notice')
    mock['calendar/snapshot'] = {
      ...calendar,
      events: [
        ...events,
        {
          ...events[0],
          id: 'temp',
          uid: 'temp',
          title: 'Temporary event',
          start: time('2026-12-26', 16),
          end: time('2026-12-26', 17),
        },
      ],
    }
  if (name === 'Offline') {
    await page.route('**/seed-mail', r => r.fulfill({ contentType: 'text/html', body: '<!doctype html>' }))
    await page.goto('/seed-mail')
    await page.evaluate(pageData => new Promise<void>((resolve, reject) => {
      const request = indexedDB.open('daymark-mail-paged', 1)
      request.onupgradeneeded = () => {
        request.result.createObjectStore('pages')
        request.result.createObjectStore('bodies')
      }
      request.onerror = () => reject(request.error)
      request.onsuccess = () => {
        const tx = request.result.transaction('pages', 'readwrite')
        tx.objectStore('pages').put(pageData, 'account=all&q=&important=false')
        tx.oncomplete = () => { request.result.close(); resolve() }
        tx.onabort = () => reject(tx.error)
      }
    }), mock['mail/page'])
  }
  await page.route('**/api/v1/**', (r) => {
    if (name === 'Offline') return r.abort()
    const path = new URL(r.request().url()).pathname.slice(8)
    return r.fulfill({ json: mock[path] ?? {} })
  })
}
export function route(name: string) {
  if (/SignIn/.test(name)) return '/login'
  if (/Message|MailDetails|^[LM]Inbox$/.test(name)) return '/inbox?message=m1'
  if (/Inbox/.test(name)) return '/inbox'
  if (/Project|^Plan$/.test(name)) return '/projects' + (name === 'JiraProject' ? '?project=p4' : '')
  if (/Prepare/.test(name)) return '/today/prepare?event=e10'
  if (/Focus/.test(name)) return '/pomodoro'
  if (/Settings/.test(name)) return '/settings'
  if (/Hermes/.test(name)) return '/hermes'
  if (/Accounts/.test(name)) return '/settings/jira'
  if (/Ticket/.test(name)) return '/tickets?ticket=issretail:ISS-214'
  return '/today'
}
export async function show(page: Page, name: string) {
  await page.goto(route(name))
  await page.locator('h1:visible').filter({ hasNotText: 'Welcome back' }).first().waitFor()
  await page.waitForTimeout(260)
  const button = (name: string | RegExp) =>
    page
      .getByRole('button', { name, exact: typeof name === 'string' })
      .first()
      .click()
  if (name === 'Month') await button('Month')
  if (/^[NL]?Event$/.test(name)) await button('New event')
  if (name === 'EditEvent' || name === 'DeleteEvent' || name === 'Notice') {
    await page
      .locator('.hours .slot')
      .filter({ hasText: name === 'Notice' ? 'Temporary event' : 'Study group' })
      .first()
      .click()
    if (name === 'EditEvent') await button('More options')
    else await button('Delete')
    if (name === 'Notice') await button('Delete event')
  }
  if (name === 'EditTask') await page.locator('.task-name').filter({ hasText: 'Write the about page' }).click()
  if (name === 'PrepareMore') await button('More options')
  if (name === 'MailDetails') await button('Details')
  if (name === 'NewProject') await button('New project')
  if (name === 'EditProject') {
    await button('Edit Biology lab report')
    await button('More options')
  }
  if (name === 'Plan') {
    await button('Ask Hermes to plan')
    await page.getByLabel('What should it plan?').fill('The last steps before January 8')
    await button('Suggest tasks')
    await page.getByRole('checkbox').last().uncheck()
  }
  if (name === 'LAccounts') await button('Replace token')
  if (name === 'LNewTicket') {
    await button('New ticket')
    await page.getByLabel('Title', { exact: true }).fill('Gift cards show twice at checkout')
    await button('Bug')
    await button('Checkout')
  }
}
