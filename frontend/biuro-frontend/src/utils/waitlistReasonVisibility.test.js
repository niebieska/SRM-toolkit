import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { createRenderer, nextTick } from 'vue'
import { parse, compileScript } from '@vue/compiler-sfc'

const componentFile = new URL('../components/AcceptRejectModal.vue', import.meta.url)
const { descriptor } = parse(await readFile(componentFile, 'utf8'))
let source = compileScript(descriptor, { id: 'accept-reject-modal-test' }).content
source = source.replace("import { useAuthStore } from '../stores/auth'", "const useAuthStore = () => ({ token: 'test-token' })")
source = source.replace("import { updateRegistrationStatus } from '../api/registrationApi'", "const updateRegistrationStatus = (...args) => globalThis.__waitlistReasonTest.updateRegistrationStatus(...args)")
source = source.replace(/from '([^']+)'/g, (match, path) => path === 'vue'
  ? `from '${import.meta.resolve('vue')}'`
  : match)
source = source.replace('__expose();', '')
source = source.replace('return __returned__', '__expose({ waitlistReason, depositRequired, confirm }); return __returned__')
const { default: AcceptRejectModal } = await import(`data:text/javascript;base64,${Buffer.from(source).toString('base64')}#${Math.random()}`)
AcceptRejectModal.render = () => null

const renderer = createRenderer({
  createComment: () => ({}), insert() {}, remove() {}, parentNode: () => null,
  nextSibling: () => null, setText() {}, setElementText() {}, patchProp() {},
  createText: () => ({}), createElement: () => ({}),
})

async function settle() {
  await nextTick()
  await new Promise(resolve => setImmediate(resolve))
  await nextTick()
}

async function mount(t, registration, action = 'WAITLIST') {
  const previous = globalThis.__waitlistReasonTest
  const requests = []
  globalThis.__waitlistReasonTest = {
    updateRegistrationStatus: async (...args) => { requests.push(args) },
  }
  const app = renderer.createApp(AcceptRejectModal, { registration, action })
  const vm = app.mount({})
  t.after(() => {
    app.unmount()
    globalThis.__waitlistReasonTest = previous
  })
  await settle()
  return { vm, requests }
}

test('accepted paid registration defaults to no-deposit reason and submits that email variant', async t => {
  const { vm, requests } = await mount(t, {
    registrationType: 'PARTICIPANT', status: 'ACCEPTED', registrationCode: 'REG-P-1',
  })

  assert.equal(vm.waitlistReason, 'NO_DEPOSIT')
  await vm.confirm()

  assert.equal(requests[0][2].status, 'WAITLIST')
  assert.equal(requests[0][2].notificationVariant, 'WAITLIST_NO_DEPOSIT')
})

test('new paid registration defaults to capacity and sends the standard waitlist email', async t => {
  const { vm, requests } = await mount(t, {
    registrationType: 'PARTICIPANT', status: 'NEW', registrationCode: 'REG-P-2',
  })

  assert.equal(vm.waitlistReason, 'CAPACITY')
  await vm.confirm()

  assert.equal(requests[0][2].status, 'WAITLIST')
  assert.equal(requests[0][2].notificationVariant, undefined)
})

test('unpaid staff do not get the deposit reason choice', async t => {
  const modalSource = await readFile(componentFile, 'utf8')
  const { vm, requests } = await mount(t, {
    registrationType: 'STAFF', role: 'animator', subrole: 'wychowawca',
    status: 'ACCEPTED', registrationCode: 'REG-S-1',
  })

  assert.match(modalSource, /<fieldset v-if="action === 'WAITLIST' && depositRequired"/)
  assert.equal(vm.depositRequired, false)
  assert.equal(vm.waitlistReason, 'CAPACITY')
  await vm.confirm()

  assert.equal(requests[0][2].notificationVariant, undefined)
})
