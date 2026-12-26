export function Mark({ size = 22 }: { size?: number }) {
  return (
    <svg
      aria-hidden="true"
      width={size}
      height={size}
      viewBox="0 0 36 36"
      fill="none"
      strokeWidth="2.6"
      strokeLinecap="round"
      style={{ flex: 'none' }}
    >
      <path d="M19.0 12.7L18.0 4.2" stroke="color-mix(in srgb,var(--ac) 73%,var(--personal))" />
      <path d="M21.5 13.9L25.6 5.3" stroke="color-mix(in srgb,var(--ac) 92%,var(--personal))" />
      <path d="M23.1 16.2L32.6 10.2" stroke="color-mix(in srgb,var(--ac) 100%,var(--personal))" />
      <path d="M23.3 19.0L34.1 18.5" stroke="color-mix(in srgb,var(--ac) 95%,var(--personal))" />
      <path d="M22.1 21.5L30.0 25.0" stroke="color-mix(in srgb,var(--ac) 77%,var(--personal))" />
      <path d="M19.8 23.1L24.7 29.4" stroke="color-mix(in srgb,var(--ac) 53%,var(--personal))" />
      <path d="M17.0 23.3L18.0 31.7" stroke="color-mix(in srgb,var(--ac) 27%,var(--personal))" />
      <path d="M14.5 22.1L11.8 29.1" stroke="color-mix(in srgb,var(--ac) 8%,var(--personal))" />
      <path d="M12.9 19.8L8.8 23.9" stroke="color-mix(in srgb,var(--ac) 0%,var(--personal))" />
      <path d="M12.7 17.0L6.6 18.4" stroke="color-mix(in srgb,var(--ac) 5%,var(--personal))" />
      <path d="M13.9 14.5L6.3 11.2" stroke="color-mix(in srgb,var(--ac) 23%,var(--personal))" />
      <path d="M16.2 12.9L11.0 5.6" stroke="color-mix(in srgb,var(--ac) 47%,var(--personal))" />
    </svg>
  )
}
