import { paymentBalance, paymentTotal } from './demoPayments.js'

const polishCollator = new Intl.Collator('pl-PL', { sensitivity: 'base', numeric: true })

export function filterTurnusesToActive(turnuses = []) {
  return turnuses.filter(turnus => turnus.active === true)
}

export function filterPaymentRowsForActiveTurnuses(rows = [], turnuses = []) {
  const activeCodes = new Set(filterTurnusesToActive(turnuses).map(turnus => turnus.turnusCode))
  return rows.filter(row => activeCodes.has(row.turnusCode))
}

export function normalizeActiveTurnusFilter(code, turnuses = []) {
  if (!code) return ''
  return filterTurnusesToActive(turnuses).some(turnus => turnus.turnusCode === code) ? code : ''
}

export function sortPaymentRegistrations(registrations = [], sortKey = null, direction = 'asc', statusLabel = null) {
  return registrations.slice().sort((left, right) => {
    if (!sortKey) return compareByName(left, right)

    const leftValue = sortValue(left, sortKey, statusLabel)
    const rightValue = sortValue(right, sortKey, statusLabel)
    const leftMissing = leftValue == null || leftValue === ''
    const rightMissing = rightValue == null || rightValue === ''
    if (leftMissing !== rightMissing) return leftMissing ? 1 : -1

    const comparison = compareValues(leftValue, rightValue)
    if (comparison) return direction === 'desc' ? -comparison : comparison
    return compareByName(left, right)
  })
}

function sortValue(registration, key, statusLabel) {
  switch (key) {
    case 'registrationCode': return registration.registrationCode || ''
    case 'registrationType': return registration.registrationType === 'PARTICIPANT' ? 'Uczestnik' : 'Kadra'
    case 'turnusCode': return registration.turnusCode || ''
    case 'name': return [registration.lastName || '', registration.firstName || '']
    case 'discount': return Math.round(Number(registration.discount || 0) * 100)
    case 'paid': return Math.round(paymentTotal(registration) * 100)
    case 'balance': return registration.status === 'ACCEPTED' ? Math.round(paymentBalance(registration) * 100) : null
    case 'status': return statusLabel ? statusLabel(registration) || '' : registration.status || ''
    default: return ''
  }
}

function compareByName(left, right) {
  return polishCollator.compare(left.lastName || '', right.lastName || '')
    || polishCollator.compare(left.firstName || '', right.firstName || '')
    || polishCollator.compare(left.registrationCode || '', right.registrationCode || '')
}

function compareValues(left, right) {
  if (Array.isArray(left) || Array.isArray(right)) {
    const leftParts = Array.isArray(left) ? left : [left]
    const rightParts = Array.isArray(right) ? right : [right]
    for (let index = 0; index < Math.max(leftParts.length, rightParts.length); index++) {
      const comparison = compareValues(leftParts[index] ?? '', rightParts[index] ?? '')
      if (comparison) return comparison
    }
    return 0
  }
  if (typeof left === 'number' && typeof right === 'number') return left - right
  return polishCollator.compare(String(left ?? ''), String(right ?? ''))
}
