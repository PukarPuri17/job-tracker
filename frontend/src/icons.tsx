import type { SVGProps } from 'react'

/** One stroke family (1.6px, round caps) so every icon reads as part of the same set. */
function Icon({ children, ...props }: SVGProps<SVGSVGElement>) {
  return (
    <svg width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.6"
      strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false" {...props}>
      {children}
    </svg>
  )
}

export const SearchIcon = () => <Icon><circle cx="7" cy="7" r="4.25" /><path d="m10.25 10.25 3 3" /></Icon>
export const PlusIcon = () => <Icon><path d="M8 3.5v9M3.5 8h9" /></Icon>
export const CloseIcon = () => <Icon><path d="m4 4 8 8M12 4l-8 8" /></Icon>
export const ChevronIcon = () => <Icon><path d="m6 4 4 4-4 4" /></Icon>
export const ExternalIcon = () => <Icon><path d="M9 3.5h3.5V7M12.5 3.5 7.5 8.5M11 9.5v3H3.5V5h3" /></Icon>
export const BackIcon = () => <Icon><path d="m10 4-4 4 4 4" /></Icon>

/** The app mark: four steps rising, the pipeline from saved to offer. */
export function Mark({ size = 22 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true" focusable="false" className="mark">
      <rect x="2" y="15" width="4" height="7" rx="1.2" fill="currentColor" opacity="0.35" />
      <rect x="7.5" y="11" width="4" height="11" rx="1.2" fill="currentColor" opacity="0.55" />
      <rect x="13" y="7" width="4" height="15" rx="1.2" fill="currentColor" opacity="0.75" />
      <rect x="18.5" y="2" width="4" height="20" rx="1.2" fill="currentColor" />
    </svg>
  )
}
