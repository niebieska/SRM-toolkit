const collator = new Intl.Collator('pl', { sensitivity: 'base', numeric: true })
export const listColumnWidthsPx = Object.freeze({
  rowNumber: 42, lastName: 140, firstName: 120, age: 48, roleLabel: 240, pesel: 125,
  address: 320, birthDate: 105, gender: 100, personPhone: 125, contactPhone: 150,
  remainingToPay: 100, email: 180, contactName: 180, guardianEmail: 180, contactRelation: 125,
  city: 125, qualifications: 220, imageConsent: 155, chronicConditionDetails: 220,
  dietaryDetails: 220, specialNeedsAndAdditionalInfo: 250, birthYear: 70, motherName: 145,
  fatherName: 145, birthSurname: 145,
})

export function listColumnWidth(key) {
  return `${listColumnWidthsPx[key] || 180}px`
}

export const availableListColumns = [
  { key: 'lastName', label: 'Nazwisko' },
  { key: 'firstName', label: 'Imię' },
  { key: 'age', label: 'Wiek' },
  { key: 'roleLabel', label: 'Rola / funkcja' },
  { key: 'pesel', label: 'PESEL' },
  { key: 'address', label: 'Adres' },
  { key: 'birthDate', label: 'Data urodzenia' },
  { key: 'gender', label: 'Płeć' },
  { key: 'personPhone', label: 'Telefon' },
  { key: 'contactPhone', label: 'Telefon rodzica / ICE' },
  { key: 'remainingToPay', label: 'Dopłata' },
  { key: 'email', label: 'E-mail osoby' },
  { key: 'contactName', label: 'Imię i nazwisko rodzica / ICE' },
  { key: 'guardianEmail', label: 'E-mail opiekuna' },
  { key: 'contactRelation', label: 'Relacja kontaktu' },
  { key: 'city', label: 'Miasto' },
  { key: 'qualifications', label: 'Uprawnienia kadry' },
  { key: 'imageConsent', label: 'Zgoda na wykorzystanie wizerunku' },
  { key: 'chronicConditionDetails', label: 'Choroby przewlekłe — szczegóły' },
  { key: 'dietaryDetails', label: 'Alergie i dieta — szczegóły' },
  { key: 'specialNeedsAndAdditionalInfo', label: 'Szczególne potrzeby / dodatkowe informacje' },
  { key: 'birthYear', label: 'Rok urodzenia' },
  { key: 'motherName', label: 'Imię matki' },
  { key: 'fatherName', label: 'Imię ojca' },
  { key: 'birthSurname', label: 'Nazwisko rodowe' },
]

const staffOnlyColumns = new Set([
  'roleLabel', 'qualifications', 'birthYear', 'motherName', 'fatherName', 'birthSurname',
])

export const customColumnGroups = [
  {
    key: 'common',
    label: 'Wspólne',
    columns: availableListColumns.filter(column => !staffOnlyColumns.has(column.key)),
  },
  {
    key: 'staff',
    label: 'Kadra',
    columns: availableListColumns.filter(column => staffOnlyColumns.has(column.key)),
  },
]

const generalColumnKeys = ['lastName', 'firstName', 'age', 'pesel', 'address', 'personPhone', 'contactPhone']
export const listColumns = availableListColumns.filter(column => generalColumnKeys.includes(column.key))

export const listViews = [
  { key: 'general', label: 'Ogólny', columns: listColumns.map(column => column.key), sortKey: 'lastName' },
  { key: 'insurance', label: 'Ubezpieczenie', columns: ['lastName', 'firstName', 'pesel'], sortKey: 'lastName' },
  { key: 'onsite', label: 'Lista na turnus', columns: ['lastName', 'firstName', 'age', 'address', 'personPhone', 'contactPhone', 'remainingToPay'], sortKey: 'lastName' },
  { key: 'custom', label: 'Własny' },
]

export function columnsForList(view, customKeys, type) {
  const definition = listViews.find(item => item.key === view) || listViews[0]
  const selected = definition.key === 'custom' ? customKeys : definition.columns
  const columns = availableListColumns.filter(column => {
    if (definition.key === 'onsite' && type === 'STAFF' && ['address', 'age'].includes(column.key)) return false
    if (staffOnlyColumns.has(column.key) && type !== 'STAFF') return false
    return selected.includes(column.key)
  })
  if (type !== 'STAFF' || !columns.length || definition.key === 'insurance' || definition.key === 'custom') return columns
  const firstName = columns.findIndex(column => column.key === 'firstName')
  const lastName = columns.findIndex(column => column.key === 'lastName')
  const namesEnd = Math.max(firstName, lastName)
  const ageIndex = columns.findIndex(column => column.key === 'age')
  const position = ageIndex >= 0 ? ageIndex + 1 : namesEnd < 0 ? Math.min(2, columns.length) : namesEnd + 1
  return [...columns.slice(0, position), { key: 'roleLabel', label: 'Rola / funkcja' }, ...columns.slice(position)]
}

