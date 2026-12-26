import { checkAccess, form, change, create, type Input } from './jira-write.js'
import { enqueueJira } from './push.js'
import { createCipheriv, createDecipheriv, randomBytes, randomUUID, scryptSync } from 'node:crypto'
import type { FastifyInstance, FastifyRequest, FastifyReply } from 'fastify'
import type { Pool } from 'pg'

import {
  sites,
  connection,
  details,
  ticket,
  type Project,
  JiraError,
  readJira,
  type Ticket,
  type Credentials,
} from './jira-api.js'
export { readJira }

function action(site: string, t: Ticket, projectId: string) {
  return {
    kind: 'action',
    version: 1,
    data: {
      id: 'jira-' + site + '-' + t.id,
      source: 'jira',
      projectId,
      title: t.title,
      jiraKey: t.key,
      jiraSite: site,
      jiraStatus: t.status,
      notes: '',
      date: '',
      minutes: 0,
      completed: t.category === 'done',
      dismissed: false,
    },
  }
}
export const openIds = (rows: Ticket[]) => rows.filter((t) => t.category !== 'done').map((t) => t.id)
const policy = {
  logLevel: 'silent' as const,
  config: { rateLimit: { max: 45, timeWindow: '1 minute' } },
  // Fastify's normal validator can silently strip extra properties. Reject
  // them before validation so a misspelled write cannot become a sync.
  preValidation: async (req: FastifyRequest, reply: FastifyReply) => {
    const get = req.method === 'GET' || req.method === 'HEAD'
    const source = get ? req.query : req.body
    const spec = (get ? req.routeOptions.schema?.querystring : req.routeOptions.schema?.body) as
      | { properties?: Record<string, unknown> }
      | undefined
    if (
      source &&
      typeof source === 'object' &&
      Object.keys(source).some((k) => !Object.hasOwn(spec?.properties ?? {}, k))
    )
      return reply.code(400).send({ error: 'field' })
  },
}
const siteSchema = { type: 'string', enum: [...sites.keys()] }
const keySchema = { type: 'string', pattern: '^[A-Z][A-Z0-9_]{0,49}-[1-9][0-9]{0,17}$' }
function schema(properties: Record<string, unknown>, required = Object.keys(properties)) {
  return { type: 'object', required, additionalProperties: false, properties }
}
export async function migrateJira(pool: Pool) {
  await pool.query(`CREATE TABLE IF NOT EXISTS jira_connections(
    site text PRIMARY KEY, secret text NOT NULL, synced timestamptz NOT NULL, failed boolean DEFAULT false,
    projects jsonb NOT NULL, tickets jsonb NOT NULL)`)
  await pool.query(`CREATE TABLE IF NOT EXISTS jira_receipts(id uuid PRIMARY KEY,site text NOT NULL,result jsonb)`)
  await pool.query(`ALTER TABLE jira_connections
   ADD COLUMN IF NOT EXISTS issues jsonb,
   ADD COLUMN IF NOT EXISTS catalog jsonb DEFAULT '[]',
   ADD COLUMN IF NOT EXISTS writable boolean DEFAULT false,
   ADD COLUMN IF NOT EXISTS failure text,
   ADD COLUMN IF NOT EXISTS retry_at timestamptz,
   ADD COLUMN IF NOT EXISTS revision bigint DEFAULT 0,
   ADD COLUMN IF NOT EXISTS reconcile text[] DEFAULT '{}'`)
}

export async function jiraActions(pool: Pool) {
  const rows = await pool.query('SELECT tickets FROM jira_connections')
  return rows.rows.flatMap((row) => row.tickets)
}

