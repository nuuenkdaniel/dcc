import { test, expect } from './authenticated'

test('button and keyboard reorder determine focus order', async ({ page }) => {
  await page.goto('http://127.0.0.1:5173/pomodoro')
  await expect(page.getByRole('button',{name:'Start',exact:true})).toBeEnabled()

  for (const name of ['Read', 'Practice', 'Review']) {
    await page.getByLabel('Add a step', { exact: true }).fill(name)
    await page.getByRole('button', { name: 'Add' }).click()
  }
  const handle=page.getByRole('button',{name:'Move Review up'})
  await handle.click()
  await handle.click()
  await expect(page.locator('.timer-step .fill>b')).toHaveText(['Review', 'Read', 'Practice'])
  await page.getByRole('button',{name:'Move Review down'}).focus()
  await page.keyboard.press('Enter')
  await expect(page.locator('.timer-step .fill>b')).toHaveText(['Read', 'Review', 'Practice'])
  await handle.press('Enter')

  await page.getByRole('button', { name: 'Start',exact:true }).click()
  await expect(handle).toBeDisabled()
  await expect(page.locator('.focus-status')).toHaveText('Review')
})
