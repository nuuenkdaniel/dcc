import { test, expect } from './authenticated'

for (const width of [375, 768, 1024, 1920, 3672]) {
  test(`homepage fits at ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 1000 })
    await page.goto('http://127.0.0.1:5173')
    await expect(page.getByLabel('Add a task for this day',{exact:true})).toBeVisible()
    const metrics = await page.evaluate(() => {
      const button = document.querySelector('.add-row button')!
      const content = document.querySelector('.today')!.getBoundingClientRect()
      const sidebar = document.querySelector('.side')!.getBoundingClientRect()
      return {
        overflow: document.documentElement.scrollWidth > innerWidth,
        buttonHeight: button.getBoundingClientRect().height,
        whiteSpace: getComputedStyle(button).whiteSpace,
        leftGap: content.left - sidebar.right,
        rightGap: innerWidth - content.right,
        calendarOverflow: document.querySelector('.picker>.row')!.getBoundingClientRect().right > document.querySelector('.picker')!.getBoundingClientRect().right,
      }
    })
    expect(metrics.overflow).toBe(false)
    expect(metrics.calendarOverflow).toBe(false)
    expect(metrics.whiteSpace).toBe('nowrap')
    if (width > 800) expect(Math.abs(metrics.leftGap - metrics.rightGap)).toBeLessThanOrEqual(10)
    await page.getByLabel('Add a task for this day', { exact: true }).fill('A'.repeat(180))
    await page.getByRole('button', { name: 'Add', exact: true }).click()
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    await page.screenshot({ path: `test-results/home-${width}.png`, fullPage: true })
  })
}

test('development toolbar switches page previews and keeps sample data isolated', async ({ page }) => {
  await page.goto('http://127.0.0.1:5173')
  await expect(page.getByRole('toolbar', { name: 'Development tools' })).toBeVisible()
  const savedTasks=()=>page.evaluate(()=>JSON.parse(localStorage.getItem('dcc.confirmed.tasks.'+'a'.repeat(64))??'null')?.data.tasks??[])
  // Empty authenticated sync may persist []; sample isolation concerns content,
  // not whether the normal storage key has been initialized.
  await expect.poll(()=>page.evaluate(()=>JSON.parse(localStorage.getItem('dcc.confirmed.tasks.'+'a'.repeat(64))??'null')?.data.tasks)).toEqual([])
  const baseline=await savedTasks()
  expect(baseline).toEqual([])
  await page.getByRole('checkbox', { name: 'Sample data' }).check()
  await expect(page.getByText('Review calendar integration')).toBeVisible()
  expect(await savedTasks()).toEqual(baseline)
  await page.getByRole('button', { name: 'Inbox view' }).click()
  await expect(page).toHaveURL(/\/inbox$/)
  await expect(page.getByRole('heading', { name: 'Inbox', exact: true })).toBeVisible()
  await page.screenshot({ path: 'test-results/view-inbox.png', fullPage: true })
  await page.getByRole('button', { name: 'Today view' }).click()
  await expect(page).toHaveURL(/\/today$/)
  await expect(page.getByText('Review calendar integration')).toBeVisible()
  expect(await savedTasks()).toEqual(baseline)
  await page.getByRole('checkbox',{name:'Sample data'}).uncheck()
  await page.getByLabel('Add a task for this day',{exact:true}).fill('Synthetic saved user task')
  await page.getByRole('button',{name:'Add',exact:true}).click()
  await expect.poll(()=>page.evaluate(()=>(JSON.parse(localStorage.getItem('dcc.confirmed.tasks.'+'a'.repeat(64))??'null')?.data.tasks??[]).map((task:{title:string})=>task.title))).toEqual(['Synthetic saved user task'])
  const userRecords=await savedTasks()
  expect(userRecords).toHaveLength(1)
  await page.getByRole('checkbox',{name:'Sample data'}).check()
  await expect(page.getByText('Review calendar integration')).toBeVisible()
  expect(await savedTasks()).toEqual(userRecords)
  await page.getByRole('checkbox',{name:'Sample data'}).uncheck()
  await expect(page.getByText('Review calendar integration')).toHaveCount(0)
  await expect(page.getByText('Synthetic saved user task',{exact:true})).toBeVisible()
  expect(await savedTasks()).toEqual(userRecords)
})

test('sidebar collapses to a functional icon rail', async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1000 })
  await page.goto('http://127.0.0.1:5173')
  await page.getByRole('button', { name: 'Hide menu names' }).click()

  const sidebar = page.locator('.side')
  await expect(sidebar).toHaveAttribute('data-slim','true')
  await expect(sidebar).toHaveCSS('width', '76px')
  expect(await sidebar.evaluate((element) => element.getBoundingClientRect().width)).toBe(76)
  await expect(page.getByRole('button', { name: 'Show menu names' })).toBeVisible()

  await page.getByRole('link', { name: 'Focus', exact: true }).click()
  await expect(page).toHaveURL(/\/pomodoro$/)
  await expect(page.getByRole('heading', { name: 'Focus',exact:true })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: 'test-results/sidebar-collapsed.png', fullPage: true })
})

test('pomodoro view runs a mini timer without overflowing', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 900 })
  await page.goto('http://127.0.0.1:5173/pomodoro')
  await expect(page).toHaveURL(/\/pomodoro$/)
  await expect(page.getByRole('heading', { name: 'Focus',exact:true })).toBeVisible()
  await expect(page.getByRole('button',{name:'Start',exact:true})).toBeEnabled()

  await expect(page.getByRole('button',{name:'Start',exact:true})).toBeEnabled()
  await page.getByRole('button',{name:'Decrease Step length'}).click()
  await page.getByLabel('Add a step').fill('Review flashcards')
  await page.getByRole('button',{name:'Add',exact:true}).click()
  const remove=page.getByRole('button',{name:'Remove Review flashcards'})
  await expect(remove).toHaveCSS('height','44px')
  await expect(page.locator('.timer-step .fill>b')).toHaveText('Review flashcards')
  const duration=await page.locator('.timer-step small').getAttribute('aria-label')
  await expect(page.getByTestId('session-time')).toHaveText(duration!)
  await page.getByRole('button',{name:'Start',exact:true}).click()
  await expect(page.locator('.focus-status')).toHaveText('Review flashcards')
  await expect(page.getByRole('button',{name:'Pause'})).toBeVisible()
  for(const width of [375,1920]){
   await page.setViewportSize({width,height:900})
   expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true)
   for(const b of await page.locator('.length button').all()){
    const r=await b.boundingBox()
    expect(Math.min(r!.width,r!.height)).toBeGreaterThanOrEqual(44)
   }
  }
})
