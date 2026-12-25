import {test} from 'node:test'
import assert from 'node:assert/strict'
import {randomUUID} from 'node:crypto'
import {Pool} from 'pg'
import {clearProjectTasks} from '../src/planner.js'

test('bulk removal requires an exact revision set and keeps the project and unrelated actions',async()=>{
 const pool=new Pool({connectionString:process.env.DATABASE_URL,max:1})
 try{
  await pool.query('CREATE TEMP TABLE planner_entities(id uuid PRIMARY KEY,kind text,version integer,data jsonb)')
  const projectId=randomUUID()
  const tasks=Array.from({length:51},()=>({id:randomUUID(),version:1}))
  const input={projectId,version:1,tasks}
  const add=(id:string,kind:string,data:object)=>pool.query('INSERT INTO pg_temp.planner_entities VALUES($1,$2,1,$3)',[id,kind,data])
  await add(projectId,'project',{id:projectId})
  const other=randomUUID(),study=randomUUID()
  await add(other,'action',{projectId:randomUUID()})
  await add(study,'action',{projectId,preparationId:randomUUID()})
  for(const [i,t] of tasks.entries())await add(t.id,'action',{projectId,completed:i<36})
  assert.equal((await clearProjectTasks(pool,{...input,version:2})).code,409)
  assert.equal((await clearProjectTasks(pool,{...input,tasks:tasks.slice(1)})).code,409)
  assert.equal((await clearProjectTasks(pool,{...input,tasks:[...tasks,tasks[0]!]})).code,400)
  assert.equal((await clearProjectTasks(pool,{...input,tasks:[{id:other,version:1},...tasks.slice(1)]})).code,409)
  assert.equal((await clearProjectTasks(pool,{...input,tasks:[{...tasks[0]!,version:2},...tasks.slice(1)]})).code,409)
  assert.deepEqual(await clearProjectTasks(pool,input),{code:200,removed:51})
  assert.equal((await clearProjectTasks(pool,input)).code,409)
  assert.deepEqual((await pool.query('SELECT id FROM pg_temp.planner_entities')).rows.map(r=>r.id).sort(),[projectId,other,study].sort())
 }finally{await pool.end()}
})
