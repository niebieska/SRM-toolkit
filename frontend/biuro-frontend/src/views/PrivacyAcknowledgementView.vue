<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import BiuroHeader from '../components/BiuroHeader.vue'
import { acceptPrivacyPolicy } from '../api/authApi.js'
import { useAuthStore } from '../stores/auth.js'
import { privacyAcknowledgementCopy, privacyAcknowledgementValidationError } from '../utils/privacyAcknowledgement.js'

const auth = useAuthStore(), router = useRouter()
const accepted = ref(false), busy = ref(false), error = ref(''), validationError = ref('')

function updateAcceptance() {
  if (accepted.value) validationError.value = ''
}

async function submit() {
  if (busy.value) return
  validationError.value = privacyAcknowledgementValidationError(accepted.value)
  if (validationError.value) return
  busy.value = true
  error.value = ''; validationError.value = ''
  const token = auth.token, sessionVersion = auth.sessionVersion
  try {
    const user = await acceptPrivacyPolicy(token)
    if (token !== auth.token || sessionVersion !== auth.sessionVersion) return
    auth.user = user
    await router.replace(auth.home)
  } catch (requestError) {
    error.value = requestError.message
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <main class="min-h-screen p-4 md:p-8">
    <div class="mx-auto max-w-4xl space-y-6">
      <BiuroHeader :busy="busy" />
      <section class="mx-auto max-w-2xl space-y-5 rounded-xl border bg-white p-6">
        <div>
          <h2 class="text-xl font-semibold">
            Oświadczenie o przestrzeganiu polityki prywatności
            <span class="text-red-700" aria-hidden="true">*</span>
          </h2>
        </div>

        <form class="space-y-4" novalidate @submit.prevent="submit">
          <label class="flex cursor-pointer items-start gap-3 rounded-lg border p-4 text-sm leading-6 text-slate-800"
            :class="validationError ? 'border-red-400 bg-red-50' : 'border-slate-200'">
            <input v-model="accepted" type="checkbox" required class="mt-1 h-4 w-4 shrink-0"
              :disabled="busy" :aria-invalid="validationError ? 'true' : undefined"
              :aria-describedby="validationError ? 'privacy-ack-error' : undefined" @change="updateAcceptance" />
            <span class="space-y-2">
              <span class="block text-justify">
                {{ privacyAcknowledgementCopy.introduction.beforeLink }}
                <a href="https://rekolekcje.scj.pl/polityka-prywatnosci/" target="_blank" rel="noopener noreferrer" class="font-medium text-blue-700 underline" @click.stop>
                  {{ privacyAcknowledgementCopy.introduction.linkText }}
                </a>
                {{ privacyAcknowledgementCopy.introduction.afterLink }}
              </span>
              <span v-for="paragraph in privacyAcknowledgementCopy.paragraphs" :key="paragraph" class="block text-justify">
                {{ paragraph }}
              </span>
            </span>
          </label>
          <p v-if="validationError" id="privacy-ack-error" role="alert" class="text-sm text-red-700">{{ validationError }}</p>
          <p v-if="error" role="alert" class="text-sm text-red-700">{{ error }}</p>
          <button type="submit" :disabled="busy" class="rounded bg-slate-800 px-4 py-2 font-medium text-white hover:bg-slate-700 disabled:opacity-50">
            {{ busy ? 'Zapisywanie…' : 'Zatwierdź oświadczenie' }}
          </button>
        </form>
      </section>
    </div>
  </main>
</template>
