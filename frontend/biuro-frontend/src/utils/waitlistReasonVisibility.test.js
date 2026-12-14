import test from 'node:test'
import assert from 'node:assert/strict'
import {
  defaultWaitlistReason,
  notificationVariantFor,
  requiresDeposit,
} from './notificationVariant.js'

test('only participants and candidate animators require a deposit', () => {
  assert.equal(requiresDeposit({ registrationType: 'PARTICIPANT' }), true)
  assert.equal(requiresDeposit({ registrationType: 'STAFF', role: 'kandydat_na_animatora' }), true)
  assert.equal(requiresDeposit({ registrationType: 'STAFF', subrole: 'kandydat_na_animatora' }), true)
  assert.equal(requiresDeposit({ registrationType: 'STAFF', role: 'animator', subrole: 'wychowawca' }), false)
})

test('accepted paid registrations default to the no-deposit waitlist reason', () => {
  assert.equal(defaultWaitlistReason('WAITLIST', {
    registrationType: 'PARTICIPANT', status: 'ACCEPTED',
  }), 'NO_DEPOSIT')
})

test('new or non-paying registrations default to the capacity reason', () => {
  assert.equal(defaultWaitlistReason('WAITLIST', {
    registrationType: 'PARTICIPANT', status: 'NEW',
  }), 'CAPACITY')
  assert.equal(defaultWaitlistReason('WAITLIST', {
    registrationType: 'STAFF', role: 'animator', subrole: 'wychowawca', status: 'ACCEPTED',
  }), 'CAPACITY')
})

test('the selected reason maps to the matching status-email variant', () => {
  assert.equal(notificationVariantFor({
    action: 'WAITLIST', depositRequired: true, waitlistReason: 'NO_DEPOSIT',
  }), 'WAITLIST_NO_DEPOSIT')
  assert.equal(notificationVariantFor({
    action: 'WAITLIST', depositRequired: true, waitlistReason: 'CAPACITY',
  }), undefined)
  assert.equal(notificationVariantFor({
    action: 'WAITLIST', depositRequired: false, waitlistReason: 'NO_DEPOSIT',
  }), undefined)
  assert.equal(notificationVariantFor({
    action: 'ACCEPT', acceptedAfterDeposit: true,
  }), 'ACCEPTED_AFTER_DEPOSIT')
})
