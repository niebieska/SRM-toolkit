import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { createRenderer, nextTick, reactive } from 'vue'
import { parse, compileScript } from '@vue/compiler-sfc'

const file = new URL('../views/TurnusPaymentsView.vue', import.meta.url)
const { descriptor } = parse(await readFile(file, 'utf8'))
let source = compileScript(descriptor, { id: 'turnus-payments-view-test' }).content
source = source.replace(/import \{ useRoute, useRouter \} from 'vue-router'/,
  'const useRoute = () => globalThis.__paymentsViewTest.route; const useRouter = () => globalThis.__paymentsViewTest.router;')
source = source.replace(/import BiuroHeader from '[^']+'\n/, 'const BiuroHeader = {};\n')
source = source.replace(/import \{ useAuthStore \} from '[^']+'/,
  'const useAuthStore = () => globalThis.__paymentsViewTest.auth')
source = source.replace(/import \{ fetchTurnuses \} from '[^']+'/,
  'const fetchTurnuses = (...args) => globalThis.__paymentsViewTest.fetchTurnuses(...args)')
source = source.replace(/import \{ fetchPaymentRegister, addRegistrationPayment, addRegistrationRefund, editRegistrationPayment, setRegistrationDiscount, settleRegistrationPayments \} from '[^']+'/,
  "const fetchPaymentRegister = (...args) => globalThis.__paymentsViewTest.fetchPaymentRegister(...args); const addRegistrationPayment = (...args) => globalThis.__paymentsViewTest.addRegistrationPayment(...args); const addRegistrationRefund = (...args) => globalThis.__paymentsViewTest.addRegistrationRefund(...args); const editRegistrationPayment = (...args) => globalThis.__paymentsViewTest.editRegistrationPayment(...args); const setRegistrationDiscount = (...args) => globalThis.__paymentsViewTest.setRegistrationDiscount(...args); const settleRegistrationPayments = (...args) => globalThis.__paymentsViewTest.settleRegistrationPayments(...args)")
source = source.replace(/from '([^']+)'/g, (match, path) => {
  if (path === 'vue') return `from '${import.meta.resolve('vue')}'`
  return path.startsWith('.') ? `from '${new URL(path.endsWith('.js') ? path : path + '.js', file).href}'` : match
})
source = source.replace('__expose();', '').replace('return __returned__',
  '__expose({ turnuses, activeTurnuses, registrations, eligibleRegistrations, visibleRegistrations, sortKey, sortDirection, ariaSort, toggleSort, turnusFilter, turnusFilterNotice, registrationLookup, registrationLookupResults, findRegistrationForPayment, loadPayments }); return __returned__')
const View = (await import(`data:text/javascript;base64,${Buffer.from(source).toString('base64')}`)).default
View.render = () => null

const renderer = createRenderer({ createComment: () => ({}), insert() {}, remove() {}, parentNode: () => null,
  nextSibling: () => null, createText: () => ({}), setText() {}, createElement: () => ({}), patchProp() {}, setElementText() {} })
const settle = async () => {
  for (let index = 0; index < 5; index++) { await new Promise(resolve => setImmediate(resolve)); await nextTick() }
}

function turnus(code, active) {
  return { turnusCode: code, turnusName: code, active, participantFee: 500, staffCapacity: 0 }
}
function row(code, turnusCode, firstName, lastName) {
  return { registrationId: code, registrationCode: code, registrationType: 'PARTICIPANT', status: 'ACCEPTED',
    turnusCode, turnusName: turnusCode, firstName, lastName, fee: 500, discount: 0, payments: [],
    settled: false, settlementHistory: [] }
}
function mount(t, { selectedTurnus = '', turnuses = [turnus('ACTIVE', true), turnus('INACTIVE', false)], rows = [] } = {}) {
  const route = reactive({ query: selectedTurnus ? { turnus: selectedTurnus } : {} })
  const state = {
    route,
    router: { replace: async ({ query }) => { route.query = query } },
    auth: { token: 'test-token' },
    fetchTurnuses: async () => turnuses,
    fetchPaymentRegister: async () => rows,
    addRegistrationPayment: async () => {},
    addRegistrationRefund: async () => {},
    editRegistrationPayment: async () => {},
    setRegistrationDiscount: async () => {},
    settleRegistrationPayments: async () => {},
  }
  const previous = globalThis.__paymentsViewTest
  globalThis.__paymentsViewTest = state
  const app = renderer.createApp(View)
  const view = app.mount({})
  t.after(() => { app.unmount(); globalThis.__paymentsViewTest = previous })
  return { app, view, route }
}

