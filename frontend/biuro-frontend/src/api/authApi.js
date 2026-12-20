import { request } from './http.js'
export const loginRequest = (username, password) => request('/api/auth/login', {
  method: 'POST', payload: { username, password }, session: false,
})
export const setupMfaRequest = challengeToken => request('/api/auth/mfa/setup', {
  method: 'POST', payload: { challengeToken }, session: false,
})
export const verifyMfaRequest = (challengeToken, code) => request('/api/auth/mfa/verify', {
  method: 'POST', payload: { challengeToken, code }, session: false,
})
export const recoverMfaRequest = (challengeToken, recoveryCode) => request('/api/auth/mfa/recover', {
  method: 'POST', payload: { challengeToken, recoveryCode }, session: false,
})
export const fetchProfile = token => request('/api/auth/me', { token })
export const acceptPrivacyPolicy = token => request('/api/auth/privacy-policy/accept', { token, method: 'POST' })
export const changePassword = (token, currentPassword, newPassword) => request('/api/auth/password', {
  token, method: 'POST', payload: { currentPassword, newPassword },
})
export const logoutRequest = token => request('/api/auth/logout', { token, method: 'POST', session: false })
