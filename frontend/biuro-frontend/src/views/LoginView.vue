<script setup>
import { useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth.js'
import SignInForm from '../components/SignInForm.vue'
import RecoveryCodePanel from '../components/RecoveryCodePanel.vue'
const router = useRouter(), auth = useAuthStore()
import { ref } from 'vue'
const recoveryCode = ref('')
const pendingLogin = ref(null)
function signedIn(result) {
  recoveryCode.value = result.recoveryCode
  if (recoveryCode.value) pendingLogin.value = result.response
  else { auth.login(result.response); router.replace(auth.home) }
}
function continueToBiuro() { if (pendingLogin.value) auth.login(pendingLogin.value); pendingLogin.value = null; router.replace(auth.home) }
</script>
<template>
  <main class="flex min-h-screen items-center justify-center p-4">
    <section class="w-full max-w-md space-y-4 rounded-xl border bg-white p-6 shadow-sm">
      <h1 class="text-2xl font-semibold">Logowanie Biuro</h1>
      <p v-if="auth.sessionMessage" role="status" class="text-sm text-slate-600">{{ auth.sessionMessage }}</p>
      <RecoveryCodePanel v-if="recoveryCode" :code="recoveryCode" @continue="continueToBiuro" />
      <SignInForm v-else @signed-in="signedIn" />
    </section>
  </main>
</template>
