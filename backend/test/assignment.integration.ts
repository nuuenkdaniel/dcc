import {test} from 'node:test'
import assert from 'node:assert/strict'
import {Pool} from 'pg'
import {randomUUID} from 'node:crypto'
import {migratePlanner,runPlanner,plannerSnapshot} from '../src/planner.js'
process.loadEnvFile('.env')
test('empty assignments stay empty across study refreshes',async()=>{
 const root=new Pool({connectionString:process.env.DATABASE_URL}),schema='assignment_'+randomUUID().replaceAll('-','');await root.query(`CREATE SCHEMA ${schema}`);const pool=new Pool({connectionString:process.env.DATABASE_URL,options:`-c search_path=${schema}`})
 try{
  await migratePlanner(pool)
  await pool.query("CREATE TABLE calendar_sync_state(snapshot jsonb,last_success timestamptz,id integer); INSERT INTO calendar_sync_state VALUES('{}',now(),1)")
  const id=randomUUID()
  await pool.query("INSERT INTO planner_entities(id,kind,data) VALUES($1,'project',$2)",[id,{id,kind:'assignment',title:'Test',status:'active',remainingMinutes:60}])
  for(const day of ['05','06']){
   assert.equal(await runPlanner(pool,async()=>{throw Error('Unexpected planning')},true,new Date('2026-10-'+day+'T10:00:00Z')),'generated')
   assert.equal((await plannerSnapshot(pool)).actions.length,0)
  }
 }finally{await pool.end();await root.query(`DROP SCHEMA ${schema} CASCADE`);await root.end()}
})
