<script setup>
import { computed, ref, useId, watch } from 'vue'

defineOptions({ inheritAttrs: false })

const props = defineProps({
  label: { type: String, required: true },
  modelValue: { type: String, default: '' },
})
const emit = defineEmits(['update:modelValue'])
const inputId = useId()
const visible = ref(false)
const inputType = computed(() => visible.value ? 'text' : 'password')
const toggleLabel = computed(() => visible.value ? 'Ukryj hasło' : 'Pokaż hasło')

function toggleVisibility() {
  visible.value = !visible.value
}

watch(() => props.modelValue, value => {
  if (!value) visible.value = false
})
</script>

<template>
  <div class="space-y-1">
    <label :for="inputId" class="block text-sm">{{ label }}</label>
    <span class="relative block">
      <input
        v-bind="$attrs"
        :id="inputId"
        :value="modelValue"
        :type="inputType"
        class="pr-10"
        @input="emit('update:modelValue', $event.target.value)"
      />
      <button
        type="button"
        class="absolute inset-y-0 right-0 inline-flex items-center px-3 text-slate-500 hover:text-slate-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-slate-500 disabled:opacity-50"
        :aria-label="toggleLabel"
        :aria-pressed="visible"
        :disabled="$attrs.disabled"
        @click="toggleVisibility"
      >
        <svg v-if="visible" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" class="h-5 w-5" aria-hidden="true">
          <path stroke-linecap="round" stroke-linejoin="round" d="M3 3l18 18M10.6 10.6a2 2 0 002.8 2.8M9.9 5.2A10.7 10.7 0 0112 5c5 0 8.5 4.5 9.5 7-.4 1.1-1.3 2.5-2.7 3.8M6.2 6.2C3.9 7.6 2.7 9.8 2.5 12c.5 1.4 3.9 7 9.5 7 1.2 0 2.3-.2 3.3-.6" />
        </svg>
        <svg v-else viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" class="h-5 w-5" aria-hidden="true">
          <path stroke-linecap="round" stroke-linejoin="round" d="M2.5 12S6 5 12 5s9.5 7 9.5 7-3.5 7-9.5 7-9.5-7-9.5-7z" />
          <circle cx="12" cy="12" r="2.5" />
        </svg>
      </button>
    </span>
  </div>
</template>