test('active turnuses only are selectable and payment rows from inactive turnuses stay out of list and lookup', async t => {
  const { view } = mount(t, { rows: [
    row('ACTIVE-1', 'ACTIVE', 'Anna', 'Nowak'),
    row('ACTIVE-2', 'ACTIVE', 'Adam', 'Nowak'),
    row('INACTIVE-1', 'INACTIVE', 'Iga', 'Nowak'),
  ] })
  await settle()

  assert.deepEqual(view.activeTurnuses.map(item => item.turnusCode), ['ACTIVE'])
  assert.deepEqual(view.eligibleRegistrations.map(item => item.registrationCode), ['ACTIVE-1', 'ACTIVE-2'])
  assert.match(descriptor.template.content, /v-for="item in activeTurnuses"/)
  view.registrationLookup = 'Nowak'
  view.findRegistrationForPayment()
  assert.deepEqual(view.registrationLookupResults.map(item => item.registrationCode), ['ACTIVE-2', 'ACTIVE-1'])
})

test('inactive turnus deep link is cleared with an explanatory message', async t => {
  const { view, route } = mount(t, { selectedTurnus: 'INACTIVE' })
  await settle()

  assert.equal(view.turnusFilter, '')
  assert.equal(route.query.turnus, undefined)
  assert.match(view.turnusFilterNotice, /turnus jest nieaktywny lub niedostępny/)
  assert.match(descriptor.template.content, /v-if="turnusFilterNotice" role="status"/)

  view.turnusFilter = 'ACTIVE'
  await settle()
  assert.equal(view.turnusFilterNotice, '')
})

test('payment table sort indicator follows the registrations pattern and rows sort in both directions', async t => {
  const { view } = mount(t, { rows: [
    row('REG-2', 'ACTIVE', 'Anna', 'Żak'),
    row('REG-1', 'ACTIVE', 'Anna', 'Nowak'),
  ] })
  await settle()

  assert.deepEqual(view.visibleRegistrations.map(item => item.registrationCode), ['REG-1', 'REG-2'])
  assert.equal(view.sortKey, 'name')
  assert.equal(view.ariaSort('name'), 'ascending')
  assert.equal(view.ariaSort('registrationCode'), undefined)
  view.toggleSort('registrationCode')
  await settle()
  assert.equal(view.ariaSort('registrationCode'), 'ascending')
  assert.deepEqual(view.visibleRegistrations.map(item => item.registrationCode), ['REG-1', 'REG-2'])
  view.toggleSort('registrationCode')
  await settle()
  assert.equal(view.ariaSort('registrationCode'), 'descending')
  assert.deepEqual(view.visibleRegistrations.map(item => item.registrationCode), ['REG-2', 'REG-1'])
})

test('default name sorting has a visible indicator and first click reverses the order', async t => {
  const { view } = mount(t, { rows: [
    row('REG-2', 'ACTIVE', 'Anna', 'Żak'),
    row('REG-1', 'ACTIVE', 'Anna', 'Nowak'),
  ] })
  await settle()

  assert.equal(view.sortKey, 'name')
  assert.equal(view.sortDirection, 'asc')
  assert.equal(view.ariaSort('name'), 'ascending')
  assert.match(descriptor.template.content,
    /sortKey === column\.key \? \(sortDirection === 'asc' \? '↑' : '↓'\) : ''/)

  view.toggleSort('name')
  await settle()

  assert.equal(view.ariaSort('name'), 'descending')
  assert.deepEqual(view.visibleRegistrations.map(item => item.registrationCode), ['REG-2', 'REG-1'])
})
