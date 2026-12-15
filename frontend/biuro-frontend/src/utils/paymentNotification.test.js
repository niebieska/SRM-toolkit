import test from 'node:test'
import assert from 'node:assert/strict'
import { resolvePaymentLabel, shouldShowDepositNotification } from './paymentNotification.js'

test('shows deposit notification only for a newly added deposit', () => {
  assert.equal(shouldShowDepositNotification('add-payment', 'Zaliczka'), true)
  assert.equal(shouldShowDepositNotification('add-payment', 'Dopłata'), false)
  assert.equal(shouldShowDepositNotification('add-payment', 'Wpłata całej kwoty'), false)
  assert.equal(shouldShowDepositNotification('edit-payment', 'Zaliczka'), false)
  assert.equal(shouldShowDepositNotification('add-refund', 'Zaliczka'), false)
})

test('resolves and trims a custom payment label before checking for deposit notice', () => {
  const paymentLabel = resolvePaymentLabel({ label: 'CUSTOM', customLabel: '  Zaliczka  ' })

  assert.equal(paymentLabel, 'Zaliczka')
  assert.equal(shouldShowDepositNotification('add-payment', paymentLabel), true)
  assert.equal(shouldShowDepositNotification('add-payment', resolvePaymentLabel({
    label: 'CUSTOM', customLabel: '  Wpłata dodatkowa  ',
  })), false)
})

test('resolves predefined and blank custom payment labels consistently', () => {
  assert.equal(resolvePaymentLabel({ label: 'Zaliczka', customLabel: 'ignored' }), 'Zaliczka')
  assert.equal(resolvePaymentLabel({ label: 'CUSTOM', customLabel: '   ' }), '')
})
