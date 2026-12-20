import { test, beforeEach, afterEach } from 'node:test'
import assert from 'node:assert/strict'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '../stores/auth.js'
import { setupView, settle } from '../testSupport/vueSetup.js'
import { auditChanges } from './accountAudit.js'
const originalFetch = globalThis.fetch, originalStorage = globalThis.localStorage, originalWindow = globalThis.window
const originalQRCode = globalThis.__srmTestQRCode
const user = { username: 'root', displayName: 'Admin', passwordChangeRequired: false, roles: ['SYS_ADMIN'] }
const account = { id: 'A1', username: 'viewer', displayName: 'Viewer', active: true, passwordChangeRequired: false, version: 2, roles: ['VIEWER'], turnusCodes: ['T1'] }
const json = (body, status = 200) => new Response(JSON.stringify(body), { status })
let mounted
beforeEach(() => {
  globalThis.localStorage = { getItem: () => null, setItem() {}, removeItem() {} }
  globalThis.window = { addEventListener() {}, removeEventListener() {}, confirm: () => true }
  setActivePinia(createPinia()); useAuthStore().login({ token: 'admin-token', user: { ...user, roles: [...user.roles] } })
})
afterEach(() => { mounted?.unmount(); mounted = undefined; globalThis.fetch = originalFetch; globalThis.localStorage = originalStorage; globalThis.window = originalWindow; globalThis.__srmTestQRCode = originalQRCode })
const router = () => ({ replace: async () => {} })
function baseFetch(url) {
  if (url.endsWith('/turnus-options')) return json([{ turnusCode: 'T1', turnusName: 'Zima' }])
  if (url.includes('/audit')) return json([])
  return json([account])
}

test('account edit preserves assignments on conflict and reload explicitly discards edits', async () => {
  globalThis.fetch = async (url, options) => options.method === 'PATCH' ? json({ message: 'Odśwież konto.' }, 409) : baseFetch(url)
  mounted = await setupView('AccountsView', router()); await settle()
  const v = mounted.view
  await v.select(account); v.form.displayName = 'Changed'; v.form.turnusCodes = []
  await v.save()
  assert.equal(v.error, 'Odśwież konto.')
  assert.equal(v.form.displayName, 'Changed')
  assert.deepEqual(v.form.turnusCodes, [])
  assert.equal(v.form.version, 2)
  const reload = v.load(); await settle()
  assert.equal(v.prompt.kind, 'reload')
  v.decide(false); await reload
  assert.equal(v.form.displayName, 'Changed')
  const discard = v.load(); await settle(); v.decide(true); await discard
  assert.equal(v.form.displayName, 'Viewer')
  assert.deepEqual(v.form.turnusCodes, ['T1'])
})

test('changing MFA on the current account ends the revoked session without refreshing its token', async () => {
  const ownAccount = { ...account, username: 'root', mfaEnabled: false }
  const navigation = []
  let profileRequests = 0
  globalThis.fetch = async (url, options = {}) => {
    if (options.method === 'PATCH') return json({ ...ownAccount, mfaEnabled: true, version: 3 })
    if (url.endsWith('/api/auth/me')) { profileRequests++; return json(user) }
    return url.includes('/audit') ? json([])
      : url.endsWith('/turnus-options') ? json([{ turnusCode: 'T1', turnusName: 'Zima' }])
        : json([ownAccount])
  }
  mounted = await setupView('AccountsView', { replace: async path => navigation.push(path) }); await settle()
  const v = mounted.view
  await v.select(ownAccount)
  v.form.mfaEnabled = true
  await v.save()

  const auth = useAuthStore()
  assert.equal(auth.token, null)
  assert.equal(auth.expired, true)
  assert.equal(profileRequests, 0, 'Do not call /me with the session revoked by the MFA change')
  assert.deepEqual(navigation, ['/login'])
})

