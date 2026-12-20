<script setup>
import { onBeforeUnmount, ref } from 'vue'
import QRCode from 'qrcode'
import PasswordInput from './PasswordInput.vue'
import { loginRequest, setupMfaRequest, verifyMfaRequest, recoverMfaRequest } from '../api/authApi.js'
const emit = defineEmits(['signed-in', 'verification-pending'])
const username = ref(''), password = ref(''), error = ref(''), loading = ref(false)
const challengeToken = ref(''), enrollmentRequired = ref(false), setupSecret = ref(''), setupUri = ref('')
const setupQr = ref(''), setupQrError = ref(false)
const code = ref(''), recoveryCode = ref(''), useRecovery = ref(false)
const verificationPending = ref(false)
let attempt = 0
onBeforeUnmount(() => { attempt++; emit('verification-pending', false) })
async function showSetup(setup, currentAttempt) {
  if (currentAttempt !== attempt) return
  setupSecret.value = setup.secret
  setupUri.value = setup.otpauthUri
  setupQr.value = ''
  setupQrError.value = false
  try {
    const qr = await QRCode.toDataURL(setup.otpauthUri, { errorCorrectionLevel: 'M', margin: 2, width: 240 })
    if (currentAttempt === attempt && setupUri.value === setup.otpauthUri) setupQr.value = qr
  } catch {
    if (currentAttempt === attempt) setupQrError.value = true
  }
}
async function submit() {
  if (loading.value) return
  if (!username.value.trim() || !password.value) {
    error.value = 'Wpisz login i hasło.'
    return
  }
  const currentAttempt = ++attempt
  loading.value = true; error.value = ''
  try {
    const response = await loginRequest(username.value, password.value)
    if (currentAttempt !== attempt) return
    password.value = ''
    if (response.challengeToken) {
      challengeToken.value = response.challengeToken
      enrollmentRequired.value = response.enrollmentRequired
      if (enrollmentRequired.value) {
        const setup = await setupMfaRequest(challengeToken.value)
        if (currentAttempt !== attempt) return
        await showSetup(setup, currentAttempt)
      }
    } else finish(response)
  } catch (e) { if (currentAttempt === attempt) error.value = e.message }
  finally { if (currentAttempt === attempt) loading.value = false }
}
function finish(response) { emit('signed-in', { response, recoveryCode: response.recoveryCode || '' }) }
async function verify() {
  if (loading.value) return
  const currentAttempt = attempt
  loading.value = true; error.value = ''
  verificationPending.value = true
  emit('verification-pending', true)
  try {
    const response = useRecovery.value
      ? await recoverMfaRequest(challengeToken.value, recoveryCode.value.trim())
      : await verifyMfaRequest(challengeToken.value, code.value.trim())
    if (currentAttempt !== attempt) return
    verificationPending.value = false
    challengeToken.value = response.challengeToken || ''
    recoveryCode.value = ''; code.value = ''; useRecovery.value = false
    if (response.challengeToken && response.enrollmentRequired) {
      enrollmentRequired.value = true
      const setup = await setupMfaRequest(challengeToken.value)
      if (currentAttempt !== attempt) return
      await showSetup(setup, currentAttempt)
    } else if (response.token) finish(response)
  } catch (e) { if (currentAttempt === attempt) error.value = e.message }
  finally {
    if (currentAttempt === attempt) {
      verificationPending.value = false
      emit('verification-pending', false)
      loading.value = false
    }
  }
}
function cancelMfa() {
  if (verificationPending.value) return
  attempt++
  emit('verification-pending', false)
  loading.value = false
  error.value = ''
  challengeToken.value = ''; enrollmentRequired.value = false; setupSecret.value = ''; setupUri.value = ''; setupQr.value = ''
  setupQrError.value = false; code.value = ''; recoveryCode.value = ''; useRecovery.value = false
}
</script>
<template>
  <form v-if="!challengeToken" class="space-y-4" novalidate @submit.prevent="submit">
    <label class="block text-sm">Login<input v-model="username" name="username" autocomplete="username" required autofocus class="mt-1 w-full rounded border border-slate-300 px-3 py-2" /></label>
    <PasswordInput v-model="password" label="Hasło" name="password" autocomplete="current-password" required class="w-full rounded border border-slate-300 px-3 py-2" />
    <p v-if="error" role="alert" class="text-sm text-red-700">{{ error }}</p>
    <button :disabled="loading" class="w-full rounded bg-slate-800 py-2 text-white disabled:opacity-50">{{ loading ? 'Logowanie…' : 'Zaloguj' }}</button>
  </form>
  <form v-else class="space-y-4" novalidate @submit.prevent="verify">
    <template v-if="enrollmentRequired">
      <h2 class="text-lg font-semibold">Skonfiguruj authenticator</h2>
      <p class="text-sm text-slate-600">Otwórz aplikację do kodów jednorazowych, wybierz dodawanie konta i zeskanuj kod QR. Potem wpisz tutaj 6-cyfrowy kod z aplikacji.</p>
      <div v-if="setupQr" class="flex justify-center rounded-lg border border-slate-200 bg-white p-4">
        <img :src="setupQr" alt="Kod QR konfiguracji MFA dla SRM Biuro" width="240" height="240" class="h-60 w-60" />
      </div>
      <p v-else-if="setupQrError" role="alert" class="text-sm text-red-700">Nie udało się przygotować kodu QR. Użyj klucza ręcznego poniżej.</p>
      <p v-else class="text-sm text-slate-500">Przygotowuję kod QR…</p>
      <details class="text-sm text-slate-600">
        <summary class="cursor-pointer">Nie możesz zeskanować kodu? Pokaż klucz ręczny</summary>
        <p class="mt-2">W aplikacji wybierz ręczne dodanie klucza i wpisz:</p>
        <code class="mt-2 block break-all rounded bg-slate-100 p-3 font-semibold">{{ setupSecret }}</code>
      </details>
    </template>
    <template v-if="!useRecovery">
      <label class="block text-sm">Kod z authenticatora<input v-model="code" inputmode="numeric" autocomplete="one-time-code" maxlength="6" required class="mt-1 w-full rounded border border-slate-300 px-3 py-2" /></label>
      <button :disabled="loading || code.trim().length !== 6" class="w-full rounded bg-slate-800 py-2 text-white disabled:opacity-50">{{ loading ? 'Sprawdzanie…' : enrollmentRequired ? 'Potwierdź i włącz MFA' : 'Potwierdź kod' }}</button>
      <button v-if="!enrollmentRequired" type="button" class="w-full text-sm underline" @click="useRecovery = true">Użyj kodu odzyskiwania</button>
    </template>
    <template v-else>
      <label class="block text-sm">Jednorazowy kod odzyskiwania<input v-model="recoveryCode" autocomplete="off" required class="mt-1 w-full rounded border border-slate-300 px-3 py-2" /></label>
      <button :disabled="loading || !recoveryCode.trim()" class="w-full rounded bg-slate-800 py-2 text-white disabled:opacity-50">{{ loading ? 'Sprawdzanie…' : 'Odzyskaj dostęp' }}</button>
      <button type="button" class="w-full text-sm underline" @click="useRecovery = false">Wróć do kodu authenticatora</button>
    </template>
    <p v-if="error" role="alert" class="text-sm text-red-700">{{ error }}</p>
    <button type="button" :disabled="verificationPending" class="w-full text-sm text-slate-600 underline disabled:opacity-50" @click="cancelMfa">Anuluj i wróć do logowania</button>
  </form>
</template>
