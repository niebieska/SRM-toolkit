<script setup>
import { useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth.js'
import SignInForm from '../components/SignInForm.vue'
const router = useRouter(), auth = useAuthStore()
import { ref } from 'vue'
const recoveryCode = ref('')
const pendingLogin = ref(null)
function signedIn(result) {
  recoveryCode.value = result.recoveryCode
  if (recoveryCode.value) pendingLogin.value = result.response
  else { auth.login(result.response); router.replace(auth.home) }
}
function downloadRecoveryCode() {
  if (!recoveryCode.value) return
  const contents = [
    'SRM Biuro — jednorazowy kod odzyskiwania',
    '',
    recoveryCode.value,
    '',
    'Kod można wykorzystać tylko raz. Jego użycie wymaga ponownego skonfigurowania authenticatora.',
  ].join('\n')
  const url = URL.createObjectURL(new Blob([contents], { type: 'text/plain;charset=utf-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = 'srm-biuro-kod-odzyskiwania.txt'
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}
function continueToBiuro() { if (pendingLogin.value) auth.login(pendingLogin.value); pendingLogin.value = null; router.replace(auth.home) }
</script>
<template>
  <main class="flex min-h-screen items-center justify-center p-4">
    <section class="w-full max-w-md space-y-4 rounded-xl border bg-white p-6 shadow-sm">
      <h1 class="text-2xl font-semibold">Logowanie Biuro</h1>
      <p v-if="auth.sessionMessage" role="status" class="text-sm text-slate-600">{{ auth.sessionMessage }}</p>
      <div v-if="recoveryCode" class="space-y-4 rounded border border-amber-300 bg-amber-50 p-4">
        <h2 class="font-semibold">SRM Biuro — jednorazowy kod odzyskiwania</h2>
        <p class="text-sm">Pokażemy go tylko teraz. Przechowuj go poza Biurem; użycie wymaga ponownego skonfigurowania authenticatora.</p>
        <code class="block break-all rounded bg-white p-3 text-lg font-semibold">{{ recoveryCode }}</code>
        <button class="w-full rounded border border-slate-400 bg-white py-2 font-medium text-slate-800" @click="downloadRecoveryCode">Pobierz kod odzyskiwania</button>
        <button class="w-full rounded bg-slate-800 py-2 text-white" @click="continueToBiuro">Zapisano kod — przejdź do Biura</button>
      </div>
      <SignInForm v-else @signed-in="signedIn" />
    </section>
  </main>
</template>
