export const sites = new Map([
  ['issretail', ''],
  ['workitsbu', 'KAN'],
  ['meet-pebble', 'PEB'],
])
export type Project = { id: string; key: string; name: string }
export type Ticket = {
  id: string
  key: string
  title: string
  project: Project
  category?: string
  status?: string
}
export type Credentials = { email: string; token: string }
export class JiraError extends Error {
  constructor(
    public code: string,
    public status = 502,
    public retry = 0,
  ) {
    super(code)
  }
}
export async function connection(site: string, credentials: Credentials, request = fetch) {
  if (!sites.has(site)) throw Error('Unknown site')
  const signal = AbortSignal.timeout(25000)
  const tenant = await request('https://' + site + '.atlassian.net/_edge/tenant_info', {
    redirect: 'error',
    signal,
  })
  if (!tenant.ok) throw new JiraError('unavailable')
  const { cloudId } = (await tenant.json()) as { cloudId: string }
  if (!/^[a-f0-9-]{36}$/i.test(cloudId)) throw new JiraError('unavailable')
  const headers = {
    Authorization: 'Basic ' + Buffer.from(credentials.email + ':' + credentials.token).toString('base64'),
    'Content-Type': 'application/json',
  }
  return async (path: string, body?: unknown, method = body ? 'POST' : 'GET'): Promise<any> => {
    const response = await request('https://api.atlassian.com/ex/jira/' + cloudId + '/rest/api/3/' + path, {
      method,
      headers,
      redirect: 'error',
      signal,
      ...(body ? { body: JSON.stringify(body) } : {}),
    })
    if (!response.ok) {
      const code: Record<number, string> = {
        400: 'field',
        401: 'token',
        403: 'permission',
        404: 'gone',
        422: 'field',
        429: 'limited',
      }
      const after = response.headers.get('retry-after')
      throw new JiraError(
        code[response.status] ?? 'unavailable',
        code[response.status] ? response.status : 502,
        response.status === 429
          ? Math.max(1, Number(after) || Math.ceil((Date.parse(after ?? '') - Date.now()) / 1000) || 60)
          : 0,
      )
    }
    return response.status === 204 ? null : response.json()
  }
}
export type Call = Awaited<ReturnType<typeof connection>>
export function category(status: any) {
  const value = status?.statusCategory?.key
  return value === 'done' || value === 'indeterminate' ? (value as string) : 'new'
}
export function ticket(site: string, issue: any) {
  const f = issue.fields,
    p = f?.project
  if (
    !issue.id ||
    !issue.key ||
    !f?.summary ||
    !p?.id ||
    !p.key ||
    !p.name ||
    (sites.get(site) && p.key !== sites.get(site))
  )
    throw new JiraError('gone', 404)
  return {
    site,
    id: String(issue.id),
    key: issue.key,
    title: f.summary,
    project: { id: p.id, key: p.key, name: p.name },
    type: f.issuetype?.name,
    status: f.status?.name,
    statusId: f.status?.id,
    category: category(f.status),
    priority: f.priority?.name,
    due: f.duedate,
    updated: f.updated,
    finished: category(f.status) === 'done' ? (f.statuscategorychangedate ?? f.resolutiondate) : null,
  }
}
export async function readJira(
  site: string,
  credentials: Credentials,
  request = fetch,
  reconcile: string[] = [],
): Promise<{ tickets: Ticket[]; projects: Project[] }> {
  // Keep ownership of each reconciled ID with the search that requested it.
  if (reconcile.length > 50) {
    const first = await readJira(site, credentials, request, reconcile.slice(0, 50))
    const byId = new Map(first.tickets.map((t) => [t.id, t]))
    const byProject = new Map(first.projects.map((p) => [p.id, p]))
    for (let offset = 50; offset < reconcile.length; offset += 50) {
      const batch = reconcile.slice(offset, offset + 50)
      const next = await readJira(site, credentials, request, batch)
      for (const id of batch) byId.delete(id)
      for (const t of next.tickets)
        if (batch.includes(t.id)) {
          byId.set(t.id, t)
          byProject.set(t.project.id, t.project)
        }
    }
    return { tickets: [...byId.values()], projects: [...byProject.values()] }
  }
  const get = await connection(site, credentials, request)
  const key = sites.get(site)
  const projects = new Map<string, Project>(),
    tickets = new Map<string, Ticket>()
  if (key) {
    const p = await get('project/' + key)
    if (!p.id || !p.name || p.key !== key) throw Error('Unexpected project')
    projects.set(p.id, { id: p.id, key, name: p.name })
  }
  const params = new URLSearchParams({
    jql:
      'assignee = currentUser() AND (statusCategory != Done OR statusCategoryChangedDate >= -14d)' +
      (key ? ' AND project = ' + key : '') +
      ' ORDER BY key ASC',
    fields: 'summary,project,issuetype,status,priority,duedate,updated,statuscategorychangedate,resolutiondate',
    maxResults: '100',
  })
  for (const id of reconcile) params.append('reconcileIssues', id)
  const seen = new Set<string>()
  while (true) {
    const page = await get('search/jql?' + params)
    for (const issue of page.issues) {
      const t = ticket(site, issue)
      projects.set(t.project.id, t.project)
      tickets.set(t.id, t)
    }
    if (page.isLast === true) break
    if (!page.nextPageToken || seen.has(page.nextPageToken)) throw Error('Incomplete search')
    seen.add(page.nextPageToken)
    params.set('nextPageToken', page.nextPageToken)
  }
  return { projects: [...projects.values()], tickets: [...tickets.values()] }
}
export function plain(node: any): string {
  if (typeof node === 'string') return node
  if (node?.type === 'hardBreak') return '\n'
  if (node?.type === 'mention') return node.attrs?.text ?? '@user'
  const link = node?.marks?.find((m: any) => m.type === 'link')?.attrs?.href
  if (node?.text) return node.text + (link && link !== node.text ? ' (' + link + ')' : '')
  const children: string[] = node?.content?.map(plain) ?? []
  if (node?.type === 'bulletList' || node?.type === 'orderedList')
    return children.map((s, i) => (node.type === 'bulletList' ? '• ' : i + 1 + '. ') + s).join('\n')
  return children.join(['doc', 'listItem', 'blockquote'].includes(node?.type) ? '\n' : '')
}
export async function moves(get: Call, key: string) {
  const { transitions } = await get('issue/' + key + '/transitions?expand=transitions.fields')
  return transitions.map((m: any) => ({
    id: m.id,
    status: m.to.name,
    statusId: m.to.id,
    category: category(m.to),
    fields: Object.entries(m.fields ?? {})
      .filter(([, v]: any) => v.required)
      .map(([id, v]: any) => ({ id, name: v.name, options: options(v) })),
  }))
}
export function options(v: any) {
  return (v.allowedValues ?? [])
    .filter((o: any) => o.id)
    .map((o: any) => ({ id: String(o.id), name: o.name ?? o.value }))
}
export async function details(get: Call, site: string, key: string, write: boolean) {
  const issue = await get('issue/' + key)
  if (write) {
    const account = (await get('myself')).accountId
    if (!account || issue.fields.assignee?.accountId !== account) throw new JiraError('gone', 404)
  }
  const page = await get('issue/' + key + '/comment?orderBy=-created&maxResults=20')
  return {
    ...ticket(site, issue),
    description: plain(issue.fields.description),
    comments: page.comments.map((c: any) => ({
      id: c.id,
      author: c.author?.displayName,
      created: c.created,
      text: plain(c.body),
    })),
    older: page.total > 20,
    moves: write ? await moves(get, key) : [],
  }
}
