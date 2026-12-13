<script setup>
const props = defineProps({
  code: { type: String, required: true },
  continueLabel: { type: String, default: 'Zapisano kod — przejdź do Biura' },
})
const emit = defineEmits(['continue'])

function downloadRecoveryCode() {
  if (!props.code) return
  const contents = [
    'SRM Biuro — jednorazowy kod odzyskiwania',
    '',
    props.code,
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
</script>

<template>
  <section class="space-y-4 rounded border border-amber-300 bg-amber-50 p-4">
    <h2 class="font-semibold">SRM Biuro — jednorazowy kod odzyskiwania</h2>
    <p class="text-sm">Pokażemy go tylko teraz. Przechowuj go poza Biurem; użycie wymaga ponownego skonfigurowania authenticatora.</p>
    <code class="block break-all rounded bg-white p-3 text-lg font-semibold">{{ code }}</code>
    <button type="button" class="w-full rounded border border-slate-400 bg-white py-2 font-medium text-slate-800" @click="downloadRecoveryCode">Pobierz kod odzyskiwania</button>
    <button type="button" class="w-full rounded bg-slate-800 py-2 text-white" @click="emit('continue')">{{ continueLabel }}</button>
  </section>
</template>
