import {test,expect} from './authenticated'
import type {Page} from '@playwright/test'

const project={id:'control-project',title:'Control audit project',category:'personal',description:'Synthetic instructions',deadline:'2030-10-20',importance:2,remainingMinutes:90,progress:'',status:'active'}

async function expectThemed(page:Page,selector:string,pseudo?:string){
 const style=await page.locator(selector).first().evaluate((element,pseudo)=>{const value=getComputedStyle(element,pseudo);return {background:value.backgroundColor,color:value.color,border:value.borderStyle,radius:value.borderRadius}},pseudo)
 expect(style.background).not.toBe('rgb(239, 239, 239)')
 expect(style.background).not.toBe('rgb(255, 255, 255)')
 expect(style.color).not.toBe('rgb(0, 0, 0)')
 expect(style.border).not.toBe('outset')
 expect(style.radius).not.toBe('0px')
}

test('shared controls stay themed and operable across primary routes',async({page})=>{
 await page.route('**/api/v1/calendar/snapshot',route=>route.fulfill({json:{calendars:[{id:'calendar',name:'School'}],events:[],lastSuccess:new Date().toISOString()}}))

 await page.goto('/')
 await expectThemed(page,'.add-row input')
 await expectThemed(page,'.add-row button')
 await expectThemed(page,'.timeline > .row button')
 await page.getByPlaceholder('Add a task for this day').fill('Synthetic control task')
 await page.getByRole('button',{name:'Add',exact:true}).click()
 await expect(page.getByText('Synthetic control task',{exact:true})).toBeVisible()

 await page.goto('/inbox')
 await expectThemed(page,'.mail-page .chip')
 await expectThemed(page,'.mail-page input')

 await page.goto('/prices')
 await expect(page.getByRole('heading',{name:'Feature retired',exact:true})).toBeVisible()
 await expect(page.getByRole('button',{name:'Price tracker',exact:true})).toHaveCount(0)
 await expect(page.getByLabel('Target price (USD)')).toHaveCount(0)

 await page.goto('/settings')
 await expectThemed(page,'.prefs input')
 await expectThemed(page,'.prefs button')
 await expectThemed(page,'.prefs textarea')
 await expectThemed(page,'.prefs .solid')
 await page.getByLabel('What counts as important').fill('Synthetic rule')
 await page.getByRole('button',{name:'Save rules',exact:true}).click()
 await expect(page.getByRole('status').filter({hasText:'Saved.'})).toBeVisible()

  await page.goto('/pomodoro')
  await page.setViewportSize({width:375,height:900})
  await expect(page.getByRole('button',{name:'Start',exact:true})).toBeEnabled()

 await expectThemed(page,'.aside input')
 await expectThemed(page,'.aside .add-row button')
 await page.getByLabel('Add a step').fill('Synthetic focus block')
 await page.getByRole('button',{name:'Add'}).click()
 await expect(page.locator('.aside').getByText('Synthetic focus block',{exact:true})).toBeVisible()
 expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true)
})

test('expanded project and study forms theme text, select, file, and dialog controls at 375px',async({page})=>{
 const event={id:'exam',calendarId:'calendar',uid:'exam-uid',recurrenceId:null,title:'Synthetic exam',start:'2030-10-12',end:'2030-10-13',allDay:true,description:'',location:''}
 await page.clock.install({time:new Date('2030-10-12T12:00:00')})
 await page.route('**/api/v1/planner/snapshot',route=>route.fulfill({json:{projects:[{kind:'project',version:1,data:project}],actions:[],preparations:[],status:{}}}))
 await page.route('**/api/v1/calendar/snapshot',route=>route.fulfill({json:{calendars:[{id:'calendar',name:'School'}],events:[event],lastSuccess:new Date().toISOString()}}))
 await page.setViewportSize({width:375,height:1000})

 await page.goto('/projects')
 await page.locator('.project-choice').first().click()
 await page.getByRole('button',{name:'Edit Control audit project'}).click()
 await expectThemed(page,'.panel textarea')
 await expectThemed(page,'.panel .chip')
 await expectThemed(page,'.project-file-input','::file-selector-button')
 await page.getByLabel('Attach a brief or notes').setInputFiles({name:'synthetic.txt',mimeType:'text/plain',buffer:Buffer.from('Synthetic study material')})
 await expect(page.getByText('synthetic.txt',{exact:true})).toBeVisible()
 expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true)

 await page.goto('/')
 await page.getByText('Synthetic exam',{exact:true}).click()
 await page.getByRole('button',{name:'Plan study for this exam'}).click()
 await expectThemed(page,'.prepare input[type=date]')
 await expectThemed(page,'.prepare textarea')
 await expectThemed(page,'.prepare input[type="file"]','::file-selector-button')
 await expect(page.getByRole('button',{name:'Save study plan'})).toBeDisabled()
 await page.getByLabel('Upload notes').setInputFiles({name:'study.txt',mimeType:'text/plain',buffer:Buffer.from('Synthetic study material')})
 await expect(page.getByText('Text extracted. Review it below before asking Hermes.',{exact:true})).toBeVisible()

 await page.goto('/')
 await page.getByRole('button',{name:'New event',exact:true}).click()
 await expectThemed(page,'.panel input')
 await expectThemed(page,'.panel .chip')
 await page.getByRole('button',{name:'More options'}).click()
 await expectThemed(page,'.panel textarea')
 await expectThemed(page,'.panel .solid')
 await page.getByLabel('Title').fill('Operable dialog')
 page.once('dialog',d=>d.accept())
 await page.getByRole('button',{name:'Close',exact:true}).click()
 expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true)
})

