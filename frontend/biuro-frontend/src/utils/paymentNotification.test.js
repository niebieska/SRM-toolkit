import test from 'node:test'
import assert from 'node:assert/strict'
import { shouldShowDepositNotification } from './paymentNotification.js'

test('shows deposit notification only for a newly added deposit', () => {
  assert.equal(shouldShowDepositNotification('add-payment', 'Zaliczka'), true)
  assert.equal(shouldShowDepositNotification('add-payment', 'Dopłata'), false)
  assert.equal(shouldShowDepositNotification('add-payment', 'Wpłata całej kwoty'), false)
  assert.equal(shouldShowDepositNotification('edit-payment', 'Zaliczka'), false)
  assert.equal(shouldShowDepositNotification('add-refund', 'Zaliczka'), false)
})
