import type { Match } from './api'

const FIT_LABELS = { STRONG: 'Strong match', PARTIAL: 'Partial match', WEAK: 'Weak match' } as const

/** How well the saved resume fits this posting, and which skills it asks for that the resume does not show. */
export function MatchBadge({ match }: { match: Match | null }) {
  if (!match) return null
  return (
    <p className="match">
      <span className={`fit fit-${match.fit.toLowerCase()}`}>{FIT_LABELS[match.fit]}</span>
      {match.missingSkills.length > 0 && <span className="missing">missing: {match.missingSkills.join(', ')}</span>}
    </p>
  )
}
