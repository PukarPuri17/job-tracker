import type { Match } from './api'

const LABELS = { STRONG: 'Strong match', PARTIAL: 'Partial match', WEAK: 'Weak match' } as const

/** How well the saved resume fits this posting, and which skills it asks for that the resume does not show. */
export function MatchBadge({ match }: { match: Match | null }) {
  if (!match) return null
  return (
    <p className={`match match-${match.fit.toLowerCase()}`}
      title={`Score ${match.score}: meaning similarity blended with skills coverage. A guide, not a verdict.`}>
      <strong>{LABELS[match.fit]}</strong>
      {match.missingSkills.length > 0 && <> · missing: {match.missingSkills.join(', ')}</>}
    </p>
  )
}
