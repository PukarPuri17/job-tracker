import type { SponsorInfo } from './api'

const money = (n: number) => `$${Math.round(n / 1000)}k`

const hasFilings = (s: SponsorInfo | null) => !!s && s.matchType !== 'NONE' && s.totalFilings !== null

/** A quiet tag on the card; the full numbers live in the detail panel. */
export function SponsorTag({ sponsor }: { sponsor: SponsorInfo | null }) {
  if (!hasFilings(sponsor)) return null
  return <span className="tag">H-1B sponsor</span>
}

/** Full H-1B sponsorship summary (U.S. Department of Labor data), shown in the detail panel. */
export function SponsorBadge({ sponsor }: { sponsor: SponsorInfo | null }) {
  if (!sponsor) return null

  if (!hasFilings(sponsor)) {
    return <p className="sponsor">No H-1B filings found ({sponsor.dataPeriod})</p>
  }

  const entry = sponsor.entryTechFilings ?? 0
  return (
    <p className="sponsor">
      {sponsor.matchType === 'SIMILAR' && <>Closest match {sponsor.employerName}: </>}
      Sponsors H-1B · {sponsor.totalFilings} filings
      {entry > 0
        ? <> · {entry} entry-level tech{sponsor.medianEntryWage ? ` (median ${money(sponsor.medianEntryWage)})` : ''}</>
        : <> · none entry-level tech</>}
    </p>
  )
}