test('account profile refresh ignores a response after the admin session changes', async () => {
  const auth = useAuthStore(), navigation = []
  let finish
  globalThis.fetch = async url => url.endsWith('/api/auth/me')
    ? new Promise(resolve => { finish = resolve })
    : baseFetch(url)
  mounted = await setupView('AccountsView', { replace: async path => navigation.push(path) }); await settle()
  const v = mounted.view
  const pending = v.refreshOwnProfile({ username: 'root', active: true, passwordChangeRequired: false })
  const currentUser = { username: 'viewer', displayName: 'Viewer', passwordChangeRequired: false, roles: ['VIEWER'] }
  auth.login({ token: 'admin-token', user: currentUser })
  finish(json(user))
  await pending
  assert.equal(auth.user.username, 'viewer')
  assert.deepEqual(auth.user.roles, ['VIEWER'])
  assert.deepEqual(navigation, [])
})

test('creation prevents duplicate submits, sends fixed roles and clears temporary password on success', async () => {
  let finish, writes = 0, payload
  globalThis.fetch = async (url, options) => {
    if (options.method === 'POST') { writes++; payload = JSON.parse(options.body); return new Promise(resolve => { finish = resolve }) }
    return baseFetch(url)
  }
  mounted = await setupView('AccountsView', router()); await settle()
  const v = mounted.view
  await v.select(null)
  v.form.username = 'new'; v.form.displayName = 'New'; v.form.roles = ['VIEWER']; v.form.turnusCodes = ['T1']
  v.password = v.confirmation = 'Temporary-password-123'
  const pending = v.save(); await settle(); await v.save()
  assert.equal(writes, 1)
  assert.deepEqual(payload.roles, ['VIEWER']); assert.deepEqual(payload.turnusCodes, ['T1'])
  finish(json({ ...account, id: 'A2', username: 'new', version: 0, passwordChangeRequired: true })); await pending
  assert.equal(v.password, ''); assert.equal(v.confirmation, '')
  assert.equal(v.selected, 'A2'); assert.equal(v.dirty, '')
})

test('password reset sends the displayed version, clears secrets and preserves settings on failure', async () => {
  let writes = 0, payload
  globalThis.fetch = async (url, options) => {
    if (url.endsWith('/password')) { writes++; payload = JSON.parse(options.body); return json({ ...account, version: 3, passwordChangeRequired: true }) }
    return baseFetch(url)
  }
  mounted = await setupView('AccountsView', router()); await settle()
  const v = mounted.view
  await v.select(account); v.form.displayName = 'Unsaved'
  v.resetPassword = v.resetConfirmation = 'Temporary-password-123'
  await v.reset(); assert.equal(writes, 0); assert.match(v.error, /Najpierw zapisz/)
  v.form.displayName = 'Viewer'; await v.reset()
  assert.equal(writes, 1); assert.equal(payload.version, 2)
  assert.equal(v.form.version, 3); assert.equal(v.resetPassword, '')
})

test('canceling password reset clears both fields and removes the unsaved-change block', async () => {
  globalThis.fetch = async url => baseFetch(url)
  mounted = await setupView('AccountsView', router()); await settle()
  const v = mounted.view
  await v.select({ ...account, mfaEnabled: true })
  v.togglePasswordReset()
  v.resetPassword = v.resetConfirmation = 'Temporary-password-123'
  assert.equal(Boolean(v.dirty), true)
  assert.equal(v.mfaResetDisabledReason, 'Zapisz lub odrzuć zmiany konta przed resetem MFA.')

  v.togglePasswordReset()

  assert.equal(v.resetOpen, false)
  assert.equal(v.resetPassword, '')
  assert.equal(v.resetConfirmation, '')
  assert.equal(Boolean(v.dirty), false)
  assert.equal(v.mfaResetDisabledReason, '')
  assert.equal(v.canLeave(), true)
})

