export function requiresDeposit(registration) {
  return registration.registrationType === 'PARTICIPANT'
    || registration.role === 'kandydat_na_animatora'
    || registration.subrole === 'kandydat_na_animatora'
}

export function defaultWaitlistReason(action, registration) {
  return action === 'WAITLIST'
    && registration.status === 'ACCEPTED'
    && requiresDeposit(registration)
    ? 'NO_DEPOSIT'
    : 'CAPACITY'
}

export function notificationVariantFor({ action, depositRequired, waitlistReason, acceptedAfterDeposit }) {
  if (action === 'WAITLIST' && depositRequired && waitlistReason === 'NO_DEPOSIT') {
    return 'WAITLIST_NO_DEPOSIT'
  }
  if (acceptedAfterDeposit) return 'ACCEPTED_AFTER_DEPOSIT'
  return undefined
}
