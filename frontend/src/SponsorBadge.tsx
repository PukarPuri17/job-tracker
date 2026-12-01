import type { SponsorInfo } from './api'

const money = (n: number) => `$${Math.round(n / 1000)}k`

/** One-line H-1B sponsorship summary shown on each application card. */
export function SponsorBadge({ sponsor }: { sponsor: SponsorInfo | null }) {
  if (!sponsor) return null

  if (sponsor.matchType === 'NONE' || sponsor.totalFilings === null) {
    return (
      <p className="sponsor sponsor-none" title="No certified H-1B filings found for this name in this quarter. It may still sponsor.">
        No H-1B filings found ({sponsor.dataPeriod})
      </p>
    )
  }

  const entry = sponsor.entryTechFilings ?? 0
  const similar = sponsor.matchType === 'SIMILAR'
  return (
    <p className={`sponsor ${entry > 0 ? 'sponsor-yes' : 'sponsor-some'}`}
      title={`${sponsor.employerName}: ${sponsor.totalFilings} certified H-1B filings in ${sponsor.dataPeriod}`}>
      {similar && <>Closest match {sponsor.employerName}: </>}
      Sponsors H-1B · {sponsor.totalFilings} filings
      {entry > 0
        ? <> · {entry} entry-level tech{sponsor.medianEntryWage ? ` (median ${money(sponsor.medianEntryWage)})` : ''}</>
        : <> · none entry-level tech</>}
    </p>
  )
}
