<script setup>
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import BiuroHeader from '../components/BiuroHeader.vue'
import { useAuthStore } from '../stores/auth'
import { fetchTurnuses } from '../api/turnusApi'
import { fetchPaymentRegister, addRegistrationPayment, addRegistrationRefund, editRegistrationPayment, setRegistrationDiscount, settleRegistrationPayments } from '../api/registrationApi'
import { hasPaymentHistory, isPaymentEligible, paymentBalance, paymentStatus, paymentTotal, refundableTotal } from '../utils/demoPayments'
import { filterPaymentRowsForActiveTurnuses, filterTurnusesToActive, normalizeActiveTurnusFilter, sortPaymentRegistrations } from '../utils/paymentRegisterView.js'
import { resolvePaymentLabel, shouldShowDepositNotification } from '../utils/paymentNotification'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const turnuses = ref([])
const loading = ref(false)
const error = ref('')
const search = ref('')
const statusFilter = ref('')
const registrationTypeFilter = ref('')
const sortKey = ref('name')
const sortDirection = ref('asc')
const turnusFilterNotice = ref('')
const turnusFilter = computed({
  get: () => typeof route.query.turnus === 'string' ? route.query.turnus : '',
  set: value => {
    turnusFilterNotice.value = ''
    return router.replace({ query: { ...route.query, turnus: value || undefined } })
  },
})
const selectedId = ref('')
const lookupOpen = ref(false)
const registrationLookup = ref('')
const registrationLookupError = ref('')
const registrationLookupResults = ref([])
const formMode = ref('')
const editingPaymentId = ref('')
const formError = ref('')
const demoMessage = ref('')
const saving = ref(false)
const addPaymentIdempotencyKey = ref('')
let requestSequence = 0

const registrations = ref([])
const selectedRegistration = computed(() => registrations.value.find(item => item.id === selectedId.value) || null)
const activeTurnuses = computed(() => filterTurnusesToActive(turnuses.value))
const latestDiscountHistoryEntry = computed(() => {
  const registration = selectedRegistration.value
  return registration?.discount > 0 ? {
    actor: registration.discountActor,
    changedAt: registration.discountChangedAt,
    description: registration.discountDescription,
  } : null
})
const eligibleRegistrations = computed(() => filterPaymentRowsForActiveTurnuses(
  registrations.value.filter(item => isPaymentEligible(item) || hasPaymentHistory(item)), turnuses.value))
const scopedRegistrations = computed(() => eligibleRegistrations.value.filter(item => !turnusFilter.value || item.turnusCode === turnusFilter.value))
const filteredRegistrations = computed(() => scopedRegistrations.value.filter(item => {
  const statusMatches = !statusFilter.value || paymentStatus(item) === statusFilter.value
  const typeMatches = !registrationTypeFilter.value || item.registrationType === registrationTypeFilter.value
  const normalizedSearch = search.value.trim().toLocaleLowerCase('pl-PL')
  const searchable = `${item.registrationCode} ${item.firstName || ''} ${item.lastName || ''} ${item.role || ''} ${item.turnusName} ${item.turnusCode}`.toLocaleLowerCase('pl-PL')
  return statusMatches && typeMatches && (!normalizedSearch || searchable.includes(normalizedSearch))
}))
const visibleRegistrations = computed(() => sortPaymentRegistrations(filteredRegistrations.value,
  sortKey.value, sortDirection.value, statusLabel))
const hasActiveFilters = computed(() => Boolean(statusFilter.value || registrationTypeFilter.value || turnusFilter.value || search.value))
const editingPayment = computed(() => selectedRegistration.value?.payments.find(item => item.id === editingPaymentId.value) || null)
const paymentForm = reactive({ date: today(), amount: '', method: 'Przelew', label: '', customLabel: '', note: '', reason: '' })
const resolvedPaymentLabel = computed(() => resolvePaymentLabel(paymentForm))
const discountForm = reactive({ amount: '', description: '' })
const paymentColumns = [
  { key: 'registrationCode', label: 'Kod zgłoszenia' },
  { key: 'registrationType', label: 'Typ' },
  { key: 'turnusCode', label: 'Turnus' },
  { key: 'name', label: 'Imię i nazwisko' },
  { key: 'discount', label: 'Rabat', align: 'text-right' },
  { key: 'paid', label: 'Wpłacono', align: 'text-right' },
  { key: 'balance', label: 'Pozostało', align: 'text-right' },
  { key: 'status', label: 'Status' },
]
const predefinedPaymentLabels = ['Zaliczka', 'Dopłata', 'Wpłata całej kwoty']
const predefinedRefundLabels = ['Zwrot wpłaty', 'Zwrot części wpłaty']

function clearFilters() {
  statusFilter.value = ''
  registrationTypeFilter.value = ''
  turnusFilter.value = ''
  search.value = ''
  turnusFilterNotice.value = ''
}

function toggleSort(key) {
  if (sortKey.value === key) {
    sortDirection.value = sortDirection.value === 'asc' ? 'desc' : 'asc'
  } else {
    sortKey.value = key
    sortDirection.value = 'asc'
  }
}
function ariaSort(key) {
  return sortKey.value === key ? (sortDirection.value === 'asc' ? 'ascending' : 'descending') : undefined
}

