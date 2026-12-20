<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import BiuroHeader from '../components/BiuroHeader.vue'
import PasswordInput from '../components/PasswordInput.vue'
import DiscardChangesDialog from '../components/DiscardChangesDialog.vue'
import { createDiscardConfirmation } from '../utils/discardConfirmation.js'
import { useAuthStore } from '../stores/auth.js'
import { fetchProfile } from '../api/authApi.js'
import { fetchAccounts, fetchAccountTurnuses, createAccount, updateAccount, resetAccountPassword, resetAccountMfa, fetchAccountAudit } from '../api/accountApi.js'
import { roleLabels, passwordError } from '../utils/accountAccess.js'
import { eventLabels, auditActor, auditChanges, formatAuditDate } from '../utils/accountAudit.js'
const auth = useAuthStore(), router = useRouter()
const accounts = ref([]), turnuses = ref([]), loading = ref(false), busy = ref(false)
const error = ref(''), success = ref(''), search = ref(''), selected = ref(null), original = ref('')
const password = ref(''), confirmation = ref(''), resetPassword = ref(''), resetConfirmation = ref('')
const resetOpen = ref(false), audit = ref([]), auditError = ref(''), auditLoading = ref(false)
const mfaResetDialog = ref(null)
let resolveMfaResetConfirmation = null
const form = reactive({ username: '', displayName: '', active: true, mfaEnabled: false, roles: [], turnusCodes: [], version: 0 })
const { prompt, confirm, decide } = createDiscardConfirmation()
let historySequence = 0
const filtered = computed(() => accounts.value.filter(a => `${a.username} ${a.displayName}`.toLocaleLowerCase('pl').includes(search.value.toLocaleLowerCase('pl'))))
const dirty = computed(() => selected.value !== null && (JSON.stringify(form) !== original.value || password.value || resetPassword.value))
const mfaResetDisabledReason = computed(() => {
  if (busy.value) return 'Trwa inna operacja na koncie.'
  if (loading.value) return 'Trwa ładowanie danych konta.'
  if (dirty.value) return 'Zapisz lub odrzuć zmiany konta przed resetem MFA.'
  return ''
})
const isNew = computed(() => selected.value === 'new')
function apply(account) {
  Object.assign(form, { username: account?.username || '', displayName: account?.displayName || '',
    active: account?.active ?? true, mfaEnabled: account?.mfaEnabled ?? false,
    roles: [...(account?.roles || [])], turnusCodes: [...(account?.turnusCodes || [])], version: account?.version ?? 0 })
  original.value = JSON.stringify(form)
  password.value = ''; confirmation.value = ''; resetPassword.value = ''; resetConfirmation.value = ''; resetOpen.value = false
}
function togglePasswordReset() {
  if (busy.value || loading.value) return
  if (resetOpen.value) {
    resetPassword.value = ''
    resetConfirmation.value = ''
    error.value = ''
  }
  resetOpen.value = !resetOpen.value
}
async function history() {
  const sequence = ++historySequence
  audit.value = []; auditError.value = ''
  if (!selected.value || isNew.value) { auditLoading.value = false; return }
  auditLoading.value = true
  try { const result = await fetchAccountAudit(auth.token, selected.value); if (sequence === historySequence) audit.value = result }
  catch (e) { if (sequence === historySequence) auditError.value = e.message }
  finally { if (sequence === historySequence) auditLoading.value = false }
}
async function select(account) {
  if (busy.value || loading.value || (dirty.value && !await confirm())) return
  selected.value = account?.id || 'new'; apply(account); error.value = ''; success.value = ''
  await history()
}
async function load() {
  if (loading.value || busy.value || (dirty.value && !await confirm('reload'))) return
  loading.value = true; error.value = ''
  try {
    const [rows, options] = await Promise.all([fetchAccounts(auth.token), fetchAccountTurnuses(auth.token)])
    accounts.value = rows; turnuses.value = options
    if (isNew.value) apply(null)
    else if (selected.value) {
      const row = rows.find(a => a.id === selected.value)
      if (row) apply(row)
      else selected.value = null
    }
    // Account audit is independent of account loading; it must not block MFA actions.
    void history()
  } catch (e) { error.value = e.message }
  finally { loading.value = false }
}
async function refreshOwnProfile(account, mfaChanged = false) {
  if (account.username !== auth.user?.username) return
  if (mfaChanged) {
    auth.expire(auth.token)
    await router.replace('/login')
    return
  }
  // Reset/disable of the current account revoked this very session.
  if (!account.active || account.passwordChangeRequired) { auth.expire(auth.token); return }
  const token = auth.token, sessionVersion = auth.sessionVersion, user = await fetchProfile(token)
  if (token !== auth.token || sessionVersion !== auth.sessionVersion) return
  auth.user = user
  if (!auth.isAdmin) await router.replace(auth.home)
}
async function save() {
  if (busy.value || loading.value) return
  error.value = ''; success.value = ''
  if (isNew.value && !/^[A-Za-z0-9][A-Za-z0-9._-]{2,63}$/.test(form.username)) {
    error.value = 'Login musi mieć od 3 do 64 znaków i zawierać tylko litery, cyfry, kropki, myślniki lub podkreślenia.'; return
  }
  if (!form.displayName.trim() || form.displayName.length > 150) {
    error.value = 'Wpisz nazwę użytkownika (maksymalnie 150 znaków).'; return
  }
  if (!form.roles.length) { error.value = 'Wybierz co najmniej jedną rolę.'; return }
  if (isNew.value) {
    error.value = passwordError(password.value) || (password.value !== confirmation.value ? 'Hasła muszą być takie same.' : '')
    if (error.value) return
  }
  busy.value = true
  const previousMfaEnabled = isNew.value
    ? false
    : (accounts.value.find(account => account.id === selected.value)?.mfaEnabled ?? false)
  try {
    const row = isNew.value
      ? await createAccount(auth.token, { username: form.username, displayName: form.displayName, password: password.value, roles: form.roles, turnusCodes: form.turnusCodes, mfaEnabled: form.mfaEnabled })
      : await updateAccount(auth.token, selected.value, { version: form.version, displayName: form.displayName, active: form.active, mfaEnabled: form.mfaEnabled, roles: form.roles, turnusCodes: form.turnusCodes })
    const index = accounts.value.findIndex(a => a.id === row.id)
    if (index < 0) accounts.value.push(row)
    else accounts.value[index] = row
    selected.value = row.id; apply(row)
    success.value = 'Konto zostało zapisane.'
    await refreshOwnProfile(row, previousMfaEnabled !== row.mfaEnabled)
    if (!auth.expired && auth.isAdmin) void history()
  } catch (e) { error.value = e.message }
  finally { busy.value = false }
}
function requestMfaResetConfirmation() {
  return new Promise(resolve => {
    resolveMfaResetConfirmation = resolve
    mfaResetDialog.value?.showModal()
  })
}
function finishMfaResetConfirmation(confirmed) {
  const resolve = resolveMfaResetConfirmation
  resolveMfaResetConfirmation = null
  if (mfaResetDialog.value?.open) mfaResetDialog.value.close()
  resolve?.(confirmed)
}
function cancelMfaResetConfirmation(event) {
  event.preventDefault()
  finishMfaResetConfirmation(false)
}
async function resetMfa() {
  if (mfaResetDisabledReason.value || !selected.value || isNew.value) return

  if (!await requestMfaResetConfirmation()) return
  error.value = ''; success.value = ''; busy.value = true
  try {
    const row = await resetAccountMfa(auth.token, selected.value, form.version)
    accounts.value = accounts.value.map(item => item.id === row.id ? row : item)
    apply(row); success.value = 'MFA zresetowane. Przy następnym logowaniu użytkownik ponownie skonfiguruje aplikację uwierzytelniającą.'
    await refreshOwnProfile(row, row.username === auth.user?.username)
    if (!auth.expired && auth.isAdmin) void history()
  } catch (e) { error.value = e.message }
  finally { busy.value = false }
}
async function reset() {
  if (busy.value || loading.value) return
  error.value = ''; success.value = ''
  error.value = passwordError(resetPassword.value) || (resetPassword.value !== resetConfirmation.value ? 'Hasła muszą być takie same.' : '')
  if (error.value) return
  if (JSON.stringify(form) !== original.value) { error.value = 'Najpierw zapisz lub odrzuć zmiany konta.'; return }
  busy.value = true
  try {
    const row = await resetAccountPassword(auth.token, selected.value, form.version, resetPassword.value)
    accounts.value = accounts.value.map(a => a.id === row.id ? row : a)
    apply(row); success.value = 'Hasło zresetowane. Przekaż hasło tymczasowe użytkownikowi bezpiecznym kanałem.'
    await refreshOwnProfile(row)
    if (!auth.expired && auth.isAdmin) void history()
  } catch (e) { error.value = e.message }
  finally { busy.value = false }
}
function canLeave() { return !auth.isAdmin || !auth.isAuthenticated || (!busy.value && (!dirty.value || confirm())) }
function beforeUnload(event) { if (dirty.value || busy.value) { event.preventDefault(); event.returnValue = '' } }
onBeforeRouteLeave(canLeave)
onMounted(() => { window.addEventListener('beforeunload', beforeUnload); load() })
onBeforeUnmount(() => {
  historySequence++
  decide(false)
  finishMfaResetConfirmation(false)
  window.removeEventListener('beforeunload', beforeUnload)
})
</script>
<template>
  <main class="min-h-screen p-4 md:p-8"><div class="mx-auto max-w-6xl space-y-6">
    <BiuroHeader :unsaved-changes="Boolean(dirty)" :busy="busy" :confirm-discard="confirm" />
    <header class="flex flex-wrap items-center justify-between gap-3"><h2 class="text-2xl font-semibold">Konta użytkowników</h2>
      <div class="flex gap-2"><button :disabled="loading || busy" class="rounded border px-3 py-2 disabled:opacity-50" @click="load">Wczytaj aktualne dane</button><button :disabled="loading || busy" class="rounded bg-slate-800 px-4 py-2 text-white disabled:opacity-50" @click="select(null)">Dodaj konto</button></div>
    </header>
    <p v-if="error" role="alert" class="rounded border border-red-200 bg-red-50 p-3 text-sm text-red-800">{{ error }}</p>
    <p v-if="success" role="status" class="rounded border border-emerald-200 bg-emerald-50 p-3 text-sm text-emerald-800">{{ success }}</p>
    <p v-if="loading" role="status">Wczytywanie kont…</p>
    <div class="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.4fr)]">
      <section class="overflow-hidden rounded-xl border bg-white">
        <div class="border-b p-4"><input v-model="search" aria-label="Wyszukaj konto" placeholder="Wyszukaj" class="w-full rounded border px-3 py-2" /></div>
        <ul class="divide-y"><li v-for="account in filtered" :key="account.id">
          <button :disabled="busy || loading" :aria-pressed="selected === account.id" class="w-full border-l-4 p-4 text-left hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-slate-500 disabled:opacity-50" :class="selected === account.id ? 'border-slate-800 bg-slate-100' : 'border-transparent'" @click="select(account)">
            <span class="flex flex-wrap items-center gap-2">
              <span class="min-w-0 break-words font-medium">{{ account.displayName }}</span>
              <span class="shrink-0 rounded-full border px-2 py-0.5 text-xs font-medium" :class="account.active ? 'border-slate-400 bg-slate-200 text-slate-900' : 'border-slate-200 bg-white text-slate-600'">{{ account.active ? 'Aktywne' : 'Wyłączone' }}</span>
            </span>
            <span class="mt-1 block break-all text-xs text-slate-500">Login: {{ account.username }}</span>
            <span class="mt-2 flex flex-wrap gap-1">
              <span v-for="role in account.roles" :key="role" class="rounded bg-slate-100 px-2 py-1 text-xs font-medium text-slate-700">{{ roleLabels[role] || role }}</span>
            </span>
            <span v-if="account.roles.includes('OPERATOR')" class="mt-2 block text-xs text-slate-600">Dostęp operacyjny: wszystkie turnusy</span>
            <span v-else-if="account.roles.includes('VIEWER')" class="mt-2 block text-xs text-slate-600">Przypisane turnusy: {{ account.turnusCodes?.length || 0 }}</span>
            <span v-if="account.passwordChangeRequired" class="mt-1 block text-xs text-amber-800">Wymagana zmiana hasła</span>
          </button>
        </li></ul><p v-if="!filtered.length && !loading" class="p-4 text-sm text-slate-600">Brak kont pasujących do wyszukiwania.</p>
      </section>
      <div v-if="selected" class="space-y-5">
        <section class="space-y-4 rounded-xl border bg-white p-5">
          <h3 class="text-xl font-semibold">{{ isNew ? 'Nowe konto' : 'Ustawienia konta' }}</h3>
          <form class="space-y-4" novalidate @submit.prevent="save"><fieldset :disabled="busy || loading" class="min-w-0 space-y-4">
            <label class="block text-sm">Login<input v-model="form.username" :disabled="!isNew" autocomplete="off" required minlength="3" maxlength="64" pattern="[A-Za-z0-9][A-Za-z0-9._\-]{2,63}" class="mt-1 w-full rounded border px-3 py-2 disabled:bg-slate-100" /></label>
            <label class="block text-sm">Nazwa użytkownika<input v-model="form.displayName" required maxlength="150" class="mt-1 w-full rounded border px-3 py-2" /></label>
            <label v-if="!isNew" class="flex items-center gap-2 text-sm"><input v-model="form.active" type="checkbox" />Konto aktywne</label>
            <label class="flex items-start gap-2 text-sm"><input v-model="form.mfaEnabled" type="checkbox" class="mt-1" /><span><strong>Wymagaj MFA</strong><span class="block text-xs text-slate-600">Przy włączeniu konto zostanie wylogowane. Przy następnym logowaniu użytkownik skonfiguruje aplikację uwierzytelniającą.</span></span></label>
            <p v-if="!isNew && form.mfaEnabled" class="text-xs text-slate-600">Stan konfiguracji: {{ accounts.find(a => a.id === selected)?.mfaEnrolled ? 'aplikacja uwierzytelniająca skonfigurowana' : 'wymagana konfiguracja aplikacji uwierzytelniającej' }}.</p>
            <fieldset class="space-y-2 rounded border p-3"><legend class="px-1 text-sm font-semibold">Role</legend>
              <label v-for="(label, role) in roleLabels" :key="role" class="flex items-center gap-2 text-sm"><input v-model="form.roles" :value="role" type="checkbox" />{{ label }}</label>
              <p class="text-xs text-slate-600">Administrator zarządza kontami. Operator ma pełny dostęp do obsługi turnusów i zgłoszeń. Obserwator ma dostęp do przypisanych turnusów i list.</p>
            </fieldset>
            <fieldset class="space-y-2 rounded border p-3"><legend class="px-1 text-sm font-semibold">Przypisane turnusy</legend>
              <p v-if="form.roles.includes('OPERATOR')" class="text-xs text-slate-600">Operator widzi wszystkie turnusy niezależnie od przypisań.</p>
              <p v-else-if="!form.roles.includes('VIEWER')" class="text-xs text-slate-600">Przypisania dają dostęp wyłącznie z rolą Obserwator – Podgląd list.</p>
              <div class="max-h-48 space-y-2 overflow-auto"><label v-for="turnus in turnuses" :key="turnus.turnusCode" class="flex items-start gap-2 text-sm"><input v-model="form.turnusCodes" :value="turnus.turnusCode" type="checkbox" class="mt-1" /><span>{{ turnus.turnusName }} <span class="text-xs text-slate-500">({{ turnus.turnusCode }})</span></span></label></div>
              <p v-if="!turnuses.length" class="text-sm text-slate-600">Brak zdefiniowanych turnusów.</p>
            </fieldset>
            <template v-if="isNew">
              <PasswordInput v-model="password" label="Hasło tymczasowe" autocomplete="new-password" required class="w-full rounded border px-3 py-2" />
              <PasswordInput v-model="confirmation" label="Powtórz hasło" autocomplete="new-password" required class="w-full rounded border px-3 py-2" />
              <p class="text-xs text-slate-600">Minimum 12 znaków, maksimum 72 bajty UTF-8. Użytkownik zmieni hasło przy pierwszym logowaniu. Przekaż je bezpiecznym kanałem.</p>
            </template>
            <button class="rounded bg-slate-800 px-4 py-2 text-white disabled:opacity-50" :disabled="busy || loading">{{ busy ? 'Zapisywanie…' : isNew ? 'Utwórz konto' : 'Zapisz zmiany' }}</button>
          </fieldset></form>
        </section>
        <section v-if="!isNew" class="space-y-3 rounded-xl border bg-white p-5">
          <h3 class="text-lg font-semibold">Reset hasła</h3>
          <p class="text-sm text-slate-600">Reset zakończy wszystkie sesje użytkownika i wymusi zmianę hasła. Reset własnego konta wymaga ponownego logowania.</p>
          <button type="button" :disabled="busy || loading" :aria-expanded="resetOpen" class="rounded border border-amber-300 px-4 py-2 text-amber-900 disabled:opacity-50" @click="togglePasswordReset">{{ resetOpen ? 'Anuluj' : 'Resetuj hasło' }}</button>
          <form v-if="resetOpen" class="space-y-3" novalidate @submit.prevent="reset">
            <PasswordInput v-model="resetPassword" label="Nowe hasło tymczasowe" autocomplete="new-password" required :disabled="busy" class="w-full rounded border px-3 py-2" />
            <PasswordInput v-model="resetConfirmation" label="Powtórz hasło" autocomplete="new-password" required :disabled="busy" class="w-full rounded border px-3 py-2" />
            <button :disabled="busy" class="rounded border border-red-300 px-4 py-2 text-red-800 disabled:opacity-50">{{ busy ? 'Resetowanie…' : 'Zresetuj hasło i zakończ sesje' }}</button>
          </form>
        </section>
        <section v-if="!isNew && form.mfaEnabled" class="space-y-3 rounded-xl border bg-white p-5">
          <h3 class="text-lg font-semibold">Uwierzytelnianie MFA</h3>
          <p class="text-sm text-slate-600">Reset unieważni aktywne sesje i zaufane przeglądarki. Przy następnym logowaniu użytkownik ponownie skonfiguruje aplikację uwierzytelniającą.</p>
          <button type="button" :disabled="!!mfaResetDisabledReason" :aria-describedby="mfaResetDisabledReason ? 'mfa-reset-disabled-reason' : undefined" class="rounded border border-amber-300 px-4 py-2 text-amber-900 disabled:opacity-50" @click="resetMfa">Resetuj MFA</button>
          <p v-if="mfaResetDisabledReason" id="mfa-reset-disabled-reason" role="status" class="text-sm text-amber-800">{{ mfaResetDisabledReason }}</p>
        </section>
        <section v-if="!isNew" class="space-y-3 rounded-xl border bg-white p-5">
          <h3 class="text-lg font-semibold">Historia konta</h3><p class="text-xs text-slate-500">Ostatnie 100 zdarzeń</p>
          <p v-if="auditLoading" role="status">Wczytywanie historii…</p>
          <p v-else-if="auditError" role="alert" class="text-sm text-red-700">{{ auditError }} <button class="underline" @click="history">Spróbuj ponownie</button></p>
          <ul v-else class="max-h-96 space-y-3 overflow-auto text-sm"><li v-for="entry in audit" :key="entry.id" class="border-t pt-3">
            <p class="font-medium">{{ eventLabels[entry.event] || 'Zdarzenie konta' }}</p>
            <p class="text-xs text-slate-600">{{ formatAuditDate(entry.occurredAt) }} · {{ auditActor(entry) }}</p>
            <p v-if="auditChanges(entry)" class="mt-1 break-words text-slate-600">{{ auditChanges(entry) }}</p>
          </li></ul><p v-if="!auditLoading && !auditError && !audit.length" class="text-sm text-slate-600">Brak zdarzeń.</p>
        </section>
      </div>
      <p v-else class="rounded-xl border bg-white p-5 text-slate-600">Wybierz konto lub dodaj nowe.</p>
    </div>
    <dialog ref="mfaResetDialog" aria-modal="true" aria-labelledby="mfa-reset-title" aria-describedby="mfa-reset-description" class="fixed inset-0 m-0 h-dvh max-h-none w-screen max-w-none border-0 bg-transparent p-3 backdrop:bg-black/40 sm:p-4" @cancel="cancelMfaResetConfirmation">
      <div class="flex min-h-full items-center justify-center">
        <section class="w-full max-w-md space-y-4 rounded-xl bg-white p-5 shadow-xl">
          <h2 id="mfa-reset-title" class="text-lg font-semibold text-slate-900">Potwierdź reset MFA</h2>
          <p id="mfa-reset-description" class="text-sm leading-6 text-slate-700">Reset unieważni wszystkie aktywne sesje i zaufane przeglądarki. Przy następnym logowaniu użytkownik ponownie skonfiguruje aplikację uwierzytelniającą.</p>
          <div class="flex justify-end gap-2">
            <button type="button" autofocus class="rounded-lg border border-slate-300 px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-500" @click="finishMfaResetConfirmation(false)">Anuluj</button>
            <button type="button" class="rounded-lg bg-amber-700 px-4 py-2 text-sm font-semibold text-white hover:bg-amber-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-600 focus-visible:ring-offset-2" @click="finishMfaResetConfirmation(true)">Resetuj MFA</button>
          </div>
        </section>
      </div>
    </dialog>
    <DiscardChangesDialog v-if="prompt" :kind="prompt.kind" @stay="decide(false)" @discard="decide(true)" />
  </div></main>
</template>
