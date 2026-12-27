import type { Stay } from '../../types'

export const codeOf = (personId: number) => 'P' + String(personId).padStart(4, '0')
export const stayCode = (id: number) => 'S' + String(id).padStart(4, '0')
export const displayTime = (iso: string) => iso.slice(0, 16).replace('T', ' ')
export const today = () => new Date(Date.now() + 8 * 3600_000).toISOString().slice(0, 10)
export const documentPattern = /^SIM-[A-Za-z0-9-]{1,24}$/i
export const phonePattern = /^\d{6,15}$/

// The current visit wins even if an older admission was registered retroactively.
// Same-day stays must remain distinct, so compare the primary keys too.
export function newestFirst(a: Stay, b: Stay) {
  return Number(!!a.dischargedAt) - Number(!!b.dischargedAt) ||
    b.admittedAt.localeCompare(a.admittedAt) || b.id - a.id
}

export function latestVisits(stays: Stay[]) {
  const latest = new Map<number, Stay>()
  for (const visit of stays) {
    const prev = latest.get(visit.personId)
    if (!prev || newestFirst(visit, prev) < 0) latest.set(visit.personId, visit)
  }
  return Array.from(latest.values()).sort((a, b) =>
    (b.dischargedAt ?? b.admittedAt).localeCompare(a.dischargedAt ?? a.admittedAt) || b.id - a.id)
}

export interface Difference {
  item: string
  amount: number
  transferred: boolean
}