test('mandatory password change checks confirmation and replaces session without replay', async () => {
  const auth = useAuthStore(), nav = [], replacement = { token: 'replacement', user: { ...user, passwordChangeRequired: false } }
  auth.user.passwordChangeRequired = true
  let calls = 0
  globalThis.fetch = async (url, options) => {
    calls++; assert.ok(url.endsWith('/api/auth/password'))
    assert.equal(JSON.parse(options.body).currentPassword, 'current-password')
    return json(replacement)
  }
  mounted = await setupView('PasswordView', { replace: async path => nav.push(path) })
  const v = mounted.view
  v.current = 'current-password'; v.password = 'New-password-123'; v.confirmation = 'mismatch'
  await v.submit(); assert.equal(calls, 0); assert.match(v.error, /takie same/)
  v.confirmation = v.password; await v.submit()
  assert.equal(calls, 1); assert.equal(auth.token, 'replacement')
  assert.equal(v.current, ''); assert.deepEqual(nav, ['/konta'])
})

test('account audit renders allowlisted changes as Polish text', () => {
  assert.match(auditChanges({ details: { before: account, after: { ...account, active: false, roles: ['OPERATOR'], turnusCodes: [] } } }), /Konto wyłączone/)
  assert.match(auditChanges({ details: { before: account, after: { ...account, roles: ['OPERATOR'] } } }), /Operator/)
  assert.equal(auditChanges({ details: { password: 'never display raw details' } }), '')
})

test('MFA enrollment renders a QR code from the server-provided setup URI', async () => {
  let generatedUri, generatedOptions
  globalThis.__srmTestQRCode = {
    toDataURL: async (uri, options) => {
      generatedUri = uri; generatedOptions = options
      return 'data:image/png;base64,qr-test'
    },
  }
  globalThis.fetch = async url => url.endsWith('/login')
    ? json({ challengeToken: 'challenge-1', enrollmentRequired: true })
    : json({ secret: 'JBSWY3DPEHPK3PXP', otpauthUri: 'otpauth://totp/SRM%20Biuro:test?secret=JBSWY3DPEHPK3PXP' })
  mounted = await setupView('SignInForm', router())
  mounted.view.username = 'operator'; mounted.view.password = 'temporary-password'
  await mounted.view.submit(); await settle()

  assert.equal(generatedUri, 'otpauth://totp/SRM%20Biuro:test?secret=JBSWY3DPEHPK3PXP')
  assert.equal(generatedOptions.width, 240)
  assert.equal(mounted.view.setupQr, 'data:image/png;base64,qr-test')
  assert.equal(mounted.view.setupQrError, false)
})

test('canceling while MFA setup is loading ignores the stale setup response', async () => {
  let finishSetup
  globalThis.fetch = async url => url.endsWith('/login')
    ? json({ challengeToken: 'challenge-1', enrollmentRequired: true })
    : new Promise(resolve => { finishSetup = resolve })
  mounted = await setupView('SignInForm', router())
  const v = mounted.view
  v.username = 'operator'; v.password = 'temporary-password'
  const pending = v.submit(); await settle()
  assert.equal(v.challengeToken, 'challenge-1')
  v.cancelMfa()
  finishSetup(json({ secret: 'JBSWY3DPEHPK3PXP', otpauthUri: 'otpauth://totp/test' }))
  await pending; await settle()
  assert.equal(v.challengeToken, '')
  assert.equal(v.setupSecret, '')
  assert.equal(v.loading, false)
})

test('MFA cancel does not race a verification request already in flight', async () => {
  let finishVerify
  globalThis.fetch = async url => url.endsWith('/login')
    ? json({ challengeToken: 'challenge-1', enrollmentRequired: false })
    : new Promise(resolve => { finishVerify = resolve })
  mounted = await setupView('SignInForm', router())
  const v = mounted.view
  v.username = 'operator'; v.password = 'password'
  await v.submit(); v.code = '123456'
  const pending = v.verify(); await settle()
  assert.equal(v.verificationPending, true)
  v.cancelMfa()
  assert.equal(v.challengeToken, 'challenge-1')
  finishVerify(json({ token: 'verified-token', user: user }))
  await pending
  assert.equal(v.verificationPending, false)
})

