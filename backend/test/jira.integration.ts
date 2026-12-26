import { test } from 'node:test'
import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { Pool } from 'pg'
import Fastify from 'fastify'
import { jiraRoutes, migrateJira, jiraActions } from '../src/jira.js'
import { migratePlanner } from '../src/planner.js'
import { migrate } from '../src/database.js'
import { readJira } from '../src/jira-api.js'
import { migratePush } from '../src/push.js'

const url = process.env.DCC_WORKSPACE_TEST_DB
test('fake Jira reads, token rotation, transitions and durable receipts', { skip: !url }, async () => {
  const schema = 'jira_' + randomUUID().replaceAll('-', '')
  const db = new Pool({ connectionString: url })
  await db.query('CREATE SCHEMA ' + schema)
  const pool = new Pool({ connectionString: url, options: '-c search_path=' + schema })
  const logs: string[] = []
  const app = Fastify({
    logger: {
      stream: {
        write: (line: string) => {
          logs.push(line)
        },
      },
    },
  })
  try {
    await migrate(pool)
    await migratePlanner(pool)
    await migrateJira(pool)
    await migratePush(pool)
    const project = { id: '1', key: 'KAN', name: 'Synthetic' }
    const site = 'workitsbu'
    await pool.query("INSERT INTO app_sessions VALUES('fake','test',now()+interval '1 day')")
    await pool.query(
      "INSERT INTO push_devices(device,session_hash,token_hash,secret,sites) VALUES($1,'fake','test','test',ARRAY['workitsbu'])",
      [randomUUID()],
    )
    const noAlerts = async () => assert.equal((await pool.query('SELECT * FROM push_queue')).rowCount, 0)
    let pause: (() => void) | undefined, signal: (() => void) | undefined
    let write = false,
      rejected = false,
      assign = true,
      created = 0,
      comments = 0,
      lose = false,
      moveCount = 0,
      searches = 0
    const status = (id: string) => ({
      name: 'Stage ' + id,
      id,
      statusCategory: { key: id === '2' ? 'done' : 'new' },
    })
    const issue = (id: string) => ({
      id,
      key: 'KAN-' + id,
      fields: { status: status('1'), project, summary: 'Private', assignee: { accountId: 'me' } },
    })
    const items = [issue('1')]
    const fake: typeof fetch = async (input, init) => {
      const u = new URL(String(input)),
        route = u.pathname.split('/3/').at(-1)!
      const body = JSON.parse(String(init?.body ?? 'null'))
      if (route.endsWith('tenant_info')) return Response.json({ cloudId: '12345678-1234-1234-1234-123456789012' })
      if (rejected) return new Response(null, { status: 401 })
      if (route === 'myself') return Response.json({ accountId: 'me' })
      if (route === 'project/KAN') return Response.json(project)
      if (route === 'search/jql') {
        searches++
        const response = Response.json({ issues: items, isLast: true })
        if (signal) {
          signal()
          signal = undefined
          await new Promise<void>((resolve) => {
            pause = resolve
          })
        }
        return response
      }
      if (route.endsWith('issuetypes')) return Response.json({ issueTypes: [{ id: '4', name: 'Bug' }] })
      if (route.endsWith('issuetypes/4')) return Response.json({ fields: assign ? [{ fieldId: 'assignee' }] : [] })
      if (route === 'issue') {
        if (!body.fields.summary) return new Response(null, { status: write ? 400 : 403 })
        created++
        if (lose) throw Error('lost')
        assert.equal(body.fields.assignee?.id, assign ? 'me' : undefined)
        const item = issue(String(created + 1))
        items.push(item)
        return Response.json(item, { status: 201 })
      }
      if (route.endsWith('/assignee')) {
        assert.equal(body.accountId, 'me')
        return new Response(null, { status: 204 })
      }
      if (route.endsWith('/comment')) {
        if (!body) return Response.json({ comments: [], total: 0 })
        comments++
        if (lose) throw Error('lost')
        return Response.json({ id: '8' }, { status: 201 })
      }
      if (route.endsWith('/transitions')) {
        if (!body)
          return Response.json({
            transitions: [
              {
                id: '5',
                to: status('2'),
                fields: { resolution: { required: true, allowedValues: [{ id: '7', name: 'Fixed' }] } },
              },
              { id: '6', to: status('1') },
            ],
          })
        moveCount++
        if (body.transition.id === '5') assert.equal(body.fields.resolution.id, '7')
        items[0]!.fields.status = status(body.transition.id === '5' ? '2' : '1')
        return new Response(null, { status: 204 })
      }
      if (route.startsWith('issue/'))
        return Response.json(items.find((i) => [i.key, i.id].includes(route.slice(6)))!)
      throw Error('Unexpected route')
    }
    jiraRoutes(app, pool, 'synthetic', readJira, true, fake)
    const post = (path = '', payload = {}) =>
      app.inject({ method: 'POST', url: '/api/v1/jira' + path, payload: { site, ...payload } })
    const token = { email: 'a@example.org', token: 'secret' }
    assert.equal((await post('', token)).json().writable, false)
    write = true
    assert.equal((await post('', { token: 'new' })).json().writable, true)
    const snapshot = async () => (await app.inject('/api/v1/jira/snapshot')).json()
    await pool.query('UPDATE jira_connections SET issues=NULL')
    await post()
    await noAlerts()
    items.push({ ...issue('80'), fields: { ...issue('80').fields, status: status('2') } })
    await post()
    await noAlerts()
    const details = await app.inject('/api/v1/jira/details?site=workitsbu&key=KAN-1')
    assert.equal(details.statusCode, 200)
    assert.equal(details.json().moves[0].fields[0].options[0].name, 'Fixed')
    assert.equal((await post('', { unexpected: true })).statusCode, 400)
    const baseline = (await snapshot()).accounts[1].synced
    assert.equal((await post('/status', { key: '../bad' })).statusCode, 400)
    const move = { key: 'KAN-1', transition: '5', statusId: '9', fields: {} }
    assert.equal((await post('/status', move)).statusCode, 409)
    move.statusId = '1'
    assert.equal((await post('/status', move)).statusCode, 400)
    assert.equal(moveCount, 0)
    const started = new Promise<void>((resolve) => {
      signal = resolve
    })
    const concurrent = post().then((r) => r.statusCode)
    await started
    assert.equal((await post('/status', { ...move, fields: { resolution: '7' } })).statusCode, 200)
    pause!()
    assert.equal(await concurrent, 409)
    assert.equal((await jiraActions(pool)).find((a) => a.data.jiraKey === 'KAN-1').data.completed, true)
    assert.equal((await snapshot()).tickets.find((t: any) => t.key === 'KAN-1').category, 'done')
    assert.equal((await post('/status', { ...move, statusId: '2', transition: '6' })).statusCode, 200)
    for (assign of [true, false]) {
      const b = { project: '1', type: '4', title: 'Private', fields: {}, requestId: randomUUID() }
      const first = await post('/create', b)
      assert.equal(first.statusCode, 200)
      assert.deepEqual((await post('/create', b)).json(), first.json())
    }
    assert.equal(created, 2)
    const comment = { key: 'KAN-1', text: 'Test comment', requestId: randomUUID() }
    for (let i = 0; i < 2; i++) assert.equal((await post('/comment', comment)).json().commentId, '8')
    assert.equal(comments, 1)
    assert.equal((await snapshot()).accounts[1].synced, baseline)
    await post()
    await noAlerts()
    items.push(issue('90'))
    await post()
    assert.equal((await pool.query("SELECT * FROM push_queue WHERE category='jira'")).rowCount, 1)
    lose = true
    const b = { project: '1', type: '4', title: 'Private', fields: {}, requestId: randomUUID() }
    comment.requestId = randomUUID()
    for (let i = 0; i < 2; i++) {
      assert.equal((await post('/create', b)).json().error, 'unknown')
      assert.equal((await post('/comment', comment)).json().error, 'unknown')
    }
    assert.equal(created, 3)
    assert.equal(comments, 2)
    rejected = true
    await post('', { token: 'wrong' })
    rejected = false
    assert.equal((await post()).statusCode, 200)
    rejected = true
    assert.equal((await post()).statusCode, 424)
    rejected = false
    const count = searches
    assert.equal((await post()).statusCode, 424)
    assert.equal(searches, count)
    assert.doesNotMatch(logs.join(''), /a@example.org|Private|Test comment|secret/)
    assert.equal((await app.inject('/api/v1/jira/details?site=workitsbu&key=bad')).statusCode, 400)
    assert.equal((await post('', { site: 'unknown' })).statusCode, 400)
  } finally {
    await app.close()
    await pool.end()
    await db.query('DROP SCHEMA ' + schema + ' CASCADE')
    await db.end()
  }
})
