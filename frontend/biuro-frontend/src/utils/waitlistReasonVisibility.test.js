import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'

const modalSource = await readFile(new URL('../components/AcceptRejectModal.vue', import.meta.url), 'utf8')

test('waitlist reason choice is shown only when the registration requires a deposit', () => {
  assert.match(modalSource, /<fieldset v-if="action === 'WAITLIST' && depositRequired"/)
})

test('non-paying staff cannot submit the no-deposit notification variant', () => {
  assert.match(modalSource, /props\.action === 'WAITLIST' && depositRequired\.value && waitlistReason\.value === 'NO_DEPOSIT'/)
})
