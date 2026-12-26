import { JiraError, options, moves, ticket, type Call, type Ticket } from './jira-api.js'

export async function checkAccess(api: Call) {
  if (!(await api('myself')).accountId) throw new JiraError('token', 401)
  try {
    await api('issue', { fields: {} })
  } catch (error) {
    if (error instanceof JiraError) {
      if (error.status === 400 || error.status === 422) return true
      if (error.status === 401 || error.status === 403) return false
    }
    throw error
  }
  throw new JiraError('unavailable')
}
async function pages(api: Call, path: string, name: string) {
  const entries: any[] = []
  while (true) {
    const page = await api(path + '?maxResults=50&startAt=' + entries.length)
    const list = page[name] ?? page.values
    entries.push(...list)
    if (page.isLast || entries.length >= (page.total ?? entries.length)) return entries
    if (!list.length) throw new JiraError('unavailable')
  }
}
export async function form(api: Call, project: string, type?: string) {
  const path = 'issue/createmeta/' + project + '/issuetypes'
  const types = (await pages(api, path, 'issueTypes'))
    .filter((t) => !t.subtask)
    .map((t) => ({ id: String(t.id), name: t.name }))
  const selected = type ?? types[0]?.id
  if (!selected || !types.some((t) => t.id === selected)) throw new JiraError('unsupported', 422)
  const raw = await pages(api, path + '/' + selected, 'fields')
  const fields = raw.flatMap((f) => {
    const id = f.fieldId ?? f.key
    if (['project', 'issuetype', 'assignee', 'summary'].includes(id)) return []
    if (!['description', 'priority', 'duedate'].includes(id) && (!f.required || f.hasDefaultValue)) return []
    const choices = options(f)
    const kind = choices.length
      ? 'choice'
      : id === 'description' || f.schema?.custom?.endsWith(':textarea')
        ? 'document'
        : f.schema?.type === 'string'
          ? 'text'
          : f.schema?.type
    return [
      {
        id,
        name: f.name,
        required: !!f.required,
        kind,
        options: choices,
        multiple: f.schema?.type === 'array',
        initial: f.defaultValue?.id,
      },
    ]
  })
  return {
    types,
    type: selected,
    fields,
    assign: raw.some((f) => (f.fieldId ?? f.key) === 'assignee'),
    unsupported: fields.some(
      (f) => f.required && !['choice', 'document', 'number', 'date', 'text'].includes(f.kind),
    ),
  }
}
function document(value: string) {
  return {
    type: 'doc',
    version: 1,
    content: value
      .split('\n')
      .map((text) => ({ type: 'paragraph', content: text ? [{ type: 'text', text }] : [] })),
  }
}
function invalid(): never {
  throw new JiraError('field', 400)
}
function values(fields: any[], input: Record<string, string>) {
  const result: Record<string, unknown> = {}
  for (const field of fields) {
    const value = input[field.id]?.trim()
    if (!value) {
      if (field.required !== false) invalid()
      continue
    }
    if (field.options.length) {
      if (!field.options.some((o: any) => o.id === value)) invalid()
      result[field.id] = field.multiple ? [{ id: value }] : { id: value }
    } else if (field.kind === 'number')
      result[field.id] = Number.isFinite(Number(value)) ? Number(value) : invalid()
    else if (field.kind === 'document') result[field.id] = document(value)
    else if (field.kind === 'text' || field.kind === 'date') result[field.id] = value
    else invalid()
  }
  return result
}
export type Input = {
  site: string
  key: string
  project: string
  type: string
  title: string
  text: string
  fields: Record<string, string>
  statusId: string
  transition: string
  requestId: string
}
const unclear = () => new JiraError('unknown', 502)
export async function change(api: Call, b: Input, known: Ticket, comment: boolean) {
  const path = 'issue/' + b.key
  const before = await api(path)
  const me = (await api('myself')).accountId
  if (!me || before.id !== known.id || before.fields.assignee?.accountId !== me) throw new JiraError('gone', 404)
  const fresh = ticket(b.site, before)
  if (comment) {
    if (!b.text.trim()) invalid()
    try {
      const result = await api(path + '/comment', {
        body: document(b.text),
        properties: [{ key: 'dcc.request', value: b.requestId }],
      })
      if (!result?.id) throw unclear()
      return { commentId: result.id }
    } catch (e) {
      if (e instanceof JiraError && e.status < 500) throw e
      const page = await api(path + '/comment?orderBy=-created&maxResults=20&expand=properties').catch(() => null)
      const found = page?.comments.find((c: any) =>
        c.properties?.some((p: any) => p.key === 'dcc.request' && p.value === b.requestId),
      )
      if (found) return { commentId: found.id }
      throw unclear()
    }
  }
  if (fresh.statusId !== b.statusId) return { conflict: true, ticket: fresh }
  const move = (await moves(api, b.key)).find((m: any) => m.id === b.transition)
  if (!move) invalid()
  const fields = values(move.fields, b.fields)
  try {
    await api(path + '/transitions', { transition: { id: move.id }, fields })
  } catch (e) {
    if (e instanceof JiraError && e.status < 500) throw e
  }
  const after = await api(path).catch(() => null)
  if (!after || after.fields.status.id !== move.statusId) throw unclear()
  return { ticket: ticket(b.site, after), moves: await moves(api, b.key).catch(() => []) }
}
export async function create(api: Call, b: Input) {
  const meta = await form(api, b.project, b.type)
  if (meta.unsupported) throw new JiraError('unsupported', 422)
  const { accountId } = await api('myself')
  if (!accountId || !b.title.trim()) invalid()
  const fields = {
    ...values(meta.fields, b.fields),
    project: { id: b.project },
    issuetype: { id: b.type },
    summary: b.title.trim(),
    ...(meta.assign ? { assignee: { id: accountId } } : {}),
  }
  let created
  try {
    created = await api('issue', { fields, properties: [{ key: 'dcc.request', value: b.requestId }] })
  } catch (e) {
    if (e instanceof JiraError && e.status < 500) throw e
    const q = new URLSearchParams({
      jql: 'project = ' + b.project + ' AND creator = currentUser() ORDER BY created DESC',
      properties: 'dcc.request',
      maxResults: '20',
    })
    const page = await api('search/jql?' + q).catch(() => null)
    created = page?.issues.find((i: any) => i.properties?.['dcc.request'] === b.requestId)
  }
  if (!created?.id) throw unclear()
  const path = 'issue/' + created.id
  if (!meta.assign) await api(path + '/assignee', { accountId }, 'PUT').catch(() => {})
  const issue = await api(path).catch(() => null)
  if (!issue) return { created: created.key, unverified: true }
  if (issue.fields.assignee?.accountId !== accountId) return { created: created.key, unassigned: true }
  return { ticket: ticket(b.site, issue) }
}
