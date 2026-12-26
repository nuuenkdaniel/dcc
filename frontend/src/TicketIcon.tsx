export function Icon({ name, size = 18 }: { name: string; size?: number }) {
  return (
    <i
      aria-hidden
      style={{
        width: size,
        height: size,
        display: 'inline-block',
        flexShrink: 0,
        background: 'currentColor',
        mask: 'url(/jira-assets/' + name + '.svg) center/contain no-repeat',
      }}
    />
  )
}
