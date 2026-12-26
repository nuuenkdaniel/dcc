import { test, expect } from './authenticated'
import sample from './jira-sample.json' with { type: 'json' }

const sites = ['issretail', 'workitsbu', 'meet-pebble']
const projects = ['ISS', 'KAN', 'PEB'].map((key, i) => ({ key, id: String(i + 1), name: key }))
const day = (s?: string) =>
  s ? new Date(s + ' ' + (s.startsWith('Jan') ? '2027' : '2026') + ' 12:00 UTC').toISOString().slice(0, 10) : ''
const moves = ['To do', 'In progress', 'Code review', 'Done'].map((status, i) => ({
  id: String(i + 1),
  statusId: String(i + 1),
  status,
  category: ['new', 'indeterminate', 'indeterminate', 'done'][i],
  fields:
    i === 3
      ? [
          {
            id: 'resolution',
            options: ['Done', 'Won’t do', 'Duplicate', 'Cannot reproduce'].map((name) => ({ id: name, name })),
          },
        ]
      : [],
}))
const sampleTickets = () =>
  sample.map((v, i) => {
    const n = projects.findIndex((p) => p.key === v.p)
    const status = moves.find((m) => m.status === v.s) ?? moves[0]
    return {
      site: sites[n],
      project: projects[n],
      id: String(i + 1),
      key: v.k,
      title: v.t,
      type: v.type,
      priority: v.pr,
      due: day(v.due),
      finished: day(v.fin),
      updated: v.upd === '2 h ago' ? '2026-12-26T10:00:00Z' : day(v.upd === 'Yesterday' ? 'Dec 25' : v.upd),
      description: v.d,
      status: v.s,
      statusId: status.statusId,
      category: status.category,
      moves: moves.filter((m) => m !== status),
      comments:
        v.k === 'ISS-214'
          ? [
              {
                id: '1',
                author: 'Sam Ortiz',
                created: day('Dec 25'),
                text: 'Finance confirmed: always use the saved tax.',
              },
              { id: '2', author: 'You', created: day('Dec 23'), text: 'Reproduced with a two-item refund.' },
            ]
          : [],
    }
  })
