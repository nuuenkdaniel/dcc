import { test } from 'node:test'
import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { Pool } from 'pg'
import { migratePlanner, saveEntity } from '../src/planner.js'
import { easternDay } from '../src/planner-policy.js'

const url = process.env.DCC_WORKSPACE_TEST_DB
test('planner stars, bounded placement and exact same-day undo', { skip: !url }, async () => {
  const pool = new Pool({ connectionString: url })
  const projectId = randomUUID(),
    id = randomUUID(),
    manual = randomUUID()
  const date = easternDay(new Date()),
    deadline = '2099-01-01'
  const step = {
    id,
    projectId,
    title: 'Practice',
    minutes: 30,
    date: '',
    notes: '',
    needsRescheduling: true,
    completed: false,
    dismissed: false,
    assignmentStep: true,
  }
  const placed = { ...step, date, needsRescheduling: false }
  try {
    await migratePlanner(pool)
    await pool.query("insert into planner_entities(id,kind,data) values ($1,'project',$2),($3,'action',$4)", [
      projectId,
      { id: projectId, deadline },
      id,
      step,
    ])
    const star = {
      id: manual,
      projectId,
      title: 'Task',
      minutes: 30,
      date,
      notes: '',
      completed: false,
      dismissed: false,
      source: 'manual-project',
      important: true,
    }
    assert.equal((await saveEntity(pool, 'action', 0, { ...star, important: 1 })).code, 400)
    assert.equal((await saveEntity(pool, 'action', 0, star)).code, 200)
    const save = async (v: number, data: typeof step) => (await saveEntity(pool, 'action', v, data)).code
    for (const patch of [
      { date: '2000-01-01' },
      { date: deadline },
      { date: '2099-02-31' },
      { date: '2100-01-01' },
      { completed: true },
      { dismissed: true },
      { projectId: randomUUID() },
      { needsRescheduling: true },
      { source: 'manual-project' },
      { title: 'Changed' },
    ])
      assert.equal(await save(1, { ...placed, ...patch }), 400)
    assert.equal(await save(0, placed), 409)
    assert.equal(await save(1, placed), 200)
    assert.equal(await save(2, { ...step, title: 'Wrong' }), 400)
    assert.equal(await save(2, step), 200)
    assert.equal(await save(3, placed), 200)
    await pool.query("update planner_day_moves set day='2000-01-01' where id=$1", [id])
    assert.equal(await save(4, step), 400)
    for (const flag of ['completed', 'dismissed']) {
      await pool.query('update planner_entities set data=$2 where id=$1', [id, { ...step, [flag]: true }])
      assert.equal(await save(4, { ...placed, [flag]: true }), 400)
    }
  } finally {
    await pool.query('delete from planner_day_moves where id=$1', [id])
    await pool.query('delete from planner_entities where id=any($1)', [[projectId, id, manual]])
    await pool.end()
  }
})

test(
  'exam placement uses its current Eastern date and refuses stale or unlinked moves',
  { skip: !url },
  async () => {
    const pool = new Pool({ connectionString: url, max: 1 })
    const preparationId = randomUUID(),
      id = randomUUID()
    const event = {
      id: 'exam',
      calendarId: 'school',
      uid: 'sample',
      recurrenceId: null,
      start: '2099-01-03T02:00:00Z',
      allDay: false,
    }
    const step = {
      id,
      preparationId,
      projectId: preparationId + ':topic',
      title: 'Practice',
      minutes: 30,
      date: '',
      notes: '',
      needsRescheduling: true,
      completed: false,
      dismissed: false,
    }
    const placed = { ...step, date: '2099-01-01', needsRescheduling: false }
    try {
      await migratePlanner(pool)
      await pool.query('create temporary table calendar_sync_state(id integer,snapshot jsonb)')
      await pool.query(
        "insert into planner_entities(id,kind,data) values ($1,'preparation',$2),($3,'action',$4)",
        [preparationId, { id: preparationId, event }, id, step],
      )
      const save = async (version: number, data: typeof step) =>
        (await saveEntity(pool, 'action', version, data)).code
      assert.equal(await save(1, placed), 400)
      await pool.query('insert into calendar_sync_state values(1,$1)', [{ events: [event] }])
      assert.equal(await save(1, { ...placed, date: '2099-01-02' }), 400)
      assert.equal(await save(1, { ...placed, preparationId: randomUUID() }), 400)
      assert.equal(await save(1, placed), 200)
      assert.equal(await save(2, { ...placed, date: '2098-12-31' }), 400)
      assert.equal(await save(2, step), 200)
      assert.equal(await save(3, placed), 200)
      assert.equal(await save(4, { ...placed, completed: true }), 200)
      assert.equal(await save(5, step), 400)
    } finally {
      await pool.query('delete from planner_day_moves where id=$1', [id])
      await pool.query('delete from planner_entities where id=any($1)', [[preparationId, id]])
      await pool.end()
    }
  },
)
