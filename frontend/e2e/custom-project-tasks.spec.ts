import {test,expect} from './authenticated'

async function expectCustomTaskButtonStyle(button:import('@playwright/test').Locator,kind:'primary'|'secondary'|'danger'){
 await button.page().mouse.move(0,0)
 await expect(button).toHaveCSS('background-color',kind==='primary'?'rgb(180, 165, 245)':kind==='secondary'?'rgb(37, 39, 64)':'rgb(61, 36, 48)')
 const style=await button.evaluate(element=>{const value=getComputedStyle(element);return {background:value.backgroundColor,color:value.color,border:value.borderStyle,minHeight:value.minHeight,radius:value.borderRadius}})
 expect(style).toMatchObject({
  background:kind==='primary'?'rgb(180, 165, 245)':kind==='secondary'?'rgb(37, 39, 64)':'rgb(61, 36, 48)',
  ...(kind==='danger'?{color:'rgb(255, 159, 154)'}:{}),
  border:'none',
  minHeight:kind==='secondary'?'44px':'52px',
  radius:'99px',
 })
 expect(style.background).not.toBe('rgb(239, 239, 239)')
}

test('a dated custom project task saves once and appears in its project and on matching Today',async({page})=>{
 await page.clock.install({time:new Date('2026-10-10T12:00:00-04:00')})
 const project={id:'11111111-1111-4111-8111-111111111111',title:'Portfolio',category:'personal',description:'',deadline:'',importance:2,remainingMinutes:60,progress:'',status:'active'}
 let actions:any[]=[],saves=0
 await page.route('**/api/v1/planner/snapshot',route=>route.fulfill({json:{projects:[{kind:'project',version:1,data:project}],actions,preparations:[],status:{}}}))
 await page.route('**/api/v1/workspace/writes',route=>{const change=route.request().postDataJSON().payload;saves++;actions=[{kind:'action',version:1,data:change.data}];return route.fulfill({json:{state:'saved',entry:{kind:'action',version:1,data:route.request().postDataJSON().payload.data}}})})
 await page.goto('/projects')
 await page.getByLabel('Add a task').fill('Polish landing page')
 await page.getByLabel('Add a task').press('Enter')
 await expect.poll(()=>saves).toBe(1)
 await page.locator('.task-name').click()
 await page.getByLabel('Day',{exact:true}).fill('2026-10-10')
 await page.getByLabel('Minutes').fill('40')
 await page.getByRole('button',{name:'Save task'}).click()
 await expect.poll(()=>saves).toBe(2)
 await expect(page.getByText('Polish landing page',{exact:true})).toBeVisible()
 expect(actions[0].data.source).toBe('manual-project')
 expect(actions[0].data.minutes).toBe(40)
 await page.goto('/')
 await expect(page.getByRole('button',{name:/^Polish landing page/})).toBeVisible()
 await expect(page.getByText('Portfolio',{exact:true})).toBeVisible()

 await expect.poll(()=>saves).toBe(2)
})

test('Hermes preview makes no mutation before confirmation and preserves prompt on failure',async({page})=>{
 const project={id:'11111111-1111-4111-8111-111111111111',title:'Portfolio',category:'personal',description:'',deadline:'',importance:2,remainingMinutes:60,progress:'',status:'active'}
 let mutations=0,fail=true
 await page.route('**/api/v1/planner/snapshot',route=>route.fulfill({json:{projects:[{kind:'project',version:1,data:project}],actions:[],preparations:[],status:{}}}))
 await page.route('**/api/v1/planner/custom-project-preview',route=>fail?route.fulfill({status:502,json:{error:'Preview unavailable'}}):route.fulfill({json:{suggestions:[{title:'Draft section',date:'2026-10-12',minutes:30,notes:'Specific output'}]}}))
 await page.route('**/api/v1/workspace/writes',route=>{mutations++;return route.fulfill({json:{state:'saved',entry:{kind:'action',version:1,data:route.request().postDataJSON().payload.data}}})})
 await page.goto('/projects')
 await page.getByRole('button',{name:'Ask Hermes'}).click()
 const prompt=page.getByLabel('What should it plan?')
 await prompt.fill('Give me tasks for Oct 10 and Oct 12')
 await page.getByRole('button',{name:'Suggest tasks'}).click()
 await expect(page.getByRole('alert')).toContainText('Preview unavailable')
 await expect(prompt).toHaveValue('Give me tasks for Oct 10 and Oct 12')
 expect(mutations).toBe(0)
 fail=false
 await page.getByRole('button',{name:'Suggest tasks'}).click()
 await expect(page.getByRole('checkbox',{name:/Draft section/})).toBeChecked()
 expect(mutations).toBe(0)
 await page.getByRole('button',{name:'Add 1 task'}).click()
 await expect.poll(()=>mutations).toBe(1)
})

test('custom task manual, prompt, review, and edit actions use scoped project button styles',async({page})=>{
 const project={id:'11111111-1111-4111-8111-111111111111',title:'Portfolio',category:'personal',description:'',deadline:'',importance:2,remainingMinutes:60,progress:'',status:'active'}
 const action={id:'22222222-2222-4222-8222-222222222222',source:'manual-project',projectId:project.id,title:'Existing custom task',date:'2026-10-12',minutes:30,notes:'',completed:false,dismissed:false}
 await page.route('**/api/v1/planner/snapshot',route=>route.fulfill({json:{projects:[{kind:'project',version:1,data:project}],actions:[{kind:'action',version:1,data:action}],preparations:[],status:{}}}))
 await page.route('**/api/v1/planner/custom-project-preview',route=>route.fulfill({json:{suggestions:[{title:'Review launch copy',date:'2026-10-13',minutes:25,notes:''}]}}))
 await page.setViewportSize({width:375,height:900})
 await page.goto('/projects')

 await page.locator('.project-choice').first().click()
 await expect(page.getByLabel('Add a task')).toBeVisible()
 await page.locator('.task-name').click()
 await expectCustomTaskButtonStyle(page.getByRole('button',{name:'Save task'}),'primary')
 await expectCustomTaskButtonStyle(page.getByRole('button',{name:'Delete'}),'danger')
 const close=page.getByRole('button',{name:'Close'})
 await expectCustomTaskButtonStyle(close,'secondary')
 await page.getByRole('button',{name:'Delete'}).focus()
 await page.keyboard.press('Tab')
 await expect(close).toBeFocused()
 expect(await close.evaluate(element=>getComputedStyle(element).outlineStyle)).toBe('solid')
 await close.click()
 await page.getByRole('button',{name:'Ask Hermes to plan'}).click()
 const preview=page.getByRole('button',{name:'Suggest tasks'})
 await expect(preview).toBeDisabled()
 await page.getByLabel('What should it plan?').fill('Suggest a review task')
 await preview.click()
 await expect(page.getByRole('checkbox',{name:/Review launch copy/})).toBeChecked()
 await expectCustomTaskButtonStyle(page.getByRole('button',{name:'Add 1 task'}),'primary')
 expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true)
})
