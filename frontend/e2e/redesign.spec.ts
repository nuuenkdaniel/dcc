import { test, expect } from './authenticated'
import { setup, show, planner } from './redesign'
import fs from 'node:fs'
import { execFileSync } from 'node:child_process'

test.describe.configure({ mode: 'parallel' })
test.use({ timezoneId: 'America/New_York', reducedMotion: 'reduce', deviceScaleFactor: 2 })
const handoff = process.env.WEB_SPECS,
  dir = process.env.WEB_OUT
if (handoff && dir) {
  fs.mkdirSync(dir, { recursive: true })
  for (const file of fs.readdirSync(handoff + '/spec').filter((f) => f.endsWith('.txt'))) {
    const name = file.slice(0, -4)
    test('compare ' + name, async ({ page }) => {
      const spec = fs.readFileSync(handoff + '/spec/' + file, 'utf8')
      const [, width, height] = spec.match(/frame (\d+)x(\d+)/)!
      const ticketReference = process.env.POLISH_SPECS && /^L?Tickets$/.test(name)
      await page.setViewportSize({ width: +width, height: ticketReference ? 1300 : +height })
      await setup(page, name)
      page.on('pageerror', (err) => console.log(name, err.message))
      page.setDefaultTimeout(3800)
      await show(page, name)
      await page.addStyleTag({
        content:
          '.dev-toolbar{display:none!important}.app-shell{--toolbar-offset:0px!important}.mail-page .email-html-frame{height:' +
          (name === 'NMessage' ? 288 : name === 'MInbox' ? 240 : 216) +
          'px}',
      })
      await page.mouse.move(0, 0)
      await page.evaluate(() => {
        scrollTo(0, 0)
        return document.fonts.ready
      })
      await page.waitForTimeout(300)
      await page.screenshot({ path: dir + '/' + name + '.png' })
      const report = await page.evaluate((spec) => {
        const boxes = Array.from(document.querySelectorAll('body *'))
          .filter((e) => e.getClientRects().length)
          .map((e) => {
            const r = e.getBoundingClientRect()
            return {
              el: e.tagName.toLowerCase(),
              label: e.getAttribute('aria-label'),
              role: e.getAttribute('role'),
              edges: [r.left, r.top, r.right, r.bottom],
            }
          })
        const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT)
        const items: { value: string; edges: number[] }[] = []
        const range = document.createRange()
        const probe = document.createElement('div'),
          mark = document.createElement('span')
        probe.style.cssText = 'visibility:hidden;position:fixed;top:0;white-space:nowrap'
        mark.style.cssText = 'display:inline-block;width:0;height:0;vertical-align:baseline'
        probe.append('T', mark)
        for (let n = walker.nextNode(); n; n = walker.nextNode()) {
          if (!n.textContent?.trim() || !n.parentElement?.getClientRects().length) continue
          const style = getComputedStyle(n.parentElement)
          probe.style.font =
            style.fontWeight + ' ' + style.fontSize + '/' + style.lineHeight + ' ' + style.fontFamily
          document.body.append(probe)
          range.selectNodeContents(probe.firstChild!)
          const offset = mark.getBoundingClientRect().top - range.getBoundingClientRect().top
          probe.remove()
          const lines = new Map<number, { text: string; left: number; right: number }>()
          for (let i = 0; i < n.textContent.length; i++) {
            range.setStart(n, i)
            range.setEnd(n, i + 1)
            const r = range.getBoundingClientRect()
            if (!r.height) continue
            const row = lines.get(r.top) ?? { text: '', left: r.left, right: r.right }
            row.text += n.textContent[i]
            row.right = r.right
            lines.set(r.top, row)
          }
          for (const [top, r] of lines)
            items.push({ value: r.text.trim(), edges: [r.left, r.right, top + offset] })
        }
        const results: { item: string; px: number | null }[] = []
        for (const line of spec.split('\n')) {
          const t = line.match(/text x=([-\d.]+?)\.\.([-\d.]+) baseline=([-\d.]+) "(.*?)"/)
          const b = line.match(
            /^\s*(button|section|header|h1|h2|h3|nav|input|textarea|aside|dialog|output|article|li|icon) \[([-\d.]+),([-\d.]+) ([\d.]+)x([\d.]+)\]/,
          )
          if (!t && !b) continue
          const expected = t ? t.slice(1, 4).map(Number) : [+b![2], +b![3], +b![2] + +b![4], +b![3] + +b![5]]
          const equivalents: Record<string, string[]> = {
            section: ['section', 'article', 'aside', 'dialog', 'div'],
            header: ['header', 'div'],
            button: ['button', 'a', 'summary', 'label', 'div'],
            icon: ['svg', 'i'],
            li: ['li', 'div', 'button', 'a'],
            h2: ['h2', 'h3'],
            h3: ['h2', 'h3'],
          }
          const label = line.match(/label="([^"]+)"/)?.[1]
          const possible = b ? boxes.filter((i) => (equivalents[b[1]] ?? [b[1]]).includes(i.el)) : []
          const named = label ? possible.filter((i) => i.label === label) : []
          const candidates = t ? items.filter((i) => i.value === t[4]) : named.length ? named : possible
          const error = Math.min(
            ...candidates.map((i) => Math.max(...expected.map((v, j) => Math.abs(v - i.edges[j])))),
          )
          results.push({
            item: t ? t[4] : b![0].trim(),
            px: Number.isFinite(error) ? Math.round(error * 200) / 100 : null,
          })
        }
        return results.sort((a, b) => (b.px ?? 0) - (a.px ?? 0))
      }, spec)
      fs.writeFileSync(dir + '/' + name + '.json', JSON.stringify(report, null, 1))
      if (ticketReference) {
        const reference = process.env.POLISH_SPECS + '/reference/' + name + '.png'
        const actual = dir + '/' + name + '.png'
        execFileSync('magick', [reference, actual, '(', '-clone', '0,1', '-compose', 'difference', '-composite', ')',
          '+append', dir + '/' + name + '-side.png'])
      } else execFileSync('bash', [handoff + '/compare.sh', dir + '/' + name + '.png', name, dir], {
        env: { ...process.env, MAGICK_THREAD_LIMIT: '1' },
      })
    })
  }
}
for (const name of [
  'Main',
  'Month',
  'Event',
  'Prepare',
  'Inbox',
  'Message',
  'Projects',
  'NewProject',
  'Focus',
  'Settings',
  'SignIn',
  'Hermes',
  'Tickets',
  'LAccounts',
  'LNewTicket',
]) {
  test('responsive ' + name, async ({ page }) => {
    await setup(page, name)
    await show(page, name)
    for (const width of [320, 390, 560, 561, 700, 800, 801, 1000, 1080, 1081, 1440]) {
      await page.setViewportSize({ width, height: 900 })
      await expect(page.locator('h1:visible').first()).toBeVisible()
      expect
        .soft(await page.evaluate(() => document.documentElement.scrollWidth), name + ' width ' + width)
        .toBe(width)
    }
  })
}
test('stored light mode and three accents apply before rendering', async ({ page }) => {
  await setup(page, 'Settings')
  await show(page, 'Settings')
  await page.getByRole('button', { name: 'Light', exact: true }).click()
  await page.addInitScript(() => {
    const observer = new MutationObserver(() => {
      if (!document.querySelector('#root h1')) return
      document.documentElement.dataset.initial = [
        document.documentElement.dataset.mode,
        document.documentElement.dataset.theme,
      ].join('/')
      observer.disconnect()
    })
    observer.observe(document, { childList: true, subtree: true })
  })
  for (const [name, accent] of [
    ['Blue', '#2A6296'],
    ['Sage', '#386849'],
    ['Violet', '#5F4B9E'],
  ]) {
    await page.getByRole('button', { name, exact: true }).click()
    await expect(page.locator('html')).toHaveAttribute('data-theme', name.toLowerCase())
    await page.reload()
    await expect(page.locator('html')).toHaveAttribute('data-initial', 'light/' + name.toLowerCase())
    expect(
      await page.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue('--ac').trim().toUpperCase()),
    ).toBe(accent)
  }
})
for (const [name, selector, url, detail] of [
  ['Inbox', '.email-card', /message=/, '.detail h2'],
  ['Projects', '.project-choice', /project=/, '.detail h2'],
  ['Main', '.study button:text("Edit study plan")', /prepare\?event=/, '.prepare h1'],
] as const) {
  test(name + ' selection survives reload and Back', async ({ page }) => {
    await setup(page, name)
    await show(page, name)
    const initial = page.url()
    await page.locator(selector).first().click()
    await expect(page).toHaveURL(url)
    const selected = await page.locator(detail).innerText()
    await page.reload()
    await expect(page.locator(detail)).toHaveText(selected)
    await page.goBack()
    await expect(page).toHaveURL(initial)
    await expect(page.locator(selector).first()).toBeVisible()
  })
}
test('all-day inclusive editor keeps options and sends exclusive date, subscriptions stay locked', async ({
  page,
}) => {
  await setup(page, 'Main')
  const event = {
    id: 'one',
    uid: 'one',
    etag: '1',
    title: 'Conference',
    allDay: true,
    start: '2026-12-25',
    end: '2026-12-28',
    calendarId: 'local',
    location: '',
    description: '',
  }
  await page.route('**/api/v1/calendar/snapshot', (r) =>
    r.fulfill({
      json: {
        lastSuccess: new Date().toISOString(),
        calendars: [
          { id: 'local', name: 'Personal' },
          { id: 'feed', name: 'Feed', readOnly: true },
        ],
        events: [event, { ...event, id: 'two', uid: 'two', title: 'Holiday', calendarId: 'feed' }],
      },
    }),
  )
  const writes: any[] = []
  await page.route('**/api/v1/workspace/writes', (r) => {
    writes.push(r.request().postDataJSON().payload)
    return r.fulfill({ json: { state: 'saved', event } })
  })
  await show(page, 'Main')
  const b = (name: RegExp) => page.getByRole('button', { name })
  await b(/^Holiday/).click()
  await expect(page.getByText('This calendar is read-only.')).toBeVisible()
  await expect(page.getByLabel('Title', { exact: true })).toBeDisabled()
  await expect(b(/Save event|Delete/)).toHaveCount(0)
  await page.keyboard.press('Escape')
  await b(/^Conference/).click()
  await b(/More options/).click()
  await expect(page.getByLabel('Ends on')).toHaveValue('2026-12-27')
  await page.getByLabel('Ends on').fill('2026-12-31')
  await page.getByRole('textbox', { name: 'Notes', exact: true }).fill('Synthetic')
  await b(/Fewer/).click()
  await b(/More options/).click()
  await expect(page.getByRole('textbox', { name: 'Notes', exact: true })).toHaveValue('Synthetic')
  await b(/Save event/).click()
  await expect.poll(() => writes.length).toBe(1)
  expect(writes[0]).toMatchObject({
    allDay: true,
    start: '2026-12-25',
    end: '2027-01-01',
    description: 'Synthetic',
  })
})
test('project star and Do today with one exact Undo', async ({ page }) => {
  await setup(page, 'Main')
  const changes: any[] = []
  const db = structuredClone(planner)
  await page.route('**/api/v1/planner/snapshot', (r) => r.fulfill({ json: db }))
  await page.route('**/api/v1/workspace/writes', (r) => {
    const change = r.request().postDataJSON().payload
    changes.push(change)
    db.actions[db.actions.findIndex((a) => a.data.id === change.data.id)] = {
      data: change.data,
      version: change.version + 1,
    }
    return r.fulfill({ json: { state: 'saved', entry: { ...change, version: change.version + 1 } } })
  })
  await show(page, 'Main')
  await page.getByRole('button', { name: 'Star Write the about page' }).click()
  await expect(page.getByRole('button', { name: 'Unstar Write the about page' })).toBeEnabled()
  await page.getByRole('button', { name: 'Do today' }).click()
  await page.getByRole('button', { name: 'Undo' }).click()
  await expect(page.getByRole('button', { name: 'Do today' })).toBeEnabled()
  expect(changes.map((c) => c.data)).toMatchObject([
    { id: 'a1', important: true },
    { id: 'b2', date: '2026-12-26', needsRescheduling: false },
    { id: 'b2', date: '', needsRescheduling: true },
  ])
  expect(changes[2].version).toBe(changes[1].version + 1)
})
test('early and late hours, overlaps and midnight clipping', async ({ page }) => {
  await setup(page, 'Main')
  const slot = (title: string, start: string, end: string) => ({
    id: title,
    title,
    uid: title,
    calendarId: 'local',
    allDay: false,
    start: start + '-05:00',
    end: end + '-05:00',
    description: '',
    location: '',
  })
  await page.route('**/api/v1/calendar/snapshot', (r) =>
    r.fulfill({
      json: {
        calendars: [{ id: 'local', name: 'Work' }],
        lastSuccess: new Date().toISOString(),
        events: [
          slot('Morning', '2026-12-26T06:00', '2026-12-26T07:00'),
          slot('Overlap', '2026-12-26T06:20', '2026-12-26T06:30'),
          slot('Night', '2026-12-26T23:00', '2026-12-27T01:00'),
        ],
      },
    }),
  )
  await show(page, 'Main')
  const a = (await page.locator('.slot').filter({ hasText: 'Morning' }).boundingBox())!
  const b = (await page.locator('.slot').filter({ hasText: 'Overlap' }).boundingBox())!
  expect(a.width).toBe(b.width)
  expect(b.x - a.x - a.width).toBeCloseTo(4, 1)
  expect(b.height).toBe(24)
  const night = page.locator('.slot').filter({ hasText: 'Night' })
  await expect(night).toContainText('Dec 27')
  expect((await night.boundingBox())!.height).toBe(50)
  await expect(page.locator('.hour')).toHaveCount(18)
  await page.getByRole('button', { name: /Sunday, December 27/ }).click()
  await expect(night).toContainText('Dec 26')
  expect((await night.boundingBox())!.height).toBe(50)
})