export function listValue(entry, key) {
  const extra = entry.person.additionalData
  if (key === 'email' || key === 'guardianEmail') return extra?.[key] ?? null
  if (key === 'chronicConditionDetails' || key === 'dietaryDetails')
    return extra?.healthDetails?.[key] ?? null
  if (key === 'specialNeedsAndAdditionalInfo') {
    return entry.person.registrationType === 'STAFF'
      ? extra?.staffDetails?.organizationalInfo ?? null
      : extra?.healthDetails?.specialNeedsDetails ?? null
  }
  if (['motherName', 'fatherName', 'birthSurname'].includes(key))
    return extra?.staffDetails?.[key] ?? null
  if (key === 'birthYear') return entry.person.birthDate?.slice(0, 4) ?? null
  if (key === 'city') return entry.person.address?.city ?? null
  if (key === 'contactName') return [extra?.contactFirstName, extra?.contactLastName].filter(Boolean).join(' ') || null
  if (key === 'contactRelation') return contactRelation(extra)
  if (key === 'qualifications') return Array.isArray(entry.qualificationLabels) ? entry.qualificationLabels.join('; ') || null : null
  if (key === 'imageConsent') {
    if (extra?.imageConsent === true) return 'Tak'
    if (extra?.imageConsent === false) return 'Nie'
    return null
  }
  if (key === 'age') return entry.age
  if (key === 'remainingToPay') {
    if (entry.remainingToPay == null) return null
    return new Intl.NumberFormat('pl-PL', { style: 'currency', currency: 'PLN', maximumFractionDigits: 0 })
      .format(Number(entry.remainingToPay))
  }
  if (key === 'birthDate') {
    const date = entry.person.birthDate
    return date ? date.split('-').reverse().join('.') : null
  }
  if (key === 'contactPhone') return entry.person.minor ? entry.person.guardianPhone : entry.person.icePhone
  if (key === 'address') {
    const address = entry.person.address
    if (!address) return null
    const street = [address.street, address.houseNumber].filter(Boolean).join(' ')
    const city = [address.postalCode, address.city].filter(Boolean).join(' ')
    return [street, city].filter(Boolean).join(', ') || null
  }
  if (key === 'roleLabel') return [entry.roleLabel, entry.subroleLabel].filter(Boolean).join(' — ')
  if (key === 'gender') return ({ female: 'Kobieta', male: 'Mężczyzna' })[entry.person.gender] || entry.person.gender
  return entry.person[key]
}

export function genderCounts(entries) {
  return entries.reduce((counts, entry) => {
    const gender = entry.person.gender
    if (gender === 'female') counts.female++
    else if (gender === 'male') counts.male++
    return counts
  }, { female: 0, male: 0 })
}

function contactRelation(extra) {
  if (!extra?.contactRelation) return null
  const label = ({ matka: 'Matka', ojciec: 'Ojciec', opiekun_prawny: 'Opiekun prawny', inna: 'Inna' })[extra.contactRelation] || extra.contactRelation
  return extra.contactRelation === 'inna' && extra.contactRelationOther ? `${label}: ${extra.contactRelationOther}` : label
}

function compareValues(a, b, key, left, right) {
  if (key === 'age') return (left ?? 0) - (right ?? 0)
  if (key === 'remainingToPay') return Number(a.remainingToPay) - Number(b.remainingToPay)
  // ISO dates must sort chronologically, not by the Polish display format.
  if (key === 'birthDate') return collator.compare(a.person.birthDate || '', b.person.birthDate || '')
  return collator.compare(left || '', right || '')
}

export function filterAndSortList(entries, { search = '', role = '', type, sortKey = 'lastName', direction = 'asc' }) {
  const phrase = search.trim().toLocaleLowerCase('pl')
  return entries.filter(entry => {
    if (entry.person.registrationType !== type) return false
    if (type === 'STAFF' && role && entry.person.role !== role) return false
    const name = `${entry.person.firstName || ''} ${entry.person.lastName || ''}`.toLocaleLowerCase('pl')
    const reversed = `${entry.person.lastName || ''} ${entry.person.firstName || ''}`.toLocaleLowerCase('pl')
    return !phrase || name.includes(phrase) || reversed.includes(phrase)
  }).sort((a, b) => {
    const left = listValue(a, sortKey), right = listValue(b, sortKey)
    const missingLeft = left == null || left === '', missingRight = right == null || right === ''
    if (missingLeft !== missingRight) return missingLeft ? 1 : -1
    const comparison = compareValues(a, b, sortKey, left, right)
    if (comparison) return direction === 'desc' ? -comparison : comparison
    return collator.compare(a.person.lastName || '', b.person.lastName || '')
      || collator.compare(a.person.firstName || '', b.person.firstName || '')
      || collator.compare(a.person.registrationCode, b.person.registrationCode)
  })
}

export function validateTurnusLists(body, code) {
  if (!body?.turnus || body.turnus.turnusCode !== code || !Array.isArray(body.entries)) return false
  return body.entries.every(entry => {
    if (!entry?.person || !['PARTICIPANT', 'STAFF'].includes(entry.person.registrationType)) return false
    if (typeof entry.person.registrationCode !== 'string') return false
    if (typeof entry.person.minor !== 'boolean') return false
    if (entry.remainingToPay != null && (!Number.isFinite(Number(entry.remainingToPay)) || Number(entry.remainingToPay) < 0)) return false
    return entry.age == null || (Number.isInteger(entry.age) && entry.age >= 0)
  })
}
