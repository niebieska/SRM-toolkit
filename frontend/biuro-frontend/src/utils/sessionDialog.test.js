import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createPinia, setActivePinia } from 'pinia'
import { ref } from 'vue'
import { useAuthStore } from '../stores/auth.js'
import { setupView, settle } from '../testSupport/vueSetup.js'

test('expiry blocks editing, same-user login preserves screen, changed permissions redirect safely', async () => {
  const oldStorage = globalThis.localStorage
  globalThis.localStorage = { getItem: () => null, setItem() {}, removeItem() {} }
  setActivePinia(createPinia())
  const auth = useAuthStore()
  const user = { username: 'operator', roles: ['OPERATOR'], passwordChangeRequired: false }
  const token = `header.${Buffer.from(JSON.stringify({ exp: Math.floor(Date.now() / 1000) + 3600 })).toString('base64url')}.signature`
  auth.login({ token, user })
  const paths = [], currentRoute = ref({ path: '/turnusy/T1', meta: { roles: ['OPERATOR'] } })
  const mounted = await setupView('App', { currentRoute, replace: async path => paths.push(path) })
  try {
    const v = mounted.view
    v.dialog = { open: false, showModal() { this.open = true }, close() { this.open = false } }
    const version = auth.screenVersion
    auth.expire(token); await settle()
    assert.equal(v.blocked, true); assert.equal(v.dialog.open, true)
    v.reauthenticationPending = true
    await v.abandon()
    assert.equal(auth.expired, true, 'Do not abandon the reauthentication dialog during MFA verification')
    v.reauthenticationPending = false
    await v.signedIn({ response: { token, user }, recoveryCode: '' }); await settle()
    assert.equal(auth.screenVersion, version)
    assert.equal(v.dialog.open, false); assert.deepEqual(paths, [])
    auth.expire(token); await settle()
    await v.signedIn({ response: { token, user: { ...user, roles: ['VIEWER'] } }, recoveryCode: '' })
    assert.deepEqual(paths, ['/listy'])
  } finally { mounted.unmount(); globalThis.localStorage = oldStorage }
})

test('leaving the expired-session dialog clears a pending recovery-code handoff', async () => {
  const oldStorage = globalThis.localStorage
  globalThis.localStorage = { getItem: () => null, setItem() {}, removeItem() {} }
  setActivePinia(createPinia())
  const auth = useAuthStore()
  const user = { username: 'operator', roles: ['OPERATOR'], passwordChangeRequired: false }
  const token = `header.${Buffer.from(JSON.stringify({ exp: Math.floor(Date.now() / 1000) + 3600 })).toString('base64url')}.signature`
  auth.login({ token, user })
  const currentRoute = ref({ path: '/turnusy/T1', meta: { roles: ['OPERATOR'] } })
  const mounted = await setupView('App', { currentRoute, replace: async () => {} })
  try {
    const v = mounted.view
    v.dialog = { open: false, showModal() { this.open = true }, close() { this.open = false } }
    auth.expire(token); await settle()
    const pendingResponse = { token: 'pending-recovery-token', user }
    v.signedIn({ response: pendingResponse, recoveryCode: 'one-time-recovery-code' })
    assert.deepEqual(v.pendingLogin, pendingResponse)
    assert.equal(v.recoveryCode, 'one-time-recovery-code')

    currentRoute.value = { path: '/login', meta: {} }
    await settle()

    assert.equal(v.blocked, false)
    assert.equal(v.pendingLogin, null)
    assert.equal(v.recoveryCode, '')
    assert.equal(v.reauthenticationPending, false)
  } finally { mounted.unmount(); globalThis.localStorage = oldStorage }
})
