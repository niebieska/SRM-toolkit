const columnWidths = Object.freeze({
  rowNumber: 8, lastName: 22, firstName: 18, age: 8, roleLabel: 28, pesel: 16,
  address: 40, birthDate: 16, gender: 14, personPhone: 20, contactPhone: 22,
  remainingToPay: 16, email: 30, contactName: 28, guardianEmail: 30, contactRelation: 22,
  city: 22, qualifications: 40, imageConsent: 24, chronicConditionDetails: 40,
  dietaryDetails: 40, specialNeedsAndAdditionalInfo: 44, birthYear: 12, motherName: 22,
  fatherName: 22, birthSurname: 22,
})

export function createWorkbookSheets(model) {
  return model.sections.map(section => ({
    sheet: section.label,
    stickyRowsCount: 1,
    columns: section.columns.map(column => ({ width: columnWidths[column.key] || 24 })),
    data: [
      section.columns.map(column => ({ value: column.label, type: String, fontWeight: 'bold', backgroundColor: '#E2E8F0', wrap: true })),
      ...section.rows.map(row => row.map((value, index) => {
        if (value === '') return null
        if (['age', 'rowNumber'].includes(section.columns[index].key)) return { value, type: Number }
        return { value: String(value), type: String, format: '@', wrap: true }
      })),
    ],
  }))
}
