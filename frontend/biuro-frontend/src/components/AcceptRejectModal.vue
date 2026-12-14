<script setup>
import { computed, ref } from 'vue'
import { useAuthStore } from '../stores/auth'
import { updateRegistrationStatus } from '../api/registrationApi'

const props = defineProps({
  registration: {
    type: Object,
    required: true,
  },
  action: {
    type: String,
    required: true,
  },
  capacityInfo: {
    type: Object,
    default: null,
  },
  turnusName: {
    type: String,
    default: '',
  },
})

const emit = defineEmits(['close', 'updated'])

const authStore = useAuthStore()
const rejectionReason = ref('')
const selectedReasons = ref([])
const requiresDeposit = registration => registration.registrationType === 'PARTICIPANT'
  || registration.role === 'kandydat_na_animatora'
  || registration.subrole === 'kandydat_na_animatora'
const waitlistReason = ref(props.action === 'WAITLIST'
  && props.registration.status === 'ACCEPTED'
  && requiresDeposit(props.registration) ? 'NO_DEPOSIT' : 'CAPACITY')
const acceptanceEmail = ref('DEPOSIT_REQUIRED')
const loading = ref(false)
const errorMessage = ref('')
const capacityBlocked = ref(false)
const personName = computed(() => {
  const person = props.registration.payload?.person || props.registration
  return [person.firstName, person.lastName].filter(Boolean).join(' ') || 'Brak imienia i nazwiska'
})
const depositRequired = computed(() => requiresDeposit(props.registration))
const acceptedAfterDeposit = computed(() => props.action === 'ACCEPT'
  && props.registration.status === 'WAITLIST' && depositRequired.value
  && acceptanceEmail.value === 'DEPOSIT_PAID')

const otherReason = 'Inny powód'
const predefinedRejectionReasons = computed(() => [
  'Brak wolnych miejsc',
  'Niezgodność z wymaganiami turnusu',
  'Rezygnacja zgłaszającego',
  'Zgłoszenie omyłkowe',
  ...(props.registration.registrationType === 'STAFF' ? ['Brak zapotrzebowania na wybraną rolę'] : []),
  otherReason,
])
const hasOtherReason = computed(() => selectedReasons.value.includes(otherReason))
const capacityIsFull = computed(() => props.capacityInfo
  && props.capacityInfo.accepted >= props.capacityInfo.capacity)
const fullTurnusNotice = computed(() => {
  const name = props.turnusName || props.registration.turnusCode || 'Turnus'
  return `Turnus „${name}” jest zapełniony.`
})
const fullTurnusMessage = computed(() => `${fullTurnusNotice.value} Dodaj zgłoszenie na listę rezerwową.`)
const actionConfig = computed(() => {
  if (props.action === 'ACCEPT') {
    return {
      title: 'Potwierdź akceptację',
      status: 'ACCEPTED',
      buttonClasses: 'bg-green-600 hover:bg-green-700',
    }
  }
  if (props.action === 'WAITLIST') {
    return {
      title: 'Potwierdź wpisanie na listę rezerwową',
      status: 'WAITLIST',
      buttonClasses: 'bg-amber-600 hover:bg-amber-700',
    }
  }
  return {
    title: 'Potwierdź odrzucenie',
    status: 'REJECTED',
    buttonClasses: 'bg-red-600 hover:bg-red-700',
  }
})

const combinedRejectionReason = computed(() => {
  return [...selectedReasons.value.filter(reason => reason !== otherReason),
    hasOtherReason.value ? rejectionReason.value.trim() : '']
    .filter(Boolean)
    .join('; ')
})

async function confirm() {
  errorMessage.value = ''
  if (props.action === 'REJECT' && hasOtherReason.value && !rejectionReason.value.trim()) {
    errorMessage.value = 'Opisz inny powód odrzucenia'
    return
  }
  if (props.action === 'REJECT' && !combinedRejectionReason.value) {
    errorMessage.value = 'Powód odrzucenia jest wymagany'
    return
  }

  const notificationVariant = props.action === 'WAITLIST' && depositRequired.value && waitlistReason.value === 'NO_DEPOSIT'
    ? 'WAITLIST_NO_DEPOSIT'
    : acceptedAfterDeposit.value
      ? 'ACCEPTED_AFTER_DEPOSIT'
      : undefined
  const payload = {
    status: actionConfig.value.status,
    ...(props.action === 'REJECT' ? { rejectionReason: combinedRejectionReason.value } : {}),
    ...(notificationVariant ? { notificationVariant } : {}),
  }

  loading.value = true
  try {
    await updateRegistrationStatus(authStore.token, props.registration.registrationCode, payload)
    emit('updated')
    emit('close')
  } catch (error) {
    if (props.action === 'ACCEPT' && error.status === 422) {
      capacityBlocked.value = true
      errorMessage.value = fullTurnusMessage.value
    } else {
      errorMessage.value = error.message || 'Nie udało się zaktualizować statusu zgłoszenia'
    }
  } finally {
    loading.value = false
  }
}

