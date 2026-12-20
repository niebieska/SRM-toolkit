import { test } from 'node:test'
import assert from 'node:assert/strict'
import { refreshProfileAfterForbidden } from './forbiddenProfileRefresh.js'

test('forbidden profile refresh ignores a delayed response after a session change', async () => {
  const token = 'same-token'
  const currentUser = { username: 'viewer', roles: ['VIEWER'] }
  const auth = { token, sessionVersion: 2, user: currentUser, home: '/listy' }
  const navigation = []
  const router = {
    currentRoute: { value: { path: '/dashboard', meta: { roles: ['OPERATOR'] } } },
    replace: async path => navigation.push(path),
  }
  let finish
  const pending = refreshProfileAfterForbidden(auth, token, router,
    () => new Promise(resolve => { finish = resolve }))

  auth.sessionVersion++
  auth.user = { username: 'new-session-user', roles: ['OPERATOR'] }
  finish({ username: 'stale-user', roles: ['VIEWER'] })

  assert.equal(await pending, false)
  assert.equal(auth.user.username, 'new-session-user')
  assert.deepEqual(navigation, [])
})

test('forbidden profile refresh applies the current profile and retains route access behavior', async () => {
  const user = { username: 'viewer', roles: ['VIEWER'], passwordChangeRequired: false }
  const auth = { token: 'current-token', sessionVersion: 4, user: null, home: '/listy' }
  const navigation = []
  const router = {
    currentRoute: { value: { path: '/dashboard', meta: { roles: ['OPERATOR'] } } },
    replace: async path => navigation.push(path),
  }

  const refreshed = await refreshProfileAfterForbidden(auth, 'current-token', router, async () => user)

  assert.equal(refreshed, true)
  assert.equal(auth.user, user)
  assert.deepEqual(navigation, ['/listy'])
})

test('forbidden profile refresh routes a viewer to required privacy acknowledgement', async () => {
  const user = {
    username: 'viewer', roles: ['VIEWER'], passwordChangeRequired: false,
    privacyAcknowledgementRequired: true,
  }
  const auth = { token: 'current-token', sessionVersion: 4, user: null, home: '/ochrona-danych' }
  const navigation = []
  const router = {
    currentRoute: { value: { path: '/listy', meta: { roles: ['VIEWER'] } } },
    replace: async path => navigation.push(path),
  }

  await refreshProfileAfterForbidden(auth, 'current-token', router, async () => user)

  assert.equal(auth.user, user)
  assert.deepEqual(navigation, ['/ochrona-danych'])
})

test('forbidden profile refresh leaves the privacy view after acknowledgement was completed elsewhere', async () => {
  const user = { username: 'viewer', roles: ['VIEWER'], passwordChangeRequired: false, privacyAcknowledgementRequired: false }
  const auth = { token: 'current-token', sessionVersion: 4, user: null, home: '/listy' }
  const navigation = []
  const router = {
    currentRoute: { value: { path: '/ochrona-danych', meta: {} } },
    replace: async path => navigation.push(path),
  }

  await refreshProfileAfterForbidden(auth, 'current-token', router, async () => user)

  assert.equal(auth.user, user)
  assert.deepEqual(navigation, ['/listy'])
})
