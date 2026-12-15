export function shouldShowDepositNotification(formMode, paymentLabel) {
  return formMode === 'add-payment' && paymentLabel === 'Zaliczka'
}
