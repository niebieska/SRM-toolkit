export const privacyAcknowledgementCopy = Object.freeze({
  introduction: Object.freeze({
    beforeLink: 'Zapoznałem/zapoznałam się z',
    linkText: 'Polityką prywatności',
    afterLink: 'i zobowiązuję się do jej przestrzegania.',
  }),
  paragraphs: Object.freeze([
    'Będę korzystać z systemu wyłącznie w granicach upoważnienia i zachowam poufność danych uczestników (także po wygaśnięciu dostępu).',
    'Dane wyeksportowane z systemu wykorzystam tylko do wykonywania powierzonych mi zadań, nie będę ich dalej kopiować ani przekazywać osobom nieupoważnionym, a po zakończeniu zadań trwale je usunę.',
    'Niezwłocznie zgłoszę organizatorowi każde naruszenie ochrony danych.',
  ]),
})

export function privacyAcknowledgementValidationError(accepted) {
  return accepted ? '' : 'To oświadczenie jest wymagane.'
}
