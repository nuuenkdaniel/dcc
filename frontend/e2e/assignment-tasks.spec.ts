import {test,expect} from './authenticated'
test('assignment exposes linked tasks and honest empty state',async({page})=>{
 const project={id:'p',title:'Assignment example',kind:'assignment',category:'school',status:'active',remainingMinutes:60,progress:'',deadline:'2026-10-18'}
 let actions:any[]=[]
 await page.route('**/api/v1/planner/snapshot',r=>r.fulfill({json:{projects:[{data:project,version:1}],actions,status:{summary:'Deferred behind nearer deadlines.'}}}))
 await page.goto('http://127.0.0.1:5173/projects')
 await expect(page.locator('.detail .task-line')).toHaveCount(0)
 await expect(page.getByText(/No tasks yet/)).toBeVisible()
 actions=[{version:1,data:{id:'a',projectId:'p',title:'Draft the report',date:'2026-10-08',minutes:45,completed:false,dismissed:false,notes:'Outline the required sections.'}}]
 await page.evaluate(()=>window.dispatchEvent(new Event('focus')))
 await expect(page.locator('.detail .task-line')).toHaveCount(1)
 await expect(page.getByText('Draft the report',{exact:true})).toBeVisible()
 await expect(page.locator('.task-line').filter({hasText:'Oct 8'})).toBeVisible()
 await expect(page.locator('.task-line:has([aria-label^=Finish])').filter({hasText:'45 min'})).toBeVisible()
 await page.locator('.task-name').click()
 await expect(page.getByLabel('Notes')).toHaveValue('Outline the required sections.')
})
