import { test, beforeEach, afterEach } from 'node:test'
import assert from 'node:assert/strict'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '../stores/auth.js'
import { setupView, settle } from '../testSupport/vueSetup.js'

const originalFetch = globalThis.fetch
const originalStorage = globalThis.localStorage
const viewer = {
  username: 'viewer.one', displayName: 'Viewer One', roles: ['VIEWER'],
  passwordChangeRequired: false, privacyAcknowledgementRequired: true,
}
const json = (body, status = 200) => new Response(JSON.stringify(body), { status })
let mounted

beforeEach(() => {
  globalThis.localStorage = { getItem: () => null, setItem() {}, removeItem() {} }
  setActivePinia(createPinia())
  useAuthStore().login({ token: 'viewer-token', user: { ...viewer } })
})

afterEach(() => {
  mounted?.unmount()
  mounted = undefined
  globalThis.fetch = originalFetch
  globalThis.localStorage = originalStorage
})

async function submitWithPendingResponse() {
  let finish
  globalThis.fetch = async () => new Promise(resolve => { finish = resolve })
  const paths = []
  mounted = await setupView('PrivacyAcknowledgementView', { replace: async path => paths.push(path) })
  const view = mounted.view
  view.accepted = true
  const pending = view.submit()
  await settle()
  return { view, paths, pending, finish: body => finish(json(body)) }
}

test('privacy acknowledgement ignores its response after the session expires', async () => {
  const auth = useAuthStore()
  const { view, paths, pending, finish } = await submitWithPendingResponse()

  auth.expire('viewer-token')
  finish({ ...viewer, privacyAcknowledgementRequired: false })
  await pending

  assert.equal(auth.token, null)
  assert.equal(auth.user.privacyAcknowledgementRequired, true)
  assert.deepEqual(paths, [])
  assert.equal(view.busy, false)
})

test('privacy acknowledgement ignores its response after another user signs in', async () => {
  const auth = useAuthStore()
  const { view, paths, pending, finish } = await submitWithPendingResponse()
  const operator = {
    username: 'operator.two', displayName: 'Operator Two', roles: ['OPERATOR'],
    passwordChangeRequired: false, privacyAcknowledgementRequired: false,
  }

  auth.login({ token: 'operator-token', user: operator })
  finish({ ...viewer, privacyAcknowledgementRequired: false })
  await pending

  assert.equal(auth.token, 'operator-token')
  assert.equal(auth.user.username, 'operator.two')
  assert.deepEqual(paths, [])
  assert.equal(view.busy, false)
})