function today() {
  const now = new Date()
  return new Date(now.getTime() - now.getTimezoneOffset() * 60_000).toISOString().slice(0, 10)
}
function formatMoney(value) {
  return new Intl.NumberFormat('pl-PL', { style: 'currency', currency: 'PLN', maximumFractionDigits: 2 }).format(value)
}
function formatDate(value) {
  if (!value) return '—'
  const [year, month, day] = value.split('-')
  return `${day}.${month}.${year}`
}
function formatTimestamp(value) {
  if (!value) return ''
  const match = String(value).match(/^(\d{4})-(\d{2})-(\d{2})T(\d{2}:\d{2}:\d{2})/)
  return match ? `${match[3]}.${match[2]}.${match[1]}, ${match[4]}` : value
}
function statusLabel(registration) {
  return ({
    SETTLEMENT_PENDING: 'Rozliczenie wymagane',
    SETTLED: 'Rozliczenie zakończone',
    NO_PAYMENT: 'Brak wpłaty',
    OWED: 'Do dopłaty',
    PAID: 'Opłacono',
    OVERPAID: 'Nadpłata',
    DISCOUNT_SETTLED: 'Pokryto rabatem',
  })[paymentStatus(registration)]
}
function paymentStatusSummary(registration) {
  const status = paymentStatus(registration)
  if (status === 'SETTLEMENT_PENDING') return 'Rozliczenie wymagane'
  if (status === 'SETTLED') return 'Rozliczenie zakończone'
  if (status === 'NO_PAYMENT') return `Brak wpłaty: ${formatMoney(paymentBalance(registration))}`
  if (status === 'OWED') return `Do dopłaty: ${formatMoney(paymentBalance(registration))}`
  if (status === 'OVERPAID') return `Nadpłata: ${formatMoney(Math.abs(paymentBalance(registration)))}`
  if (status === 'DISCOUNT_SETTLED') return 'Pokryto rabatem'
  return 'Opłacono'
}
function statusClass(registration) {
  return ({
    SETTLEMENT_PENDING: 'border-amber-200 bg-amber-50 text-amber-900',
    SETTLED: 'border-blue-200 bg-blue-50 text-blue-800',
    NO_PAYMENT: 'border-red-200 bg-red-50 text-red-800',
    OWED: 'border-amber-200 bg-amber-50 text-amber-900',
    PAID: 'border-emerald-200 bg-emerald-50 text-emerald-800',
    OVERPAID: 'border-violet-200 bg-violet-50 text-violet-800',
    DISCOUNT_SETTLED: 'border-green-200 bg-green-50 text-green-800',
  })[paymentStatus(registration)]
}
function openRegistration(registration) {
  selectedId.value = registration.id
  formMode.value = ''
  formError.value = ''
  demoMessage.value = ''
}
function openRegistrationLookup() {
  registrationLookup.value = ''
  registrationLookupError.value = ''
  registrationLookupResults.value = []
  lookupOpen.value = true
}
function findRegistrationForPayment() {
  const query = registrationLookup.value.trim()
  if (!query) {
    registrationLookupError.value = 'Wpisz kod zgłoszenia lub nazwisko.'
    registrationLookupResults.value = []
    return
  }
  const normalizedQuery = query.toLocaleLowerCase('pl-PL')
  const normalizedCode = query.toLocaleUpperCase('pl-PL')
  const matches = eligibleRegistrations.value.filter(item => isPaymentEligible(item) && (
    item.registrationCode.toLocaleUpperCase('pl-PL').includes(normalizedCode)
      || item.lastName.toLocaleLowerCase('pl-PL').includes(normalizedQuery)
  )).sort((left, right) => left.lastName.localeCompare(right.lastName, 'pl') || left.firstName.localeCompare(right.firstName, 'pl'))
  registrationLookupResults.value = matches
  if (!matches.length) {
    registrationLookupError.value = 'Nie znaleziono zaakceptowanego zgłoszenia z dodatnią opłatą. Sprawdź numer i spróbuj ponownie.'
    return
  }
  registrationLookupError.value = ''
  if (matches.length === 1) selectRegistrationForPayment(matches[0])
}
function selectRegistrationForPayment(registration) {
  lookupOpen.value = false
  openRegistration(registration)
  openPaymentForm()
}
function closeDialog() {
  selectedId.value = ''
  formMode.value = ''
  formError.value = ''
}
function openPaymentForm(payment = null, addMode = 'add-payment') {
  const type = payment?.entryType === 'REFUND' ? 'refund' : 'payment'
  formMode.value = payment ? `edit-${type}` : addMode
  editingPaymentId.value = payment?.id || ''
  addPaymentIdempotencyKey.value = payment ? '' : createIdempotencyKey()
  const savedLabel = payment?.label || ''
  const labels = type === 'refund' || formMode.value === 'add-refund' ? predefinedRefundLabels : predefinedPaymentLabels
  const isPredefinedLabel = labels.includes(savedLabel)
  Object.assign(paymentForm, payment
    ? { date: payment.date, amount: payment.amount, method: payment.method, label: isPredefinedLabel ? savedLabel : savedLabel ? 'CUSTOM' : '', customLabel: isPredefinedLabel ? '' : savedLabel, note: payment.note || '', reason: '' }
    : { date: today(), amount: '', method: 'Przelew', label: formMode.value === 'add-refund' ? 'Zwrot wpłaty' : '', customLabel: '', note: '', reason: '' })
  formError.value = ''
}
function openRefundForm() {
  openPaymentForm(null, 'add-refund')
}
function createIdempotencyKey() {
  if (globalThis.crypto?.randomUUID) return globalThis.crypto.randomUUID()
  if (globalThis.crypto?.getRandomValues) {
    return Array.from(globalThis.crypto.getRandomValues(new Uint8Array(16)), byte => byte.toString(16).padStart(2, '0')).join('')
  }
  return `${Date.now()}-${Math.random().toString(36).slice(2)}-${Math.random().toString(36).slice(2)}`.slice(0, 64)
}
function openDiscountForm() {
  formMode.value = 'discount'
  Object.assign(discountForm, { amount: selectedRegistration.value.discount, description: '' })
  formError.value = ''
}
async function savePayment() {
  if (saving.value) return
  if (!selectedRegistration.value) return
  const amount = Number(paymentForm.amount)
  const paymentLabel = resolvedPaymentLabel.value
  if (!paymentForm.date || !Number.isFinite(amount) || amount <= 0) {
    formError.value = 'Podaj datę i kwotę większą od 0 zł.'
    return
  }
  if (!paymentLabel) {
    formError.value = 'Wybierz opis wpłaty lub wpisz własny opis.'
    return
  }
  if (formMode.value.startsWith('edit-') && !paymentForm.reason.trim()) {
    formError.value = 'Podaj powód korekty.'
    return
  }
  saving.value = true
  try {
    if (formMode.value === 'add-refund' && amount > refundableTotal(selectedRegistration.value)) {
      formError.value = `Kwota zwrotu nie może przekroczyć dostępnych ${formatMoney(refundableTotal(selectedRegistration.value))}.`
      return
    }
    const payload = { date: paymentForm.date, amount, method: paymentForm.method, label: paymentLabel,
      note: paymentForm.note.trim() || null, reason: formMode.value.startsWith('edit-') ? paymentForm.reason.trim() : null }
    const result = editingPayment.value
      ? await editRegistrationPayment(auth.token, selectedRegistration.value.registrationCode, editingPayment.value.id, payload)
      : formMode.value === 'add-refund'
        ? await addRegistrationRefund(auth.token, selectedRegistration.value.registrationCode, payload, addPaymentIdempotencyKey.value)
        : await addRegistrationPayment(auth.token, selectedRegistration.value.registrationCode, payload, addPaymentIdempotencyKey.value)
    applyLedgerEntry(result)
    demoMessage.value = editingPayment.value ? 'Zapisano korektę.' : formMode.value === 'add-refund' ? 'Dodano zwrot.' : 'Dodano wpłatę.'
    formMode.value = ''
    formError.value = ''
    addPaymentIdempotencyKey.value = ''
  } catch (exception) {
    formError.value = exception.message || 'Nie udało się zapisać wpłaty.'
  } finally {
    saving.value = false
  }
}
async function settleSelectedRegistration() {
  if (saving.value || !selectedRegistration.value) return
  saving.value = true
  formError.value = ''
  try {
    const result = await settleRegistrationPayments(auth.token, selectedRegistration.value.registrationCode)
    applyLedgerEntry(result)
    demoMessage.value = 'Zgłoszenie oznaczono jako rozliczone.'
  } catch (exception) {
    formError.value = exception.message || 'Nie udało się zapisać rozliczenia.'
  } finally {
    saving.value = false
  }
}
async function saveDiscount() {
  if (saving.value) return
  const amount = Number(discountForm.amount)
  if (!Number.isFinite(amount) || amount < 0 || amount > selectedRegistration.value.fee) {
    formError.value = `Rabat musi mieścić się w zakresie od 0 do ${formatMoney(selectedRegistration.value.fee)}.`
    return
  }
  if (amount !== selectedRegistration.value.discount && !discountForm.description.trim()) {
    formError.value = 'Podaj opis rabatu.'
    return
  }
  const discountChanged = amount !== selectedRegistration.value.discount
      || (amount > 0 && discountForm.description.trim() !== selectedRegistration.value.discountDescription)
  if (discountChanged) {
    if (!discountForm.description.trim()) {
      formError.value = 'Podaj opis rabatu.'
      return
    }
    saving.value = true
    try {
      const result = await setRegistrationDiscount(auth.token, selectedRegistration.value.registrationCode,
        { amount, description: discountForm.description.trim() })
      applyLedgerEntry(result)
      demoMessage.value = 'Zapisano rabat.'
    } catch (exception) {
      formError.value = exception.message || 'Nie udało się zapisać rabatu.'
      return
    } finally {
      saving.value = false
    }
  }
  formMode.value = ''
  formError.value = ''
}