test('cancel after recovery clears the parent pending state while enrollment setup is loading', async () => {
  let finishSetup
  globalThis.fetch = async url => {
    if (url.endsWith('/api/auth/mfa/recover'))
      return json({ challengeToken: 'new-challenge', enrollmentRequired: true })
    if (url.endsWith('/api/auth/mfa/setup'))
      return new Promise(resolve => { finishSetup = resolve })
    throw new Error(`Unexpected request: ${url}`)
  }
  const pendingEvents = []
  mounted = await setupView('SignInForm', router(), {
    onVerificationPending: value => pendingEvents.push(value),
  })
  const v = mounted.view
  v.challengeToken = 'old-challenge'; v.useRecovery = true; v.recoveryCode = 'one-time-code'
  const request = v.verify(); await settle()

  assert.deepEqual(pendingEvents, [true])
  assert.equal(v.verificationPending, false)
  assert.equal(v.loading, true)
  v.cancelMfa()
  assert.deepEqual(pendingEvents, [true, false])

  finishSetup(json({ secret: 'JBSWY3DPEHPK3PXP', otpauthUri: 'otpauth://totp/test' }))
  await request; await settle()
  assert.equal(v.challengeToken, '')
  assert.equal(v.loading, false)
})

test('resetting MFA is blocked while account edits are unsaved', async () => {
  let resetCalls = 0
  globalThis.fetch = async (url, options) => {
    if (url.endsWith('/mfa/reset')) { resetCalls++; return json(account) }
    return baseFetch(url)
  }
  mounted = await setupView('AccountsView', router()); await settle()
  const v = mounted.view
  await v.select({ ...account, mfaEnabled: true })
  v.form.displayName = 'Unsaved name'
  await v.resetMfa()
  assert.equal(resetCalls, 0)
  assert.equal(v.form.displayName, 'Unsaved name')
  assert.equal(v.mfaResetDisabledReason, 'Zapisz lub odrzuć zmiany konta przed resetem MFA.')
  assert.equal(v.error, '')
})

test('MFA reset runs only after its confirmation dialog is accepted', async () => {
  let resetCalls = 0
  globalThis.fetch = async (url, options) => {
    if (url.endsWith('/mfa/reset')) { resetCalls++; return json({ ...account, mfaEnabled: true, version: 3 }) }
    return baseFetch(url)
  }
  mounted = await setupView('AccountsView', router()); await settle()
  const v = mounted.view
  await v.select({ ...account, mfaEnabled: true })
  v.mfaResetDialog = {
    open: false,
    showModal() { this.open = true; v.finishMfaResetConfirmation(true) },
    close() { this.open = false },
  }

  await v.resetMfa()

  assert.equal(resetCalls, 1)
  assert.equal(v.busy, false)
  assert.match(v.success, /MFA zresetowane/)
  assert.equal(v.mfaResetDialog.open, false)
})

test('MFA reset is not blocked by a pending account audit request', async () => {
  let resetCalls = 0
  const finishAudits = []
  globalThis.fetch = async (url, options) => {
    if (url.includes('/audit')) return new Promise(resolve => finishAudits.push(resolve))
    if (url.endsWith('/mfa/reset')) {
      resetCalls++
      return json({ ...account, mfaEnabled: true, version: 3 })
    }
    return baseFetch(url)
  }
  mounted = await setupView('AccountsView', router()); await settle()
  const v = mounted.view
  const selecting = v.select({ ...account, mfaEnabled: true })
  await settle()
  assert.equal(v.auditLoading, true)
  assert.equal(v.mfaResetDisabledReason, '')
  v.mfaResetDialog = {
    open: false,
    showModal() { this.open = true; v.finishMfaResetConfirmation(true) },
    close() { this.open = false },
  }

  await v.resetMfa()

  assert.equal(resetCalls, 1)
  assert.equal(v.busy, false)
  assert.match(v.success, /MFA zresetowane/)
  for (const finish of finishAudits) finish(json([]))
  await selecting
  await settle()
})

