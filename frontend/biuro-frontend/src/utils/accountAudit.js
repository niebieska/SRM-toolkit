import { roleLabels } from './accountAccess.js'
const auditDate = new Intl.DateTimeFormat('pl-PL', { timeZone: 'Europe/Warsaw', day: 'numeric', month: 'long', year: 'numeric', hour: '2-digit', minute: '2-digit' })
export const eventLabels = { BOOTSTRAP_ADMIN: 'Utworzenie pierwszego administratora', ACCOUNT_CREATED: 'Utworzenie konta',
  ACCOUNT_UPDATED: 'Zmiana konta', PASSWORD_RESET: 'Reset hasła', PASSWORD_CHANGED: 'Zmiana hasła',
  LOGIN_SUCCEEDED: 'Logowanie', LOGIN_FAILED: 'Nieudane logowanie', LOGOUT: 'Wylogowanie',
  MFA_SETTING_CHANGED: 'Zmiana ustawienia MFA', MFA_ENROLLED: 'Skonfigurowanie MFA',
  MFA_SUCCEEDED: 'Potwierdzenie MFA', MFA_FAILED: 'Nieudane potwierdzenie MFA', MFA_PUK_USED: 'Użycie kodu odzyskiwania',
  MFA_ENROLLMENT_STARTED: 'Rozpoczęcie konfiguracji MFA', MFA_ENROLLMENT_RESET: 'Reset MFA',
  MFA_DEVICE_TRUSTED: 'Zaufanie przeglądarki', MFA_TRUST_REVOKED: 'Unieważnienie zaufanych przeglądarek',
  PRIVACY_POLICY_ACCEPTED: 'Potwierdzenie zasad ochrony danych osobowych' }
export function formatAuditDate(value) {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '' : auditDate.format(date)
}
export function auditActor(entry) {
  if (entry.event === 'PRIVACY_POLICY_ACCEPTED' && entry.details?.actorDisplayName) {
    return `${entry.details.actorDisplayName} (${entry.actorUsername || 'bez loginu'})`
  }
  if (entry.actorUsername) return entry.actorUsername
  return ({
    MFA_DEVICE_TRUSTED: 'Przy logowaniu', MFA_ENROLLED: 'Podczas konfiguracji',
    MFA_SUCCEEDED: 'Przy logowaniu', MFA_FAILED: 'Przy próbie logowania',
    MFA_ENROLLMENT_STARTED: 'Podczas konfiguracji', MFA_PUK_USED: 'Przy odzyskiwaniu dostępu',
    LOGIN_SUCCEEDED: 'Użytkownik', LOGIN_FAILED: 'Próba logowania',
  })[entry.event] || 'System'
}
export function auditChanges(entry) {
  const before = entry.details?.before, after = entry.details?.after
  if (!before || !after) {
    const details = entry.details || {}
    if (entry.event === 'PRIVACY_POLICY_ACCEPTED') return 'Użytkownik potwierdził zapoznanie się z Polityką prywatności oraz zobowiązał się do zachowania poufności danych uczestników, bezpiecznego korzystania z danych wyeksportowanych i niezwłocznego zgłaszania naruszeń ochrony danych.'
    if (entry.event === 'MFA_SETTING_CHANGED') return details.enabled ? 'MFA włączone' : 'MFA wyłączone'
    if (entry.event === 'MFA_DEVICE_TRUSTED') {
      const browserLabel = details.browser?.replace(/^Chrome(?= ·|$)/, 'Chromium')
      const browser = browserLabel ? `Przeglądarka: ${browserLabel}. ` : ''
      const expiresAt = formatAuditDate(details.expiresAt)
      return `${browser}Pominięcie kodu MFA ${expiresAt ? `do ${expiresAt}` : 'przez 7 dni'}.`
    }
    if (entry.event === 'MFA_TRUST_REVOKED') {
      const count = Number(details.count || 0)
      const devices = count === 1 ? 'przeglądarce' : 'przeglądarkach'
      const reason = ({ MFA_SETTING_CHANGED: 'po zmianie ustawienia MFA', PASSWORD_CHANGED: 'po zmianie hasła', PUK: 'po użyciu kodu odzyskiwania', ADMIN_RESET: 'po resecie MFA' })[details.reason]
      return `Unieważniono zaufanie w ${count} ${devices}${reason ? ` ${reason}` : ''}.`
    }
    if (entry.event === 'MFA_ENROLLMENT_RESET') return details.reason === 'PUK' ? 'Authenticator unieważniony po użyciu kodu odzyskiwania.' : 'Wymagane ponowne skonfigurowanie authenticatora.'
    if (entry.event === 'MFA_FAILED' && details.method === 'PUK') return 'Nieudana próba użycia kodu odzyskiwania'
    return ''
  }
  const changes = []
  if (before.displayName !== after.displayName) changes.push(`Nazwa: ${before.displayName} → ${after.displayName}`)
  if (before.active !== after.active) changes.push(after.active ? 'Konto włączone' : 'Konto wyłączone')
  if (before.mfaEnabled !== after.mfaEnabled) changes.push(after.mfaEnabled ? 'MFA włączone' : 'MFA wyłączone')
  if (before.mfaEnrolled !== after.mfaEnrolled && after.mfaEnrolled) changes.push('Authenticator skonfigurowany')
  const roles = values => [...(values || [])].sort().map(role => roleLabels[role] || role).join(', ') || 'brak'
  const codes = values => [...(values || [])].sort().join(', ') || 'brak'
  if (roles(before.roles) !== roles(after.roles)) changes.push(`Role: ${roles(before.roles)} → ${roles(after.roles)}`)
  if (codes(before.turnusCodes) !== codes(after.turnusCodes)) changes.push(`Turnusy: ${codes(before.turnusCodes)} → ${codes(after.turnusCodes)}`)
  return changes.join('; ') || 'Zapis bez zmiany uprawnień i danych.'
}