test.use({
  viewport: { width: 1440, height: 1220 },
  deviceScaleFactor: 2,
  reducedMotion: 'reduce',
  timezoneId: 'UTC',
})
test.beforeEach(async ({ page }, testInfo) => {
  const tickets = sampleTickets()
  const accounts = sites.map((site, i) => ({
    site,
    writable: true,
    synced: '2026-12-26T11:58:00Z',
    projects: [projects[i]],
  }))
  if (['WebAccounts', 'WebFailed'].includes(testInfo.title)) {
    Object.assign(accounts[2], { failed: true, error: 'token', synced: '2026-12-24T12:00:00Z' })
    if (testInfo.title === 'WebAccounts') accounts[1].writable = false
  }
  await page.clock.setFixedTime(new Date('2026-12-26T12:00:00Z'))
  await page.route('**/api/v1/hermes/action-capabilities', (r) =>
    r.fulfill({
      json: {
        workspaceOwner: 'a'.repeat(64),
        conversation: true,
        conversationChatVersion: 1,
        conversationReplyVersion: 1,
      },
    }),
  )
  await page.route('**/api/v1/jira**', (r) => {
    const url = new URL(r.request().url())
    const opts = (names: string[]) => names.map((name, i) => ({ id: String(i + 1), name }))
    if (url.pathname.endsWith('/form'))
      return r.fulfill({
        json: {
          types: opts(['Task', 'Bug', 'Story']),
          type: r.request().postDataJSON().type ?? '1',
          fields: [
            {
              id: 'components',
              name: 'Component',
              required: true,
              options: opts(['Checkout', 'Catalog', 'Reports']),
            },
            { id: 'description', kind: 'document', options: [] },
            { id: 'priority', initial: '2', options: opts(['Low', 'Medium', 'High']) },
            { id: 'duedate', kind: 'date', options: [] },
          ],
        },
      })
    if (url.pathname.endsWith('/status')) return r.fulfill({ status: 400, json: { error: 'field' } })
    const item = tickets.find((t) => t.key === url.searchParams.get('key'))
    return r.fulfill({ json: item ?? { accounts, tickets } })
  })
  await page.goto('/tickets?ticket=issretail:ISS-214')
  await expect(page.getByText('8 open, assigned to you')).toBeVisible()
})
test('groups, project filter, search and ticket details', async ({ page }) => {
  await page.locator('.jtitle').filter({ hasText: 'Refund receipts' }).first().click()
  await expect(page.getByText('Sam Ortiz')).toBeVisible()
  await page.getByRole('button', { name: /KAN.*workitsbu/ }).click()
  await page.getByLabel('Find a ticket').fill('15')
  await expect(page.locator('.jrow')).toHaveCount(1)
  await page.getByLabel('Find a ticket').fill('ISS')
  await page.getByText('Show all tickets').click()
  await expect(page.locator('.jrow')).toHaveCount(11)
  await page.setViewportSize({ width: 390, height: 844 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(390)
})
for (const name of ['Main', 'WebMenu', 'WebNew', 'WebResolve', 'WebFailed', 'WebAccounts'])
  test(name, async ({ page }) => {
    await page.setViewportSize({
      width: 1440,
      height: name === 'WebAccounts' ? 900 : name === 'WebFailed' ? 1300 : 1220,
    })
    if (name === 'WebAccounts') {
      await page.goto('/settings/jira')
      await page.getByText('Replace token').click()
    } else {
      await expect(page.getByText('Sam Ortiz')).toBeVisible()
      if (name === 'WebMenu') await page.getByRole('button', { name: /Status of ISS-221/ }).click()
      if (name === 'WebResolve') await page.locator('.jpanel').getByText('Done', { exact: true }).click()
      if (name === 'WebFailed') {
        await page.locator('.jpanel').getByText('Code review', { exact: true }).click()
        await expect(page.getByText('Try again')).toBeVisible()
      }
      if (name === 'WebNew') {
        await page.getByText('New ticket').click()
        await page.getByLabel('Title', { exact: true }).fill('Gift cards show twice at checkout')
        await page.getByRole('button', { name: 'Bug' }).click()
        await page.getByRole('button', { name: 'Checkout' }).click()
      }
    }
    if (process.env.DCC_CAPTURE) {
      await page.addStyleTag({
        content: '.dev-toolbar{display:none!important}.app-shell{--toolbar-offset:0px!important}',
      })
      await page.mouse.move(0, 0)
      await page.evaluate(() => document.fonts.ready)
      await page.waitForTimeout(250)
      await page.screenshot({ path: process.env.DCC_CAPTURE + '/' + name + '.png' })
    }
  })
test('confirmed comment, status and undo, and no mutation offline', async ({ page, context }) => {
  const writes: string[] = []
  await page.route('**/jira/status', (r) => {
    const b = r.request().postDataJSON()
    writes.push(b.transition)
    return r.fulfill({
      json: { ticket: { ...sampleTickets()[1], ...moves.find((m) => m.id === b.transition) }, moves },
    })
  })
  await page.route('**/jira/comment', (r) => {
    writes.push('comment')
    return r.fulfill({ json: { commentId: '1' } })
  })
  await page.getByLabel('Add a comment').fill('Synthetic reply')
  await page.getByLabel('Post comment to Jira').click()
  await expect(page.getByLabel('Add a comment')).toHaveValue('')
  await page.locator('.jpanel').getByText('Code review').click()
  await page.getByText('Undo').click()
  await expect.poll(() => writes).toEqual(['comment', '3', '2'])
  await context.setOffline(true)
  await expect(page.getByText('New ticket')).toBeDisabled()
  await expect(page.getByLabel('Add a comment')).toBeDisabled()
  await expect(page.locator('.jstatus').first()).toBeDisabled()
  expect(writes.length).toBe(3)
})
test('required component and confirmation before closing creation', async ({ page }) => {
  await page.route('**/jira/create', (r) => {
    const b = r.request().postDataJSON()
    expect(b.fields.components).toBe('1')
    expect(b.requestId).toBeTruthy()
    return r.fulfill({ json: { ticket: sampleTickets()[1] } })
  })
  await page.getByText('New ticket').click()
  await page.getByLabel('Title', { exact: true }).fill('Synthetic example')
  await page.getByRole('button', { name: 'Checkout' }).click()
  await page.getByText('Create ticket').click()
  await expect(page.getByText('ISS-214 created and assigned to you')).toBeVisible()
})
test('keyboard status menu, read-only site and expired token', async ({ page }) => {
  const button = page.getByRole('button', { name: /Status of ISS-214/ })
  await button.click()
  await expect(page.locator('.jmenu').getByText('Code review')).toBeVisible()
  await page.keyboard.press('ArrowDown')
  await expect(page.locator('.jmenu button').first()).toBeFocused()
  await page.keyboard.press('Escape')
  await expect(button).toBeFocused()
  const accounts = sites.map((site, i) => ({
    site,
    writable: i !== 1,
    synced: '2026-12-24T12:00:00Z',
    projects: [projects[i]],
    failed: i === 2,
    error: i === 2 ? 'token' : undefined,
  }))
  await page.route('**/jira/snapshot', (r) => r.fulfill({ json: { accounts, tickets: sampleTickets() } }))
  await page.reload()
  await page.getByRole('button', { name: /Status of KAN-12/ }).click()
  await expect(page.locator('.jmenu')).toContainText('This account can only read.')
  await page.getByRole('heading', { name: 'Tickets' }).click()
  await expect(page.locator('.jmenu')).toHaveCount(0)
  await page.getByRole('button', { name: 'Fix', exact: true }).click()
  await expect(page.getByText(/Token expired/)).toBeVisible()
  await page.getByText('Allow changes').click()
  await expect(page.getByText('Allow changes for workitsbu')).toBeVisible()
})