test('failed MFA reset closes the dialog, releases busy state and can be retried', async () => {
  let resetCalls = 0
  globalThis.fetch = async (url, options) => {
    if (url.endsWith('/mfa/reset')) {
      resetCalls++
      return resetCalls === 1
        ? json({ message: 'Usługa jest chwilowo niedostępna.' }, 503)
        : json({ ...account, mfaEnabled: true, version: 3 })
    }
    return baseFetch(url)
  }
  mounted = await setupView('AccountsView', router()); await settle()
  const v = mounted.view
  await v.select({ ...account, mfaEnabled: true })
  v.mfaResetDialog = {
    open: false,
    showModal() { this.open = true; v.finishMfaResetConfirmation(true) },
    close() { this.open = false },
  }

  await v.resetMfa()

  assert.equal(resetCalls, 1)
  assert.equal(v.mfaResetDialog.open, false)
  assert.equal(v.busy, false)
  assert.equal(v.error, 'Usługa jest chwilowo niedostępna.')

  await v.resetMfa()

  assert.equal(resetCalls, 2)
  assert.equal(v.mfaResetDialog.open, false)
  assert.equal(v.busy, false)
  assert.match(v.success, /MFA zresetowane/)
})

test('canceling the MFA reset dialog does not send a reset request', async () => {
  let resetCalls = 0
  globalThis.fetch = async (url, options) => {
    if (url.endsWith('/mfa/reset')) { resetCalls++; return json(account) }
    return baseFetch(url)
  }
  mounted = await setupView('AccountsView', router()); await settle()
  const v = mounted.view
  await v.select({ ...account, mfaEnabled: true })
  v.mfaResetDialog = {
    open: false,
    showModal() { this.open = true },
    close() { this.open = false },
  }

  const pending = v.resetMfa()
  const event = { preventDefault() { this.defaultPrevented = true } }
  v.cancelMfaResetConfirmation(event)
  await pending

  assert.equal(event.defaultPrevented, true)
  assert.equal(resetCalls, 0)
  assert.equal(v.mfaResetDialog.open, false)
})

test('unmounting AccountsView cancels a pending MFA reset confirmation', async () => {
  let resetCalls = 0
  globalThis.fetch = async (url, options) => {
    if (url.endsWith('/mfa/reset')) { resetCalls++; return json(account) }
    return baseFetch(url)
  }
  mounted = await setupView('AccountsView', router()); await settle()
  const v = mounted.view
  await v.select({ ...account, mfaEnabled: true })
  v.mfaResetDialog = {
    open: false,
    showModal() { this.open = true },
    close() { this.open = false },
  }

  const pending = v.resetMfa()
  mounted.unmount(); mounted = undefined
  await pending

  assert.equal(resetCalls, 0)
  assert.equal(v.mfaResetDialog.open, false)
})

test('session reauthentication honors the sign-in result and recovery-code handoff', async () => {
  const auth = useAuthStore(), nav = { replace: async () => {} }
  auth.expire('admin-token')
  nav.currentRoute = { value: { path: '/konta', meta: { roles: ['SYS_ADMIN'] } } }
  mounted = await setupView('App', nav)
  const v = mounted.view
  const response = { token: 'reauthenticated-token', user: { ...user } }
  v.signedIn({ response, recoveryCode: 'one-time-code' })
  assert.equal(auth.token, null, 'Do not install the new session before the one-time recovery code is acknowledged')
  assert.equal(v.recoveryCode, 'one-time-code')
  await v.completeSignIn(v.pendingLogin)
  assert.equal(auth.token, 'reauthenticated-token')
  assert.equal(v.recoveryCode, '')
})


test('late password response cannot replace a newer login session', async () => {
  const auth = useAuthStore()
  let finish
  globalThis.fetch = async () => new Promise(resolve => { finish = resolve })
  const nav = router()
  mounted = await setupView('PasswordView', nav)
  const v = mounted.view
  v.current = 'Current-password'; v.password = v.confirmation = 'New-password-123'
  const pending = v.submit()
  assert.equal(nav.guard(), false)
  auth.login({ token: 'newer-token', user: { ...user } })
  assert.equal(nav.guard(), true)
  finish(json({ token: 'obsolete-token', user: { ...user } })); await pending
  assert.equal(auth.token, 'newer-token')
})