async function addToWaitlist() {
  errorMessage.value = ''
  loading.value = true
  try {
    await updateRegistrationStatus(authStore.token, props.registration.registrationCode, { status: 'WAITLIST' })
    emit('updated')
    emit('close')
  } catch (error) {
    errorMessage.value = error.message || 'Nie udało się wpisać zgłoszenia na listę rezerwową'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="fixed inset-0 bg-black/40 flex items-center justify-center p-4">
    <div class="w-full max-w-lg bg-white rounded-xl p-5 space-y-4">
      <h2 class="text-lg font-semibold text-slate-900">
        {{ capacityBlocked ? 'Potwierdź wpisanie na listę rezerwową' : actionConfig.title }}
      </h2>
      <div class="space-y-1">
        <div class="flex flex-wrap items-center gap-2">
          <p class="min-w-0 break-words font-semibold text-slate-900">{{ personName }}</p>
          <span class="rounded-full border border-slate-300 px-2 py-0.5 text-xs font-medium text-slate-600">{{ registration.registrationType === 'STAFF' ? 'Kadra' : 'Uczestnik' }}</span>
        </div>
        <p class="break-all text-sm text-slate-500">Zgłoszenie: {{ registration.registrationCode }}</p>
      </div>

      <p v-if="action === 'ACCEPT' && capacityIsFull && !capacityBlocked" role="status"
         class="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-900">
        {{ fullTurnusNotice }}
      </p>

      <div v-if="action === 'REJECT'" class="space-y-3">
        <div class="space-y-2">
          <p class="text-sm font-medium">Powody odrzucenia</p>
          <label
            v-for="reason in predefinedRejectionReasons"
            :key="reason"
            class="flex items-start gap-2 text-sm text-slate-700"
          >
            <input
              v-model="selectedReasons"
              type="checkbox"
              :value="reason"
              class="mt-1"
            />
            <span>{{ reason }}</span>
          </label>
        </div>
        <div v-if="hasOtherReason" class="space-y-1">
          <label for="rejection-other-reason" class="block text-sm">Inny powód *</label>
          <textarea
            id="rejection-other-reason"
            v-model="rejectionReason"
            rows="2"
            class="w-full rounded border border-slate-300 px-3 py-2 text-sm"
            placeholder="Krótko opisz powód"
            required
          />
        </div>
      </div>

      <fieldset v-if="action === 'WAITLIST' && depositRequired" class="space-y-2">
        <legend class="text-sm font-medium">Powód wpisania na listę rezerwową</legend>
        <label class="flex items-start gap-2 text-sm text-slate-700">
          <input v-model="waitlistReason" type="radio" value="CAPACITY" class="mt-1" />
          <span>Brak wolnych miejsc</span>
        </label>
        <label class="flex items-start gap-2 text-sm text-slate-700">
          <input v-model="waitlistReason" type="radio" value="NO_DEPOSIT" class="mt-1" />
          <span>Brak wpłaty zaliczki</span>
        </label>
      </fieldset>

      <fieldset v-if="action === 'ACCEPT' && registration.status === 'WAITLIST' && depositRequired" class="space-y-2">
        <legend class="text-sm font-medium">Wariant wiadomości po akceptacji</legend>
        <label class="flex items-start gap-2 text-sm text-slate-700">
          <input v-model="acceptanceEmail" type="radio" value="DEPOSIT_REQUIRED" class="mt-1" />
          <span>Wyślij dane do wpłaty zaliczki</span>
        </label>
        <label class="flex items-start gap-2 text-sm text-slate-700">
          <input v-model="acceptanceEmail" type="radio" value="DEPOSIT_PAID" class="mt-1" />
          <span>Zaliczka wpłacona — wyślij potwierdzenie po wpłacie</span>
        </label>
      </fieldset>

      <p v-if="!capacityBlocked" class="rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-sm text-slate-700">
        {{ acceptedAfterDeposit
          ? 'Zgłoszenie zostanie zaakceptowane z użyciem wiadomości o potwierdzeniu po wpłacie zaliczki.'
          : action === 'ACCEPT' && registration.status === 'WAITLIST' && depositRequired
            ? 'Wiadomość będzie zawierała dane do wpłaty zaliczki oraz termin 7 dni.'
          : 'Zmiana statusu spowoduje wysłanie powiadomienia e-mail.' }}
      </p>

      <p v-if="errorMessage" :role="capacityBlocked ? 'status' : 'alert'"
         :class="capacityBlocked
           ? 'rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-900'
           : 'text-sm text-red-600'">
        {{ errorMessage }}
      </p>

      <div class="flex justify-end gap-2">
        <button class="rounded border border-slate-300 px-4 py-2" @click="emit('close')">Anuluj</button>
        <button v-if="capacityBlocked"
          class="rounded bg-amber-600 px-4 py-2 text-white hover:bg-amber-700"
          :disabled="loading"
          @click="addToWaitlist"
        >
          {{ loading ? 'Zapisywanie...' : 'Rezerwa' }}
        </button>
        <button v-else
          class="rounded text-white px-4 py-2"
          :class="actionConfig.buttonClasses"
          :disabled="loading"
          @click="confirm"
        >
          {{ loading ? 'Zapisywanie...' : 'Potwierdź' }}
        </button>
      </div>
    </div>
  </div>
</template>
