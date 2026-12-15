import test from 'node:test'
import assert from 'node:assert/strict'
import {
  defaultAcceptanceEmail,
  notificationVariantFor,
  requiresDeposit,
  usesNoDepositWaitlistVariant,
  waitlistNotificationSummary,
} from './notificationVariant.js'

test('only participants and candidate animators require a deposit', () => {
  assert.equal(requiresDeposit({ registrationType: 'PARTICIPANT' }), true)
  assert.equal(requiresDeposit({ registrationType: 'STAFF', role: 'kandydat_na_animatora' }), true)
  assert.equal(requiresDeposit({ registrationType: 'STAFF', subrole: 'kandydat_na_animatora' }), true)
  assert.equal(requiresDeposit({ registrationType: 'STAFF', role: 'animator', subrole: 'wychowawca' }), false)
})

test('candidate animator is recognized in summary and registration detail payloads', () => {
  assert.equal(requiresDeposit({
    registrationType: 'STAFF',
    payload: { role: 'animator', subrole: 'kandydat_na_animatora' },
  }), true)
  assert.equal(requiresDeposit({
    registrationType: 'STAFF',
    payload: { staff: { role: 'animator', subrole: 'kandydat_na_animatora' } },
  }), true)
  assert.equal(requiresDeposit({
    registrationType: 'STAFF',
    role: 'animator',
    subrole: 'kandydat_na_animatora',
    payload: { role: 'animator', subrole: 'wychowawca' },
  }), true)
  assert.equal(requiresDeposit({
    registrationType: 'STAFF',
    payload: { role: 'animator', subrole: 'wychowawca' },
  }), false)
})

test('accepted paid registrations use the no-deposit waitlist variant and message', () => {
  const registration = { registrationType: 'PARTICIPANT', status: 'ACCEPTED' }
  assert.equal(usesNoDepositWaitlistVariant('WAITLIST', registration), true)
  assert.equal(notificationVariantFor({ action: 'WAITLIST', registration }), 'WAITLIST_NO_DEPOSIT')
  assert.equal(waitlistNotificationSummary('WAITLIST', registration),
    'Wariant wiadomości: lista rezerwowa — brak wpłaty zaliczki.')
})

test('new paid registrations use the standard waitlist email for lack of places', () => {
  const registration = { registrationType: 'PARTICIPANT', status: 'NEW' }
  assert.equal(usesNoDepositWaitlistVariant('WAITLIST', registration), false)
  assert.equal(notificationVariantFor({ action: 'WAITLIST', registration }), undefined)
  assert.equal(waitlistNotificationSummary('WAITLIST', registration),
    'Wariant wiadomości: lista rezerwowa — brak miejsc.')
})

test('non-paying accepted staff use the standard waitlist email', () => {
  const registration = {
    registrationType: 'STAFF', role: 'animator', subrole: 'wychowawca', status: 'ACCEPTED',
  }
  assert.equal(notificationVariantFor({ action: 'WAITLIST', registration }), undefined)
  assert.equal(waitlistNotificationSummary('WAITLIST', registration),
    'Wariant wiadomości: lista rezerwowa — brak miejsc.')
})

test('accepting from waitlist after deposit selects the after-deposit email variant', () => {
  assert.equal(defaultAcceptanceEmail('ACCEPT', {
    registrationType: 'PARTICIPANT', status: 'WAITLIST',
  }), 'DEPOSIT_PAID')
  assert.equal(notificationVariantFor({
    action: 'ACCEPT', acceptedAfterDeposit: true,
  }), 'ACCEPTED_AFTER_DEPOSIT')
  assert.equal(waitlistNotificationSummary('ACCEPT', { status: 'WAITLIST' }), undefined)
})

test('other acceptance flows default to sending the deposit instructions', () => {
  assert.equal(defaultAcceptanceEmail('ACCEPT', {
    registrationType: 'PARTICIPANT', status: 'NEW',
  }), 'DEPOSIT_REQUIRED')
  assert.equal(defaultAcceptanceEmail('ACCEPT', {
    registrationType: 'STAFF', role: 'animator', subrole: 'wychowawca', status: 'WAITLIST',
  }), 'DEPOSIT_REQUIRED')
})