test('abandoned sign-in does not apply its delayed response to the next screen', async () => {
  const auth = useAuthStore()
  let finish
  globalThis.fetch = async () => new Promise(resolve => { finish = resolve })
  mounted = await setupView('SignInForm', router())
  const v = mounted.view
  v.username = 'other'; v.password = 'Other-password-123'
  const pending = v.submit()
  mounted.unmount(); mounted = undefined
  finish(json({ token: 'obsolete-token', user: { ...user, username: 'other' } })); await pending
  assert.equal(auth.token, 'admin-token')
  assert.equal(auth.user.username, 'root')
})

test('new-account reload discards all draft fields and passwords only after confirmed successful reload', async () => {
  globalThis.fetch = async url => baseFetch(url)
  mounted = await setupView('AccountsView', router()); await settle()
  const v = mounted.view
  await v.select(null)
  v.form.username = 'draft'; v.form.displayName = 'Draft'; v.form.roles = ['VIEWER']; v.form.turnusCodes = ['T1']
  v.password = v.confirmation = 'Temporary-password-123'
  const cancelled = v.load(); await settle(); v.decide(false); await cancelled
  assert.equal(v.form.displayName, 'Draft')
  const confirmed = v.load(); await settle(); v.decide(true); await confirmed
  assert.equal(v.form.username, ''); assert.equal(v.form.displayName, '')
  assert.deepEqual(v.form.roles, []); assert.deepEqual(v.form.turnusCodes, [])
  assert.equal(v.password, ''); assert.equal(v.confirmation, '')
  assert.equal(Boolean(v.dirty), false)
  assert.equal(v.isNew, true)
})

test('password change blocks navigation while pending and permits its own success redirect', async () => {
  let finish
  globalThis.fetch = async () => new Promise(resolve => { finish = resolve })
  const nav = { replace: async () => { assert.equal(nav.guard(), true) } }
  mounted = await setupView('PasswordView', nav)
  const v = mounted.view
  v.current = 'Current-password'; v.password = v.confirmation = 'New-password-123'
  const pending = v.submit()
  assert.equal(nav.guard(), false)
  finish(json({ token: 'replacement', user: { ...user } })); await pending
  assert.equal(nav.guard(), true)
  assert.equal(useAuthStore().token, 'replacement')
})

test('unmounted password screen never redirects after its pending request completes', async () => {
  let finish
  globalThis.fetch = async () => new Promise(resolve => { finish = resolve })
  const paths = []
  mounted = await setupView('PasswordView', { replace: async path => paths.push(path) })
  const v = mounted.view
  v.current = 'Current-password'; v.password = v.confirmation = 'New-password-123'
  const pending = v.submit()
  mounted.unmount(); mounted = undefined
  finish(json({ token: 'replacement', user: { ...user } })); await pending
  assert.deepEqual(paths, [])
})

test('new-account username pattern is valid for browser Unicode-set validation', async () => {
  const { readFile } = await import('node:fs/promises')
  const { parse } = await import('@vue/compiler-sfc')
  const { baseParse } = await import('@vue/compiler-dom')
  const file = await readFile(new URL('../views/AccountsView.vue', import.meta.url), 'utf8')
  const ast = baseParse(parse(file).descriptor.template.content)
  let pattern
  function visit(node) {
    if (node.tag === 'input') {
      const field = node.props?.find(prop => prop.name === 'pattern')
      if (field) pattern = field.value.content
    }
    node.children?.forEach(visit)
  }
  visit(ast)
  assert.equal(typeof pattern, 'string')
  const regex = new RegExp(`^(?:${pattern})$`, 'v')
  for (const valid of ['admin', 'First.Last', 'user-name', 'user_123']) assert.ok(regex.test(valid), valid)
  for (const invalid of ['ab', 'user name', 'żaneta', '-admin', 'a'.repeat(65)]) assert.equal(regex.test(invalid), false, invalid)
})