async function loadPayments() {
  const sequence = ++requestSequence
  turnuses.value = []
  registrations.value = []
  error.value = ''
  loading.value = true
  try {
    const result = await fetchTurnuses(auth.token)
    if (sequence === requestSequence) {
      turnuses.value = result
      const availableTurnusFilter = normalizeActiveTurnusFilter(turnusFilter.value, result)
      if (turnusFilter.value && !availableTurnusFilter) {
        turnusFilter.value = ''
        turnusFilterNotice.value = 'Wybrany turnus jest nieaktywny lub niedostępny. Filtr został wyczyszczony.'
      } else {
        turnusFilterNotice.value = ''
      }
      const rows = await fetchPaymentRegister(auth.token)
      if (sequence === requestSequence) registrations.value = mapPaymentRows(rows)
    }
  } catch (exception) {
    if (sequence === requestSequence) error.value = exception.message || 'Nie udało się wczytać wpłat.'
  } finally {
    if (sequence === requestSequence) loading.value = false
  }
}
function mapPaymentRows(rows) {
  return rows.map(item => ({
    ...item,
    firstName: item.firstName ?? '',
    lastName: item.lastName ?? '',
    id: String(item.registrationId),
    discount: Number(item.discount || 0),
    discountHistory: item.discount > 0 ? [{ actor: item.discountActor, changedAt: formatTimestamp(item.discountChangedAt), description: item.discountDescription }] : [],
    payments: mapPayments(item.payments),
    settled: Boolean(item.settled),
    settlementNote: item.settlementNote || null,
    settlementChangedAt: formatTimestamp(item.settledAt),
    settlementActor: item.settlementActor || null,
    settlementHistory: (item.settlementHistory || []).map(entry => ({
      ...entry,
      changedAt: formatTimestamp(entry.changedAt),
    })),
  }))
}
function registrationStatusLabel(status) {
  return ({ ACCEPTED: 'Zaakceptowane', WAITLIST: 'Lista rezerwowa', REJECTED: 'Odrzucone', NEW: 'Nowe' })[status] || status
}
function mapPayments(payments = []) {
  return payments.map(payment => ({
      ...payment,
      date: payment.date,
      history: (payment.history || []).map(entry => ({
        ...entry,
        actor: entry.actorUsername,
        changedAt: formatTimestamp(entry.changedAt),
        previous: { date: entry.previousDate, amount: entry.previousAmount, method: entry.previousMethod, label: entry.previousLabel, note: entry.previousNote },
        current: { date: entry.newDate, amount: entry.newAmount, method: entry.newMethod, label: entry.newLabel, note: entry.newNote },
      })),
  }))
}
function applyLedgerEntry(entry) {
  const registration = registrations.value.find(item => item.registrationId === entry.registrationId)
  if (!registration) return
  registration.payments = mapPayments(entry.payments)
  registration.discount = Number(entry.discount?.amount || 0)
  registration.discountDescription = entry.discount?.description || null
  registration.discountChangedAt = entry.discount?.changedAt || null
  registration.discountActor = entry.discount?.actorUsername || null
  registration.settled = Boolean(entry.settlement?.settled)
  registration.settlementNote = entry.settlement?.note || null
  registration.settlementChangedAt = formatTimestamp(entry.settlement?.changedAt)
  registration.settlementActor = entry.settlement?.actorUsername || null
  registration.settlementHistory = (entry.settlement?.history || []).map(item => ({ ...item, changedAt: formatTimestamp(item.changedAt) }))
}
watch(() => auth.token, loadPayments, { immediate: true })
onBeforeUnmount(() => { requestSequence++ })
</script>