export function jiraRoutes(
  app: FastifyInstance,
  pool: Pool,
  password: string,
  read = readJira,
  push = false,
  request = fetch,
) {
  const key = scryptSync(password, 'dcc-jira-credentials-v1', 32)
  function seal(credentials: Credentials) {
    const iv = randomBytes(12)
    const cipher = createCipheriv('aes-256-gcm', key, iv)
    const data = Buffer.concat([cipher.update(JSON.stringify(credentials)), cipher.final()])
    return Buffer.concat([iv, cipher.getAuthTag(), data]).toString('base64')
  }
  function open(secret: string): Credentials {
    const data = Buffer.from(secret, 'base64')
    const cipher = createDecipheriv('aes-256-gcm', key, data.subarray(0, 12))
    cipher.setAuthTag(data.subarray(12, 28))
    return JSON.parse(Buffer.concat([cipher.update(data.subarray(28)), cipher.final()]).toString())
  }
  async function account(site: string) {
    const row = (await pool.query('SELECT * FROM jira_connections WHERE site=$1', [site])).rows[0]
    if (!row?.secret) throw new JiraError('gone', 404)
    if (row.failure === 'token') throw new JiraError('token', 401)
    if (row.retry_at > Date.now())
      throw new JiraError('limited', 429, Math.ceil((row.retry_at - Date.now()) / 1000))
    return row
  }
  async function failure(site: string, error: unknown, revision?: string) {
    const e = error instanceof JiraError ? error : new JiraError('unavailable')
    if (revision !== undefined && ['token', 'limited', 'unavailable'].includes(e.code))
      await pool.query(
        "UPDATE jira_connections SET failed=true,failure=$2,retry_at=now()+$3*interval '1 second' WHERE site=$1 AND revision=$4",
        [site, e.code, e.retry, revision],
      )
    return e
  }
  function reject(reply: FastifyReply, error: unknown) {
    const e = error instanceof JiraError ? error : new JiraError('unavailable')
    if (e.retry) reply.header('Retry-After', e.retry)
    return reply.code(e.code === 'token' ? 424 : e.status).send({ error: e.code })
  }
  app.get('/api/v1/jira/snapshot', policy, async () => {
    const { rows } = await pool.query(
      "SELECT site,synced,failed,failure,writable,catalog,issues FROM jira_connections WHERE secret<>''",
    )
    return {
      accounts: [...sites.keys()].map((site) => {
        const r = rows.find((x) => x.site === site)
        return {
          site,
          synced: r?.synced,
          failed: r?.failed,
          error: r?.failure,
          writable: r?.writable,
          projects: r?.catalog ?? [],
        }
      }),
      tickets: rows.flatMap((r) => r.issues ?? []),
    }
  })
  app.get<{ Querystring: { site: string; key: string } }>(
    '/api/v1/jira/details',
    { ...policy, schema: { querystring: schema({ site: siteSchema, key: keySchema }) } },
    async (req, reply) => {
      const { site, key } = req.query
      let row
      try {
        row = await account(site)
        const known = row.issues?.find((t: Ticket) => t.key === key)
        if (!known) throw new JiraError('gone', 404)
        const result = await details(await connection(site, open(row.secret), request), site, key, row.writable)
        if (result.id !== known.id) throw new JiraError('gone', 404)
        return result
      } catch (error) {
        return reject(reply, await failure(site, error, row?.revision))
      }
    },
  )
  const busy = new Set<string>()
  const number = { type: 'string', pattern: '^[0-9]{1,20}$' }
  const requestId = { type: 'string', format: 'uuid' }
  const fields = {
    type: 'object',
    maxProperties: 60,
    propertyNames: { pattern: '^[a-zA-Z][a-zA-Z0-9_]*$' },
    additionalProperties: { type: 'string', maxLength: 30000 },
  }
  const routes = [
    ['/api/v1/jira/form', { site: siteSchema, project: number, type: number }, ['site', 'project']],
    [
      '/api/v1/jira/create',
      {
        site: siteSchema,
        project: number,
        type: number,
        title: { type: 'string', minLength: 1, maxLength: 255 },
        fields,
        requestId,
      },
    ],
    ['/api/v1/jira/status', { site: siteSchema, key: keySchema, transition: number, statusId: number, fields }],
    [
      '/api/v1/jira/comment',
      { site: siteSchema, key: keySchema, text: { type: 'string', minLength: 1, maxLength: 30000 }, requestId },
    ],
  ] as const
  for (const [path, properties, required] of routes) {
    app.post<{ Body: Input }>(
      path,
      { ...policy, schema: { body: schema(properties, required ? [...required] : undefined) } },
      async (req, reply) => {
        const b = req.body,
          { site } = b
        if (busy.has(site)) return reject(reply, new JiraError('busy', 409))
        busy.add(site)
        let row,
          reserved = false,
          confirmed = false
        try {
          row = await account(site)
          if (!row.writable) throw new JiraError('permission', 403)
          const known = row.issues.find((t: Ticket) => t.key === b.key)
          if (b.key ? !known : !row.catalog.some((p: Project) => p.id === b.project))
            throw new JiraError('gone', 404)
          if (b.requestId) {
            const existing = (
              await pool.query('SELECT result FROM jira_receipts WHERE id=$1 AND site=$2', [b.requestId, site])
            ).rows[0]
            if (existing) {
              if (!existing.result) throw new JiraError('unknown')
              return existing.result
            }
          }
          const api = await connection(site, open(row.secret), request)
          if (path.endsWith('/form')) return await form(api, b.project, b.type)
          // Commit the claim before sending to Jira. A crash leaves an uncertain
          // receipt, never permission for another create or comment.
          if (b.requestId) {
            const claim = await pool.query(
              'INSERT INTO jira_receipts(id,site) VALUES($1,$2) ON CONFLICT DO NOTHING',
              [b.requestId, site],
            )
            if (!claim.rowCount) {
              const prior = (
                await pool.query('SELECT result FROM jira_receipts WHERE id=$1 AND site=$2', [b.requestId, site])
              ).rows[0]
              if (!prior?.result) throw new JiraError('unknown')
              return prior.result
            }
            reserved = true
          }
          const result: any = b.key ? await change(api, b, known, path.endsWith('/comment')) : await create(api, b)
          confirmed = true
          if (result.commentId) {
            const issue = await api('issue/' + b.key).catch(() => null)
            if (issue) result.ticket = ticket(site, issue)
          }
          if (result.ticket) {
            const t = result.ticket
            const issues = [...row.issues.filter((i: Ticket) => i.id !== t.id), t]
            const projects = row.projects
            const actions = issues.map((i) => action(site, i, projects[i.project.id]))
            const saved = await pool.query(
              `UPDATE jira_connections SET issues=$1,tickets=$2,revision=revision+1,
        reconcile=ARRAY(SELECT DISTINCT unnest(reconcile||ARRAY[$3::text])) WHERE site=$4 AND revision=$5`,
              [JSON.stringify(issues), JSON.stringify(actions), t.id, site, row.revision],
            )
            if (!saved.rowCount) throw new JiraError('unknown')
          }
          if (result.conflict) return reply.code(409).send({ error: 'changed', ticket: result.ticket })
          if (reserved) await pool.query('UPDATE jira_receipts SET result=$1 WHERE id=$2', [result, b.requestId])
          return result
        } catch (error) {
          if (reserved && !confirmed && error instanceof JiraError && error.status < 500)
            await pool.query('DELETE FROM jira_receipts WHERE id=$1', [b.requestId])
          return reject(reply, await failure(site, error, row?.revision))
        } finally {
          busy.delete(site)
        }
      },
    )
  }
  const syncing = new Set<string>()
  async function sync(site: string, credentials?: Credentials) {
    if (busy.has(site) || syncing.has(site)) throw new JiraError('busy', 409)
    syncing.add(site)
    if (credentials) busy.add(site)
    let revision
    try {
      const old = (await pool.query('SELECT * FROM jira_connections WHERE site=$1', [site])).rows[0]
      if (!credentials) {
        await account(site)
        revision = old.revision
      }
      const writable = credentials ? await checkAccess(await connection(site, credentials, request)) : old.writable
      const result = await read(site, credentials ?? open(old.secret), request, old?.reconcile ?? [])
      const projects: Record<string, string> = old?.projects ?? {}
      const client = await pool.connect()
      try {
        await client.query('BEGIN')
        await client.query('SELECT pg_advisory_xact_lock(817340)')
        {
          if (!credentials && busy.has(site)) throw new JiraError('busy', 409)
          const latest = (await client.query('SELECT * FROM jira_connections WHERE site=$1 FOR UPDATE', [site]))
            .rows[0]
          if (
            latest?.revision !== old?.revision ||
            latest?.secret !== old?.secret ||
            latest?.synced?.getTime() !== old?.synced?.getTime()
          )
            throw new JiraError('busy', 409)
        }
        for (const project of result.projects) {
          if (projects[project.id]) continue
          const id = randomUUID()
          projects[project.id] = id
          const data = {
            id,
            title: project.name.slice(0, 240),
            category: site === 'issretail' ? 'work' : 'personal',
            description: '',
            deadline: '',
            importance: 2,
            remainingMinutes: 0,
            progress: '',
            status: 'active',
            kind: 'project',
            jiraSite: site,
            jiraKey: project.key,
          }
          await client.query("INSERT INTO planner_entities(id,kind,data) VALUES($1,'project',$2)", [id, data])
        }
        const tickets = result.tickets.map((t) => action(site, t, projects[t.project.id]!))
        await client.query(
          `INSERT INTO jira_connections(site,secret,synced,projects,tickets,issues,catalog,writable) VALUES($1,$2,now(),$3,$4,$5,$6,$7)
          ON CONFLICT(site) DO UPDATE SET secret=excluded.secret,synced=now(),failed=false,failure=NULL,retry_at=NULL,
          projects=excluded.projects,tickets=excluded.tickets,issues=excluded.issues,catalog=excluded.catalog,writable=excluded.writable,
          revision=jira_connections.revision+1,reconcile='{}'`,
          [
            site,
            credentials ? seal(credentials) : old.secret,
            projects,
            JSON.stringify(tickets),
            JSON.stringify(result.tickets),
            JSON.stringify(result.projects),
            writable,
          ],
        )
        if (push && !credentials && old?.issues) {
          const baseline = openIds(old.issues)
          // A created issue may not have been readable immediately after Jira accepted it.
          const mine = await client.query(
            "SELECT result->>'created' AS key FROM jira_receipts WHERE site=$1 AND result ? 'created'",
            [site],
          )
          const selfCreated = new Set(mine.rows.map((r) => r.key))
          await enqueueJira(client, site, baseline, openIds(result.tickets.filter((t) => !selfCreated.has(t.key))))
        }
        await client.query('COMMIT')
        return { ok: true, writable }
      } catch (error) {
        await client.query('ROLLBACK')
        throw error
      } finally {
        client.release()
      }
    } catch (error) {
      if (!credentials && revision !== undefined && !(error instanceof JiraError && error.code === 'busy'))
        await pool.query('UPDATE jira_connections SET failed=true WHERE site=$1 AND revision=$2', [site, revision])
      throw await failure(site, error, revision)
    } finally {
      syncing.delete(site)
      if (credentials) busy.delete(site)
    }
  }
  const timer = setInterval(async () => {
    try {
      const connected = await pool.query(
        "SELECT site FROM jira_connections WHERE secret<>'' AND failure IS DISTINCT FROM 'token' AND (retry_at IS NULL OR retry_at<=now())",
      )
      for (const row of connected.rows) await sync(row.site).catch(() => {})
    } catch {
      app.log.warn('Jira sync unavailable')
    }
  }, 300000)
  timer.unref()
  app.addHook('onClose', async () => {
    clearInterval(timer)
  })
  app.get('/api/v1/jira', policy, async () => {
    const rows = await pool.query(
      'SELECT site,synced,failed,writable,failure,jsonb_array_length(tickets) AS count FROM jira_connections WHERE length(secret)>0',
    )
    return [...sites.keys()].map((site) => ({ site, ...rows.rows.find((row) => row.site === site) }))
  })
  app.post<{ Body: { site: string; email?: string; token?: string; disconnect?: boolean } }>(
    '/api/v1/jira',
    {
      ...policy,
      schema: {
        body: schema(
          {
            site: siteSchema,
            email: { type: 'string', maxLength: 320 },
            token: { type: 'string', maxLength: 4096 },
            disconnect: { type: 'boolean' },
          },
          ['site'],
        ),
      },
    },
    async (req, reply) => {
      let { site, email, token, disconnect } = req.body ?? {}
      if (!sites.has(site) || (disconnect && (token !== undefined || email !== undefined)))
        return reply.code(400).send()
      if (disconnect === true) {
        if (busy.has(site) || syncing.has(site)) return reply.code(409).send()
        busy.add(site)
        try {
          await pool.query(
            push
              ? `WITH disconnected AS (UPDATE jira_connections SET secret='',tickets='[]',issues=NULL,catalog='[]',writable=false,reconcile='{}',revision=revision+1 WHERE site=$1 RETURNING site)
         DELETE FROM push_queue WHERE site IN (SELECT site FROM disconnected)`
              : "UPDATE jira_connections SET secret='',tickets='[]',issues=NULL,catalog='[]',writable=false,reconcile='{}',revision=revision+1 WHERE site=$1",
            [site],
          )
          await pool.query('UPDATE jira_receipts SET result=NULL WHERE site=$1', [site])
        } finally {
          busy.delete(site)
        }
        return { ok: true }
      }
      if (email !== undefined || token !== undefined) {
        {
          const row = (await pool.query('SELECT secret FROM jira_connections WHERE site=$1', [site])).rows[0]
          if (row?.secret) email = open(row.secret).email
        }
        if (
          typeof email !== 'string' ||
          !email.includes('@') ||
          email.includes(':') ||
          typeof token !== 'string' ||
          !token.trim()
        )
          return reply.code(400).send()
      }
      try {
        return await sync(site, email && token ? { email, token } : undefined)
      } catch (error) {
        return reject(reply, error)
      }
    },
  )
}
