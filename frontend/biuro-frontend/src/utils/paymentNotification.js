export function resolvePaymentLabel(paymentForm) {
  return paymentForm?.label === 'CUSTOM'
    ? (paymentForm.customLabel || '').trim()
    : paymentForm?.label || ''
}

export function shouldShowDepositNotification(formMode, paymentLabel) {
  return formMode === 'add-payment' && paymentLabel === 'Zaliczka'
}