<template>
  <main class="min-h-screen p-4 md:p-8">
    <div class="mx-auto max-w-6xl space-y-4">
      <BiuroHeader />
      <h2 class="text-xl font-semibold text-slate-900">Wpłaty</h2>

      <p v-if="loading" role="status" class="text-sm text-slate-600">Wczytywanie wpłat…</p>
      <div v-else-if="error" role="alert" class="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-800">
        {{ error }} <button type="button" class="ml-2 rounded underline focus-visible:ring-2 focus-visible:ring-red-600" @click="loadPayments">Spróbuj ponownie</button>
      </div>
      <template v-else>
        <section class="grid grid-cols-1 gap-3 rounded-xl bg-white p-4 shadow md:grid-cols-2 lg:grid-cols-[repeat(4,minmax(0,1fr))_auto]">
          <select v-model="statusFilter" aria-label="Status" class="min-w-0 rounded border border-slate-300 px-3 py-2">
            <option value="">Wszystkie statusy</option>
            <option value="NO_PAYMENT">Brak wpłaty</option>
            <option value="OWED">Do dopłaty</option>
            <option value="PAID">Opłacono</option>
            <option value="OVERPAID">Nadpłata</option>
            <option value="DISCOUNT_SETTLED">Pokryto rabatem</option>
            <option value="SETTLEMENT_PENDING">Rozliczenie wymagane</option>
            <option value="SETTLED">Rozliczenie zakończone</option>
          </select>
          <select v-model="registrationTypeFilter" aria-label="Typ zgłoszenia" class="min-w-0 rounded border border-slate-300 px-3 py-2">
            <option value="">Wszystkie typy</option>
            <option value="PARTICIPANT">Uczestnik</option>
            <option value="STAFF">Kadra</option>
          </select>
          <select v-model="turnusFilter" aria-label="Turnus" class="min-w-0 rounded border border-slate-300 px-3 py-2">
            <option value="">Wszystkie turnusy</option>
            <option v-for="item in activeTurnuses" :key="item.turnusCode" :value="item.turnusCode">{{ item.turnusName }}</option>
          </select>
          <div class="relative min-w-0">
            <input v-model="search" aria-label="Wyszukaj wpłaty" placeholder="Wyszukaj" class="w-full rounded border border-slate-300 px-3 py-2 pr-9" />
            <button v-if="search" type="button" class="absolute inset-y-0 right-2 my-auto h-6 w-6 rounded-full text-slate-500 hover:bg-slate-100 hover:text-slate-800" aria-label="Wyczyść wyszukiwanie" @click="search = ''">×</button>
          </div>
          <div class="flex justify-end md:col-span-2 lg:col-span-1">
            <button type="button" class="whitespace-nowrap rounded border border-slate-300 px-4 py-2 text-sm hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-50" :disabled="!hasActiveFilters" @click="clearFilters">Wyczyść filtry</button>
          </div>
        </section>
        <p v-if="turnusFilterNotice" role="status" class="rounded-lg border border-amber-200 bg-amber-50 p-3 text-sm text-amber-900">{{ turnusFilterNotice }}</p>

        <section class="overflow-x-auto rounded-xl bg-white p-4 shadow">
          <div v-if="!visibleRegistrations.length" class="p-8 text-center text-sm text-slate-600">Brak zgłoszeń pasujących do wyszukiwania i filtra.</div>
          <table v-else class="w-max min-w-[1050px] whitespace-nowrap text-left text-sm">
            <thead>
              <tr class="border-b border-slate-200 text-left">
                <th v-for="column in paymentColumns" :key="column.key" scope="col" :aria-sort="ariaSort(column.key)"
                    :class="['py-2 pr-3', column.align, column.key === 'name' ? 'w-[180px] max-w-[180px] whitespace-normal' : '']">
                  <button type="button" class="inline-flex items-center gap-1.5 rounded hover:text-blue-700 focus-visible:outline focus-visible:outline-2 focus-visible:outline-blue-700"
                      :title="`Sortuj: ${column.label} — ${sortKey === column.key && sortDirection === 'asc' ? 'malejąco' : 'rosnąco'}`"
                      @click="toggleSort(column.key)">
                    {{ column.label }}<span aria-hidden="true" class="inline-block w-3 text-xs text-slate-500">{{ sortKey === column.key ? (sortDirection === 'asc' ? '↑' : '↓') : '' }}</span>
                  </button>
                </th>
                <th scope="col" class="py-2 pr-8">
                  <div class="flex items-center justify-between gap-3">
                    <span>Akcje</span>
                    <button type="button" class="-translate-y-0.5 translate-x-8 whitespace-nowrap rounded-lg bg-slate-800 px-4 py-2 text-sm font-semibold text-white hover:bg-slate-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-500 focus-visible:ring-offset-2" @click="openRegistrationLookup">+ Dodaj wpłatę</button>
                  </div>
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="registration in visibleRegistrations" :key="registration.id" class="border-b border-slate-100">
                <td class="py-2 pr-3">{{ registration.registrationCode }}<span v-if="registration.status !== 'ACCEPTED'" class="mt-1 block text-xs text-slate-500">Zgłoszenie: {{ registrationStatusLabel(registration.status) }}</span></td>
                <td class="py-2 pr-3">{{ registration.registrationType === 'PARTICIPANT' ? 'Uczestnik' : 'Kadra' }}</td>
                <td class="py-2 pr-3">{{ registration.turnusCode }}</td>
                <td class="w-[180px] max-w-[180px] whitespace-normal break-words py-2 pr-3">{{ registration.firstName || '–' }} {{ registration.lastName || '' }}</td>
                <td class="py-2 pr-3 text-right">{{ registration.discount ? `−${formatMoney(registration.discount)}` : '–' }}</td>
                <td class="py-2 pr-3 text-right">{{ formatMoney(paymentTotal(registration)) }}</td>
                <td class="py-2 pr-3 text-right">{{ registration.status === 'ACCEPTED' ? formatMoney(paymentBalance(registration)) : '—' }}</td>
                <td class="py-2 pr-3"><span class="inline-flex whitespace-nowrap rounded-full border px-2.5 py-1 text-xs font-medium" :class="statusClass(registration)">{{ statusLabel(registration) }}</span></td>
                <td class="py-2"><button type="button" class="rounded bg-slate-600 px-3 py-1 text-white hover:bg-slate-700" @click="openRegistration(registration)">Szczegóły</button></td>
              </tr>
            </tbody>
            <tfoot>
              <tr>
                <td colspan="9" class="border-t border-slate-100 px-4 py-3 text-xs text-slate-500">{{ visibleRegistrations.length }} z {{ scopedRegistrations.length }} zgłoszeń z opłatą lub zapisaną historią wpłat</td>
              </tr>
            </tfoot>
          </table>
          <p v-if="!visibleRegistrations.length" class="border-t border-slate-100 px-4 py-3 text-xs text-slate-500">{{ visibleRegistrations.length }} z {{ scopedRegistrations.length }} zgłoszeń z opłatą lub zapisaną historią wpłat</p>
        </section>
      </template>

      <div v-if="lookupOpen" class="fixed inset-0 z-50 flex items-end justify-center bg-slate-950/40 p-0 sm:items-center sm:p-4" @click.self="lookupOpen = false" @keydown.esc="lookupOpen = false">
        <section role="dialog" aria-modal="true" aria-labelledby="payment-lookup-title" class="w-full rounded-t-2xl bg-white shadow-xl sm:max-w-md sm:rounded-2xl">
          <form class="space-y-4 p-5 sm:p-6" novalidate @submit.prevent="findRegistrationForPayment">
            <header class="flex items-start justify-between gap-4">
              <div>
                <h3 id="payment-lookup-title" class="text-lg font-semibold text-slate-900">Dodaj wpłatę</h3>
                <p class="mt-1 text-sm text-slate-600">Wyszukaj zgłoszenie, do którego chcesz odnotować wpłatę.</p>
              </div>
              <button type="button" aria-label="Zamknij" class="rounded-lg px-2 py-1 text-xl leading-none text-slate-500 hover:bg-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-500" @click="lookupOpen = false">×</button>
            </header>
            <label for="registration-payment-search" class="block text-sm font-medium text-slate-700">Kod zgłoszenia lub nazwisko
              <input id="registration-payment-search" v-model="registrationLookup" type="search" required autocomplete="off" placeholder="Np. REG-P-ZAGLE26T1-18 lub Kowalska" class="mt-1 h-11 w-full rounded-lg border border-slate-300 px-3 text-sm focus:border-slate-500 focus:outline-none focus:ring-2 focus:ring-slate-500" @input="registrationLookupResults = []; registrationLookupError = ''" />
            </label>
            <p v-if="registrationLookupError" role="alert" class="text-sm text-red-700">{{ registrationLookupError }}</p>
            <ul v-if="registrationLookupResults.length > 1" class="max-h-64 divide-y divide-slate-100 overflow-y-auto rounded-lg border border-slate-200" aria-label="Wyniki wyszukiwania zgłoszeń">
              <li v-for="registration in registrationLookupResults" :key="registration.id" class="flex items-center justify-between gap-3 p-3">
                <div class="min-w-0">
                  <p class="font-medium text-slate-900">{{ registration.firstName }} {{ registration.lastName }}</p>
                  <p class="mt-0.5 truncate font-mono text-xs text-slate-500">{{ registration.registrationCode }}</p>
                  <p class="mt-0.5 truncate text-xs text-slate-500">{{ registration.turnusName }}</p>
                </div>
                <button type="button" class="shrink-0 rounded bg-slate-600 px-3 py-1.5 text-xs text-white hover:bg-slate-700" @click="selectRegistrationForPayment(registration)">Wybierz</button>
              </li>
            </ul>
            <div class="flex justify-end gap-2 border-t border-slate-100 pt-4">
              <button type="button" class="rounded-lg border border-slate-300 px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-500" @click="lookupOpen = false">Anuluj</button>
              <button type="submit" class="rounded-lg bg-slate-800 px-4 py-2 text-sm font-semibold text-white hover:bg-slate-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-500 focus-visible:ring-offset-2">Szukaj</button>
            </div>
          </form>
        </section>
      </div>

      <div v-if="selectedRegistration" class="fixed inset-0 z-50 flex items-end justify-center bg-slate-950/40 p-0 sm:items-center sm:p-4" @click.self="closeDialog" @keydown.esc="closeDialog">
        <section role="dialog" aria-modal="true" :aria-labelledby="'payment-dialog-title'" class="max-h-[92vh] w-full overflow-y-auto rounded-t-2xl bg-white shadow-xl sm:max-w-2xl sm:rounded-2xl">
          <header class="flex items-start justify-between gap-4 border-b border-slate-200 px-5 py-4 sm:px-6">
            <div class="min-w-0">
              <div class="flex flex-wrap items-center gap-2">
                <h3 id="payment-dialog-title" class="text-lg font-semibold text-slate-900">{{ selectedRegistration.lastName }}, {{ selectedRegistration.firstName }}</h3>
                <span class="inline-flex whitespace-nowrap rounded-full border px-2.5 py-1 text-xs font-medium" :class="statusClass(selectedRegistration)">{{ paymentStatusSummary(selectedRegistration) }}</span>
              </div>
              <p class="mt-1 font-mono text-xs text-slate-500">{{ selectedRegistration.registrationCode }}</p>
              <p v-if="selectedRegistration.status === 'REJECTED'" class="mt-1 text-xs font-medium text-amber-800">Zgłoszenie odrzucono. Możesz rozliczyć wpłaty zapisane przed zmianą statusu.</p>
              <p v-if="selectedRegistration.settlementChangedAt" class="mt-1 text-xs text-slate-500">
                {{ selectedRegistration.settled ? 'Rozliczenie zakończone' : 'Ostatnia zmiana rozliczenia' }} · {{ selectedRegistration.settlementActor }} · {{ selectedRegistration.settlementChangedAt }}<template v-if="selectedRegistration.settlementNote"> · {{ selectedRegistration.settlementNote }}</template>
              </p>
              <details v-if="selectedRegistration.settlementHistory?.length > 1" class="mt-1 text-xs">
                <summary class="cursor-pointer text-slate-600 underline">Historia rozliczenia ({{ selectedRegistration.settlementHistory.length }})</summary>
                <ol class="mt-2 space-y-1 rounded border border-slate-200 bg-slate-50 p-2">
                  <li v-for="(entry, index) in selectedRegistration.settlementHistory" :key="`settlement-${index}`">
                    {{ entry.settled ? 'Rozliczenie zakończone' : 'Rozliczenie ponownie otwarte' }} · {{ entry.actorUsername }} · {{ entry.changedAt }}<template v-if="entry.note"> · {{ entry.note }}</template>
                  </li>
                </ol>
              </details>
            </div>
            <button type="button" aria-label="Zamknij" class="rounded-lg px-2 py-1 text-xl leading-none text-slate-500 hover:bg-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-500" @click="closeDialog">×</button>
          </header>
          <div class="space-y-5 px-5 py-5 sm:px-6">
            <section aria-labelledby="payment-history-heading">
              <div class="mb-2 flex flex-wrap items-center justify-between gap-2">
                <h4 id="payment-history-heading" class="text-sm font-semibold text-slate-900">Historia wpłat i zwrotów</h4>
                <div class="flex flex-wrap gap-2">
                  <button v-if="isPaymentEligible(selectedRegistration)" type="button" class="rounded-lg bg-slate-800 px-3 py-2 text-xs font-semibold text-white hover:bg-slate-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-500 focus-visible:ring-offset-2" @click="openPaymentForm()">Dodaj wpłatę</button>
                  <button v-if="refundableTotal(selectedRegistration) > 0" type="button" class="rounded-lg border border-violet-300 bg-violet-50 px-3 py-2 text-xs font-semibold text-violet-900 hover:bg-violet-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-violet-500" @click="openRefundForm">Dodaj zwrot</button>
                </div>
              </div>
              <p v-if="!selectedRegistration.payments.length" class="rounded-lg border border-dashed border-slate-300 px-4 py-5 text-center text-sm text-slate-500">Brak zarejestrowanych wpłat.</p>
              <div v-else class="overflow-x-auto rounded-lg border border-slate-200">
                <table class="w-full min-w-[480px] text-left text-sm">
                  <thead class="bg-slate-50 text-xs text-slate-500"><tr><th class="px-3 py-2">Data</th><th class="px-3 py-2">Opis</th><th class="px-3 py-2">Metoda</th><th class="px-3 py-2 text-right">Kwota</th><th class="px-3 py-2"><span class="sr-only">Akcje</span></th></tr></thead>
                  <tbody class="divide-y divide-slate-100">
                    <tr v-for="payment in selectedRegistration.payments" :key="payment.id">
                      <td class="whitespace-nowrap px-3 py-2.5 text-slate-700">{{ formatDate(payment.date) }}</td>
                      <td class="px-3 py-2.5 text-slate-700">{{ payment.entryType === 'REFUND' ? 'Zwrot · ' : '' }}{{ payment.label || payment.note || (payment.entryType === 'REFUND' ? 'Zwrot' : 'Wpłata') }}</td>
                      <td class="px-3 py-2.5 text-slate-700">{{ payment.method }}</td>
                      <td class="whitespace-nowrap px-3 py-2.5 text-right font-medium" :class="payment.entryType === 'REFUND' ? 'text-violet-800' : 'text-slate-900'">{{ payment.entryType === 'REFUND' ? '−' : '' }}{{ formatMoney(payment.amount) }}</td>
                      <td class="px-3 py-2.5 text-right">
                        <button type="button" class="rounded px-2 py-1 text-xs font-medium text-slate-700 underline hover:bg-slate-50 focus-visible:ring-2 focus-visible:ring-slate-500" @click="openPaymentForm(payment)">Edytuj</button>
                        <details v-if="payment.history?.length" class="mt-1 text-left">
                          <summary class="cursor-pointer rounded px-2 py-1 text-xs text-slate-600 hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-500">Historia korekt ({{ payment.history.length }})</summary>
                          <ol class="mt-2 min-w-72 space-y-2 rounded-lg border border-slate-200 bg-slate-50 p-3">
                            <li v-for="(entry, index) in payment.history" :key="`${payment.id}-history-${index}`" class="space-y-1 text-xs">
                              <p class="font-medium text-slate-800">{{ entry.actor }} · {{ entry.changedAt }}</p>
                              <p class="text-slate-600">{{ entry.reason }}</p>
                              <div class="grid grid-cols-[auto_1fr] gap-x-2 text-slate-600">
                                <span>Było</span><span>{{ formatDate(entry.previous.date) }} · {{ formatMoney(entry.previous.amount) }} · {{ entry.previous.method }} · {{ entry.previous.label || 'Wpłata' }}<template v-if="entry.previous.note"> · {{ entry.previous.note }}</template></span>
                                <span>Jest</span><span>{{ formatDate(entry.current.date) }} · {{ formatMoney(entry.current.amount) }} · {{ entry.current.method }} · {{ entry.current.label || 'Wpłata' }}<template v-if="entry.current.note"> · {{ entry.current.note }}</template></span>
                              </div>
                            </li>
                          </ol>
                        </details>
                      </td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </section>

            <section v-if="selectedRegistration.discount > 0" aria-label="Przyznany rabat" class="space-y-2">
              <h4 class="text-sm font-semibold text-slate-900">Przyznany rabat</h4>
              <article class="rounded-lg border border-slate-200 bg-white p-3">
                <p class="text-sm font-semibold text-violet-800">Rabat: {{ formatMoney(selectedRegistration.discount) }}</p>
                <p v-if="latestDiscountHistoryEntry?.description" class="mt-2 text-sm text-slate-700">{{ latestDiscountHistoryEntry.description }}</p>
                <p v-if="latestDiscountHistoryEntry" class="mt-1 text-xs text-slate-500">{{ latestDiscountHistoryEntry.actor }} · {{ latestDiscountHistoryEntry.changedAt }}</p>
              </article>
            </section>
            <div class="flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 pt-4">
              <div class="flex flex-wrap gap-2">
                <button v-if="isPaymentEligible(selectedRegistration)" type="button" class="rounded-lg border border-slate-300 px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-500" @click="openDiscountForm">Edytuj rabat</button>
                <button v-if="selectedRegistration.status === 'REJECTED' && selectedRegistration.payments.length && !selectedRegistration.settled" type="button" :disabled="saving" class="rounded-lg bg-emerald-700 px-3 py-2 text-sm font-semibold text-white hover:bg-emerald-800 disabled:opacity-60" @click="settleSelectedRegistration">Oznacz jako rozliczone</button>
              </div>
              <button type="button" class="rounded-lg px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-500" @click="closeDialog">Zamknij</button>
            </div>

            <form v-if="formMode" novalidate class="space-y-4 rounded-xl border border-slate-200 bg-slate-50 p-4" @submit.prevent="formMode === 'discount' ? saveDiscount() : savePayment()">
              <div class="flex items-center justify-between gap-2">
                <h4 class="font-semibold text-slate-900">{{ formMode === 'discount' ? 'Rabat dla zgłoszenia' : formMode === 'add-refund' || formMode === 'edit-refund' ? (formMode === 'edit-refund' ? 'Edycja zwrotu' : 'Nowy zwrot') : formMode === 'edit-payment' ? 'Edycja wpłaty' : 'Nowa wpłata' }}</h4>
                <button type="button" class="rounded px-2 py-1 text-sm text-slate-600 hover:bg-slate-200 focus-visible:ring-2 focus-visible:ring-slate-500" @click="formMode = ''; formError = ''">Anuluj</button>
              </div>
              <div v-if="formMode === 'discount'" class="grid gap-3 sm:grid-cols-2">
                <label class="text-sm font-medium text-slate-700">Kwota rabatu (zł)
                  <input v-model.number="discountForm.amount" type="number" min="0" :max="selectedRegistration.fee" step="0.01" required class="mt-1 h-10 w-full rounded-lg border border-slate-300 px-3 text-sm focus:ring-2 focus:ring-slate-500" />
                </label>
                <label class="text-sm font-medium text-slate-700">Opis rabatu <span v-if="Number(discountForm.amount) !== selectedRegistration.discount" class="text-red-700">*</span>
                  <input v-model="discountForm.description" type="text" maxlength="300" :required="Number(discountForm.amount) !== selectedRegistration.discount" placeholder="Krótki opis rabatu" class="mt-1 h-10 w-full rounded-lg border border-slate-300 px-3 text-sm focus:ring-2 focus:ring-slate-500" />
                </label>
              </div>
              <div v-else class="grid gap-3 sm:grid-cols-2">
                <label class="text-sm font-medium text-slate-700">Data {{ formMode.includes('refund') ? 'zwrotu' : 'wpłaty' }}
                  <input v-model="paymentForm.date" type="date" required class="mt-1 h-10 w-full rounded-lg border border-slate-300 px-3 text-sm focus:ring-2 focus:ring-slate-500" />
                </label>
                <label class="text-sm font-medium text-slate-700">Kwota (zł)
                  <input v-model.number="paymentForm.amount" type="number" min="0" step="50" required class="mt-1 h-10 w-full rounded-lg border border-slate-300 px-3 text-sm focus:ring-2 focus:ring-slate-500" />
                  <span v-if="formMode === 'add-refund'" class="mt-1 block text-xs font-normal text-slate-500">Maksymalny zwrot: {{ formatMoney(refundableTotal(selectedRegistration)) }}.</span>
                </label>
                <label class="text-sm font-medium text-slate-700">Metoda
                  <select v-model="paymentForm.method" class="mt-1 h-10 w-full rounded-lg border border-slate-300 bg-white px-3 text-sm focus:ring-2 focus:ring-slate-500"><option>Przelew</option><option>Gotówka</option></select>
                </label>
                <label class="text-sm font-medium text-slate-700">Opis {{ formMode.includes('refund') ? 'zwrotu' : 'wpłaty' }}
                  <select v-model="paymentForm.label" required class="mt-1 h-10 w-full rounded-lg border border-slate-300 bg-white px-3 text-sm focus:ring-2 focus:ring-slate-500">
                    <option value="" disabled>Wybierz opis</option>
                    <option v-for="label in (formMode.includes('refund') ? predefinedRefundLabels : predefinedPaymentLabels)" :key="label" :value="label">{{ label }}</option>
                    <option value="CUSTOM">Własny opis</option>
                  </select>
                </label>
                <label v-if="paymentForm.label === 'CUSTOM'" class="text-sm font-medium text-slate-700">Własny opis
                  <input v-model="paymentForm.customLabel" type="text" maxlength="100" required placeholder="Wpisz opis wpłaty" class="mt-1 h-10 w-full rounded-lg border border-slate-300 px-3 text-sm focus:ring-2 focus:ring-slate-500" />
                </label>
                <label class="text-sm font-medium text-slate-700 sm:col-span-2">Uwagi <span class="font-normal text-slate-500">(opcjonalnie)</span>
                  <input v-model="paymentForm.note" type="text" maxlength="300" class="mt-1 h-10 w-full rounded-lg border border-slate-300 px-3 text-sm focus:ring-2 focus:ring-slate-500" />
                </label>
                <label v-if="formMode.startsWith('edit-')" class="text-sm font-medium text-slate-700 sm:col-span-2">Powód korekty <span class="text-red-700">*</span>
                  <input v-model="paymentForm.reason" type="text" maxlength="300" required placeholder="Krótki powód korekty" class="mt-1 h-10 w-full rounded-lg border border-slate-300 px-3 text-sm focus:ring-2 focus:ring-slate-500" />
                </label>
              </div>
              <p v-if="shouldShowDepositNotification(formMode, resolvedPaymentLabel)" role="status" class="rounded-lg border border-blue-200 bg-blue-50 px-3 py-2 text-sm text-blue-900">
                Zapisanie zaliczki spowoduje wysłanie powiadomienia e-mail.
              </p>
              <p v-if="formError" role="alert" class="text-sm text-red-700">{{ formError }}</p>
              <div class="flex justify-end">
                <button type="submit" :disabled="saving" class="rounded-lg bg-slate-800 px-4 py-2 text-sm font-semibold text-white hover:bg-slate-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-500 focus-visible:ring-offset-2 disabled:cursor-wait disabled:opacity-60">{{ saving ? 'Zapisywanie…' : formMode === 'discount' ? 'Zapisz rabat' : formMode.startsWith('edit-') ? 'Zapisz korektę' : formMode === 'add-refund' ? 'Dodaj zwrot' : 'Dodaj wpłatę' }}</button>
              </div>
            </form>
            <p v-if="demoMessage" role="status" class="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-900">{{ demoMessage }}</p>
          </div>
        </section>
      </div>
    </div>
  </main>
</template>
