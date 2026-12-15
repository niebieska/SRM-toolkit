import test from 'node:test'
import assert from 'node:assert/strict'
import {
  filterPaymentRowsForActiveTurnuses,
  filterTurnusesToActive,
  normalizeActiveTurnusFilter,
  sortPaymentRegistrations,
} from './paymentRegisterView.js'

const activeTurnuses = [
  { turnusCode: 'ZIMA27T1', active: true },
  { turnusCode: 'LATO27T1', active: false },
  { turnusCode: 'ZIMA27T2', active: true },
]

function registration(overrides = {}) {
  return {
    registrationCode: 'REG-P-ZIMA27T1-1',
    registrationType: 'PARTICIPANT',
    turnusCode: 'ZIMA27T1',
    firstName: 'Anna',
    lastName: 'Kowalska',
    status: 'ACCEPTED',
    discount: 0,
    fee: 1000,
    payments: [],
    ...overrides,
  }
}

test('only active turnuses and their payment rows are exposed to the register', () => {
  const rows = [
    registration({ registrationCode: 'ACTIVE-1', turnusCode: 'ZIMA27T1' }),
    registration({ registrationCode: 'INACTIVE-1', turnusCode: 'LATO27T1' }),
    registration({ registrationCode: 'UNKNOWN-1', turnusCode: 'UNKNOWN' }),
  ]

  assert.deepEqual(filterTurnusesToActive(activeTurnuses).map(item => item.turnusCode), ['ZIMA27T1', 'ZIMA27T2'])
  assert.deepEqual(filterPaymentRowsForActiveTurnuses(rows, activeTurnuses).map(item => item.registrationCode), ['ACTIVE-1'])
})

test('an active turnus filter is preserved; inactive or unknown deep links are cleared', () => {
  assert.equal(normalizeActiveTurnusFilter('', activeTurnuses), '')
  assert.equal(normalizeActiveTurnusFilter('ZIMA27T1', activeTurnuses), 'ZIMA27T1')
  assert.equal(normalizeActiveTurnusFilter('LATO27T1', activeTurnuses), '')
  assert.equal(normalizeActiveTurnusFilter('UNKNOWN', activeTurnuses), '')
})

test('default payment order is Polish surname, first name, then registration code and does not mutate input', () => {
  const rows = [
    registration({ registrationCode: 'REG-3', firstName: 'Anna', lastName: 'Żak' }),
    registration({ registrationCode: 'REG-2', firstName: 'Zofia', lastName: 'Nowak' }),
    registration({ registrationCode: 'REG-1', firstName: 'Anna', lastName: 'Nowak' }),
  ]

  assert.deepEqual(sortPaymentRegistrations(rows).map(item => item.registrationCode), ['REG-1', 'REG-2', 'REG-3'])
  assert.equal(rows[0].registrationCode, 'REG-3')
})

test('text columns sort ascending on first selection and descending on the next', () => {
  const rows = [
    registration({ registrationCode: 'REG-10', turnusCode: 'ZIMA27T10', lastName: 'Żak' }),
    registration({ registrationCode: 'REG-2', turnusCode: 'ZIMA27T2', lastName: 'Nowak' }),
  ]

  assert.deepEqual(sortPaymentRegistrations(rows, 'registrationCode').map(item => item.registrationCode), ['REG-2', 'REG-10'])
  assert.deepEqual(sortPaymentRegistrations(rows, 'turnusCode').map(item => item.turnusCode), ['ZIMA27T2', 'ZIMA27T10'])
  assert.deepEqual(sortPaymentRegistrations(rows, 'name', 'asc').map(item => item.lastName), ['Nowak', 'Żak'])
  assert.deepEqual(sortPaymentRegistrations(rows, 'name', 'desc').map(item => item.lastName), ['Żak', 'Nowak'])
})

test('type, discount, paid amount, balance and status use their displayed values and numeric order', () => {
  const rows = [
    registration({ registrationCode: 'PARTICIPANT', registrationType: 'PARTICIPANT', discount: 150, fee: 500, payments: [{ amount: 200 }] }),
    registration({ registrationCode: 'STAFF', registrationType: 'STAFF', discount: 50, fee: 1000, payments: [{ amount: 900 }] }),
  ]

  assert.deepEqual(sortPaymentRegistrations(rows, 'registrationType').map(item => item.registrationType), ['STAFF', 'PARTICIPANT'])
  assert.deepEqual(sortPaymentRegistrations(rows, 'discount').map(item => item.discount), [50, 150])
  assert.deepEqual(sortPaymentRegistrations(rows, 'paid').map(item => item.registrationCode), ['PARTICIPANT', 'STAFF'])
  assert.deepEqual(sortPaymentRegistrations(rows, 'balance').map(item => item.registrationCode), ['STAFF', 'PARTICIPANT'])
  assert.deepEqual(sortPaymentRegistrations(rows, 'status', 'asc', item => item.registrationCode === 'STAFF' ? 'Opłacono' : 'Do dopłaty')
    .map(item => item.registrationCode), ['PARTICIPANT', 'STAFF'])
})

test('missing balances stay after numeric balances in either direction', () => {
  const rows = [
    registration({ registrationCode: 'NO-BALANCE', status: 'REJECTED', fee: 500, payments: [{ amount: 100 }] }),
    registration({ registrationCode: 'WITH-BALANCE', status: 'ACCEPTED', fee: 500, payments: [{ amount: 100 }] }),
  ]

  assert.deepEqual(sortPaymentRegistrations(rows, 'balance', 'asc').map(item => item.registrationCode), ['WITH-BALANCE', 'NO-BALANCE'])
  assert.deepEqual(sortPaymentRegistrations(rows, 'balance', 'desc').map(item => item.registrationCode), ['WITH-BALANCE', 'NO-BALANCE'])
})
