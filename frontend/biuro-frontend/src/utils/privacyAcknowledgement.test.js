import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  privacyAcknowledgementCopy,
  privacyAcknowledgementValidationError,
} from './privacyAcknowledgement.js'

test('privacy acknowledgement presents the agreed statement', () => {
  assert.deepEqual(privacyAcknowledgementCopy.introduction, {
    beforeLink: 'Zapoznałem/zapoznałam się z',
    linkText: 'Polityką prywatności',
    afterLink: 'i zobowiązuję się do jej przestrzegania.',
  })
  assert.deepEqual(privacyAcknowledgementCopy.paragraphs, [
    'Będę korzystać z systemu wyłącznie w granicach upoważnienia i zachowam poufność danych uczestników (także po wygaśnięciu dostępu).',
    'Dane wyeksportowane z systemu wykorzystam tylko do wykonywania powierzonych mi zadań, nie będę ich dalej kopiować ani przekazywać osobom nieupoważnionym, a po zakończeniu zadań trwale je usunę.',
    'Niezwłocznie zgłoszę organizatorowi każde naruszenie ochrony danych.',
  ])
})

test('privacy acknowledgement requires the checkbox before submit', () => {
  assert.equal(privacyAcknowledgementValidationError(false), 'To oświadczenie jest wymagane.')
  assert.equal(privacyAcknowledgementValidationError(true), '')
})
