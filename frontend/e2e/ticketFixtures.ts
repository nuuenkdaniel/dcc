import sample from './jira-sample.json' with { type: 'json' }

export const sites = ['issretail', 'workitsbu', 'meet-pebble']
export const projects = ['ISS', 'KAN', 'PEB'].map((key, i) => ({ key, id: String(i + 1), name: key }))
const day = (s?: string) =>
  s ? new Date(s + ' ' + (s.startsWith('Jan') ? '2027' : '2026') + ' 12:00 UTC').toISOString().slice(0, 10) : ''
export const moves = ['To do', 'In progress', 'Code review', 'Done'].map((status, i) => ({
  id: String(i + 1),
  statusId: String(i + 1),
  status,
  category: ['new', 'indeterminate', 'indeterminate', 'done'][i],
  fields:
    i === 3
      ? [
          {
            id: 'resolution',
            options: ['Done', 'Won’t do', 'Duplicate', 'Cannot reproduce'].map((name) => ({ id: name, name })),
          },
        ]
      : [],
}))
export const sampleTickets = () =>
  sample.map((v, i) => {
    const n = projects.findIndex((p) => p.key === v.p)
    const status = moves.find((m) => m.status === v.s) ?? moves[0]
    return {
      site: sites[n],
      project: projects[n],
      id: String(i + 1),
      key: v.k,
      title: v.t,
      type: v.type,
      priority: v.pr,
      due: day(v.due),
      finished: day(v.fin),
      updated: v.upd === '2 h ago' ? '2026-12-26T10:00:00Z' : day(v.upd === 'Yesterday' ? 'Dec 25' : v.upd),
      description: v.d,
      status: v.s,
      statusId: status.statusId,
      category: status.category,
      moves: moves.filter((m) => m !== status),
      comments:
        v.k === 'ISS-214'
          ? [
              {
                id: '1',
                author: 'Sam Ortiz',
                created: day('Dec 25'),
                text: 'Finance confirmed: always use the saved tax.',
              },
              { id: '2', author: 'You', created: day('Dec 23'), text: 'Reproduced with a two-item refund.' },
            ]
          : [],
    }
  })