for (const width of [1440, 390]) {
  test('ticket header targets at ' + width, async ({ page }) => {
    await page.setViewportSize({ width, height: 900 })
    await setup(page, 'Tickets')
    await show(page, 'Tickets')
    const settings = page.locator('.jira .settings-link')
    const create = page.getByRole('button', { name: 'New ticket' })
    await expect(create).toBeEnabled()
    const box = (await create.boundingBox())!
    if (width === 1440) {
      await expect(settings).toBeHidden()
      await page.mouse.click(box.x + box.width - 10, box.y + box.height / 2)
      await expect(page.getByRole('dialog', { name: 'New ticket' })).toBeVisible()
    } else {
      await expect(settings).toBeVisible()
      const link = (await settings.boundingBox())!
      expect(link.x >= box.x + box.width || box.x >= link.x + link.width ||
        link.y >= box.y + box.height || box.y >= link.y + link.height).toBeTruthy()
    }
  })
}

test('ticket section headings use the approved desktop geometry', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 1300 })
  await setup(page, 'Tickets')
  await show(page, 'Tickets')
  await page.addStyleTag({content: '.dev-toolbar{display:none!important}.app-shell{--toolbar-offset:0px!important}'})
  await page.evaluate(() => document.fonts.ready)
  const headings = page.locator('.jgroup h2')
  await expect(headings).toHaveText(['In progress', 'To do', 'Done'])
  for (const [index, y] of [336.17, 658.17, 980.17].entries()) {
    const heading = headings.nth(index)
    await expect(heading).toHaveCSS('font-size', '20px')
    const box = (await heading.boundingBox())!
    expect.soft(Math.abs(box.x - 268.66)).toBeLessThan(0.5)
    expect.soft(Math.abs(box.y - y)).toBeLessThan(0.5)
    expect(box.height).toBe(28)
  }
})

