export function requiresDeposit(registration) {
  return registration.registrationType === 'PARTICIPANT'
    || registration.role === 'kandydat_na_animatora'
    || registration.subrole === 'kandydat_na_animatora'
}

export function defaultAcceptanceEmail(action, registration) {
  return action === 'ACCEPT'
    && registration.status === 'WAITLIST'
    && requiresDeposit(registration)
    ? 'DEPOSIT_PAID'
    : 'DEPOSIT_REQUIRED'
}

export function usesNoDepositWaitlistVariant(action, registration) {
  return action === 'WAITLIST'
    && registration.status === 'ACCEPTED'
    && requiresDeposit(registration)
}

export function notificationVariantFor({ action, registration, acceptedAfterDeposit }) {
  if (usesNoDepositWaitlistVariant(action, registration)) {
    return 'WAITLIST_NO_DEPOSIT'
  }
  if (acceptedAfterDeposit) return 'ACCEPTED_AFTER_DEPOSIT'
  return undefined
}

export function waitlistNotificationSummary(action, registration) {
  if (action !== 'WAITLIST') return undefined
  return usesNoDepositWaitlistVariant(action, registration)
    ? 'Wariant wiadomości: lista rezerwowa — brak wpłaty zaliczki.'
    : 'Wariant wiadomości: lista rezerwowa — brak miejsc.'
}
