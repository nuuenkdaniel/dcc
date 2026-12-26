import {test,expect} from './authenticated'
test('16 unplaced tasks appear only today, support keyboard completion, and update after completion',async({page})=>{
 let actions=Array.from({length:16},(_,index)=>({kind:'action',version:1,data:{id:`unplaced-${index}`,title:`Unfinished review ${index+1}`,date:'',needsRescheduling:true,assignmentStep:true,minutes:45,notes:'',completed:false,dismissed:false,projectId:'recovery-project'}}))
 const projects=[{kind:'project',version:1,data:{id:'recovery-project',title:'Recovery project',kind:'assignment'}}]
 await page.route('**/api/v1/planner/snapshot',r=>r.fulfill({json:{projects,preparations:[],actions,status:{}}}));
 await page.route('**/api/v1/workspace/writes',r=>{const change=r.request().postDataJSON().payload;actions=actions.map(entry=>entry.data.id===change.data.id?{...entry,version:entry.version+1,data:change.data}:entry);return r.fulfill({json:{state:'saved',entry:{kind:change.kind,data:change.data,version:change.version+1}}})});
 await page.goto('/');
 const details=page.locator('section').filter({has:page.getByRole('heading',{name:'Needs a day'})}).last()
 await expect(details.locator('.task-line')).toHaveCount(16)
 await page.locator('.calendar-day[aria-pressed=false]').first().click()
 await expect(details).toHaveCount(0)
 await page.getByRole('button',{name:'Today',exact:true}).click()
 await expect(details.locator('.task-line')).toHaveCount(16)
 await details.getByRole('button',{name:'Finish Unfinished review 1',exact:true}).press('Enter')
 await expect(details.locator('.task-line')).toHaveCount(15)
 await page.setViewportSize({width:375,height:900})
 expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy()
})
test('following Today advances after midnight but explicit date remains selected',async({page})=>{
 await page.clock.install({time:new Date('2026-10-04T12:00:00')});await page.goto('/');
 await page.clock.setSystemTime(new Date('2026-10-05T12:00:00'));await page.evaluate(()=>window.dispatchEvent(new Event('focus')));
 await expect(page.locator('.heading p')).toContainText('October 5');
 await page.getByRole('button',{name:'Previous week'}).click()
 await page.getByRole('button',{name:/Sunday, October 4/}).click();
 await page.clock.setSystemTime(new Date('2026-10-06T12:00:00'));await page.evaluate(()=>window.dispatchEvent(new Event('focus')));
 await expect(page.locator('.heading p')).toContainText('October 4');
})