test('offline Today retains the saved important email briefing', async ({ page }) => {
  await setup(page, 'Offline')
  await show(page, 'Offline')
  await expect(page.locator('.daily-email .email-brief')).toHaveCount(2)
  for (const width of [320,390,560,561,800,1080,1440]) {
    await page.setViewportSize({width,height:900})
    const banner = (await page.locator('.offline.banner').boundingBox())!
    const heading = (await page.locator('.in h1').first().boundingBox())!
    expect.soft(banner.y + banner.height, String(width)).toBeLessThanOrEqual(heading.y)
    expect.soft(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  }
  await expect(page.locator('.side a[href="/hermes"]')).toHaveText('Hermes')
})

for (const name of ['Tickets','Settings','Focus']) {
  test(name + ' polish across themes and breakpoints', async ({ page }) => {
    await setup(page, name)
    await show(page, name)
    for (const mode of ['dark','light']) for (const accent of ['violet','blue','sage']) {
      await page.evaluate(([mode, theme]) => {
        document.documentElement.dataset.mode = mode
        document.documentElement.dataset.theme = theme
      }, [mode, accent])
      for (const width of [320,390,560,561,800,1080,1440]) {
        await page.setViewportSize({width,height:900})
        const issues = await page.evaluate(() => {
          const errors = []
          if (document.documentElement.scrollWidth > innerWidth) errors.push('scroll')
          for (const group of document.querySelectorAll('.jtools, .timer-step, .length, .conn, .prefs .row.wrap, .jgroup, .jira header')) {
            const boxes = Array.from(group.children, e => e.getBoundingClientRect()).filter(b => b.width && b.height)
            for (const [i, a] of boxes.entries()) for (const b of boxes.slice(i + 1)) {
              if (Math.min(a.right,b.right)-Math.max(a.left,b.left)>1 && Math.min(a.bottom,b.bottom)-Math.max(a.top,b.top)>1) errors.push(group.className)
            }
          }
          return errors
        })
        expect.soft(issues, [name,mode,accent,width].join(' ')).toEqual([])
      }
    }
  })
}

for (const width of [320,390]) for (const theme of ['Tickets','LTickets']) {
  test('ease ticket dialog '+theme+' '+width,async({page})=>{
    await page.setViewportSize({width,height:844})
    await setup(page,theme)
    await show(page,theme)
    const close=page.getByRole('button',{name:'Close ticket',exact:true})
    await expect(close).toBeVisible({timeout:2500})
    const box=(await close.boundingBox())!
    expect(box.width).toBe(44)
    expect(box.height).toBe(44)
    expect(box.x+box.width).toBeLessThanOrEqual(width)
    await page.evaluate(()=>document.fonts.ready)
    if(process.env.EASE_OUT)await page.screenshot({path:process.env.EASE_OUT+'/Ticket'+(theme==='Tickets'?'':'Light')+(width===390?'':'-320')+'.png'})
    await close.click()
    await expect(page.getByRole('dialog',{name:'Ticket'})).toHaveCount(0)
    const row=page.locator('.jtitle').filter({hasText:'ISS-214'})
    await row.click()
    await close.click()
    await expect(row).toBeFocused()
  })
}