test('late logout completion never navigates a reauthenticated user back to login', async () => {
  const auth = useAuthStore(), paths = []
  let finish
  globalThis.fetch = async () => new Promise(resolve => { finish = resolve })
  mounted = await setupView('BiuroHeader', { push: async path => paths.push(path) })
  const pending = mounted.view.logout()
  auth.expire(auth.token)
  auth.login({ token: 'newer-token', user: { ...user } })
  finish(new Response(null, { status: 204 })); await pending
  assert.equal(auth.token, 'newer-token')
  assert.deepEqual(paths, [])
})

test('failed new-account reload retains the draft even after confirmation', async () => {
  globalThis.fetch = async url => baseFetch(url)
  mounted = await setupView('AccountsView', router()); await settle()
  const v = mounted.view
  await v.select(null); v.form.displayName = 'Draft'; v.password = 'Temporary-password-123'
  globalThis.fetch = async () => json({ message: 'Chwilowa awaria.' }, 503)
  const pending = v.load(); await settle(); v.decide(true); await pending
  assert.equal(v.error, 'Chwilowa awaria.')
  assert.equal(v.form.displayName, 'Draft'); assert.equal(v.password, 'Temporary-password-123')
  assert.equal(Boolean(v.dirty), true)
})

test('failed password change releases navigation and allows correction', async () => {
  globalThis.fetch = async () => json({ message: 'Obecne hasło jest nieprawidłowe.' }, 400)
  const nav = router()
  mounted = await setupView('PasswordView', nav)
  const v = mounted.view
  v.current = 'Wrong-password'; v.password = v.confirmation = 'New-password-123'
  await v.submit()
  assert.equal(v.busy, false); assert.equal(nav.guard(), true)
  assert.equal(v.error, 'Obecne hasło jest nieprawidłowe.')
  assert.equal(useAuthStore().token, 'admin-token')
})

test('successful password change restores its replacement session after expiry during the response', async () => {
  const auth = useAuthStore(), paths = []
  let finish, requests = 0
  globalThis.fetch = async () => { requests++; return new Promise(resolve => { finish = resolve }) }
  mounted = await setupView('PasswordView', { replace: async path => paths.push(path) })
  const v = mounted.view
  v.current = 'Current-password'; v.password = v.confirmation = 'New-password-123'
  const version = auth.sessionVersion
  const pending = v.submit()
  auth.expire('admin-token')
  assert.equal(auth.token, null); assert.equal(auth.expired, true)
  assert.equal(auth.sessionVersion, version)
  finish(json({ token: 'replacement', user: { ...user } })); await pending
  assert.equal(auth.token, 'replacement'); assert.equal(auth.expired, false)
  assert.equal(auth.isAuthenticated, true)
  assert.equal(auth.sessionVersion, version + 1)
  assert.equal(v.current, ''); assert.equal(v.password, ''); assert.equal(v.confirmation, '')
  assert.equal(v.busy, false); assert.equal(v.error, '')
  assert.deepEqual(paths, ['/konta']); assert.equal(requests, 1)
})

test('successful password change cannot restore a session explicitly cleared while awaiting its response', async () => {
  const auth = useAuthStore(), paths = []
  let finish
  globalThis.fetch = async () => new Promise(resolve => { finish = resolve })
  mounted = await setupView('PasswordView', { replace: async path => paths.push(path) })
  const v = mounted.view
  v.current = 'Current-password'; v.password = v.confirmation = 'New-password-123'
  const pending = v.submit()
  auth.expire('admin-token'); auth.clear()
  finish(json({ token: 'obsolete', user: { ...user } })); await pending
  assert.equal(auth.token, null); assert.equal(auth.user, null)
  assert.equal(auth.isAuthenticated, false); assert.deepEqual(paths, [])
})