test('previous planner drafts are discoverable without an automatic upload',async({page})=>{
 await page.addInitScript(project=>localStorage.setItem('daymark.planner.v1',JSON.stringify({snapshot:{projects:[],actions:[]},pending:[{kind:'project',version:0,data:project}]})),project)
 let writes=0
 await page.route('**/api/v1/workspace/writes',route=>{writes++;return route.fulfill({json:{state:'failed',code:409},status:409})})
 await page.goto('/projects')
 await page.getByRole('button',{name:'Review',exact:true}).click()
 await expect(page.getByRole('button',{name:'Save this draft'})).toBeEnabled()
 expect(writes).toBe(0)
})

test('login controls use the same dark primary treatment at mobile width',async({page})=>{
 await page.route('**/api/v1/auth/session',route=>route.fulfill({json:{configured:true,authenticated:false}}))
 await page.setViewportSize({width:375,height:800})
 await page.goto('/login')
 await expectThemed(page,'.auth-screen input')
 await expectThemed(page,'.auth-screen button')
 await page.getByLabel('Username').fill('synthetic-user')
 await page.getByLabel('Password').fill('synthetic-password')
 await page.getByRole('button',{name:'Sign in',exact:true}).click()
 await expect(page.getByText('Sign-in failed.',{exact:false})).toBeVisible()
 expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true)
})


test('Schedule controls remain contained at constrained, phone, and desktop widths',async({page},testInfo)=>{
 await page.route('**/api/v1/calendar/snapshot',route=>route.fulfill({json:{calendars:[{id:'calendar',name:'School'}],events:[],lastSuccess:new Date().toISOString()}}))
 const viewports=[
  {name:'constrained',width:1280,height:900},
  {name:'phone',width:375,height:900},
  {name:'desktop',width:1680,height:1000},
 ]
 for(const viewport of viewports){
  await page.setViewportSize({width:viewport.width,height:viewport.height})
  await page.goto('/')
  const card=page.locator('.timeline')
  const controls=page.locator('.timeline > .row')
  await expect(controls.getByRole('button',{name:'Sync calendar',exact:true})).toHaveCount(0)
  await expect(controls.getByRole('button',{name:'New event',exact:true})).toBeVisible()
  const geometry=await controls.evaluate((element)=>{
   const card=element.closest('.timeline')!.getBoundingClientRect()
   const controls=element.getBoundingClientRect()
   const buttons=[...element.querySelectorAll('button,a')].map(control=>{
    const rect=control.getBoundingClientRect()
    return {left:rect.left,right:rect.right,top:rect.top,bottom:rect.bottom,height:rect.height}
   })
   return {card:{left:card.left,right:card.right},controls:{left:controls.left,right:controls.right},buttons,scrollWidth:document.documentElement.scrollWidth,innerWidth:window.innerWidth}
  })
  expect(geometry.scrollWidth).toBeLessThanOrEqual(geometry.innerWidth)
  expect(geometry.controls.left).toBeGreaterThanOrEqual(geometry.card.left)
  expect(geometry.controls.right).toBeLessThanOrEqual(geometry.card.right)
  for(const button of geometry.buttons){
   expect(button.left).toBeGreaterThanOrEqual(geometry.card.left)
   expect(button.right).toBeLessThanOrEqual(geometry.card.right)
   if(viewport.name==='phone')expect(button.height).toBeGreaterThanOrEqual(44)
  }
  await card.screenshot({path:testInfo.outputPath(`schedule-controls-${viewport.name}.png`)})
 }
})
