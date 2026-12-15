# Registration email notifications

This document describes the current notification behavior. It distinguishes a
submission confirmation from a later message about the registration status.

## Registration submission confirmation

After a public registration is saved with status `NEW`, the application sends a
confirmation with the registration code and selected Turnus details. This confirms
receipt of the application; it does not mean the application has been accepted.

| Registration type | Recipients | Message content |
|---|---|---|
| Adult participant | Participant | Submission confirmation, registration code and Turnus details; notes that deposit instructions will follow in another message. |
| Minor participant | Guardian | Confirmation for the participant, registration code, Turnus details and the note about deposit instructions. The participant is not sent a copy. |
| Adult staff member | Staff member | Submission confirmation, registration code, Turnus details, and human-readable role/subrole labels. Deposit instructions follow only for a candidate animator. |
| Minor staff member | Staff member and guardian, as separate messages | The same confirmation, including role/subrole labels; deposit note only for a candidate animator. |

Recipient routing uses the registration's saved minor flag. For public form
submissions, that flag is calculated when the registration is submitted.

## Status notification

After a status is set to `ACCEPTED`, `WAITLIST` or `REJECTED`, Registration API
sends a message with the current status. The recipient is selected the same way
for participants and staff:

| Registration | Status-message recipient |
|---|---|
| Adult | The person listed in the registration |
| Minor | The guardian listed in the registration |

For minor staff, the submission confirmation goes to both the staff member and
guardian; a later status message goes to the guardian.

### Content by status

| Status | Message content |
|---|---|
| `NEW` | Initial status. Saving the registration sends the submission confirmation above; it is not a decision message. |
| `ACCEPTED` | First acceptance: participants and fee-bearing candidate animators receive deposit instructions with a seven-day payment period when configured; otherwise the message says instructions will follow separately. Accepting a fee-bearing registration from the waiting list sends the post-payment variant without repeating transfer details. Both paid variants mention that organizational details will be sent before the Turnus. Other staff receive the existing thank-you. |
| `WAITLIST` | The operator selects the reason. No available places keeps the existing waiting-list message; missing deposit sends the specific explanation and asks the recipient to contact the office before paying. |
| `REJECTED` | Rejection notice. The rejection reason is included when provided. |

`NEW` is not an allowed target of a status-update operation. It is listed here
because it is the initial registration status.

The post-payment variant is selected by the operator's action to accept a
registration from the waiting list. The application does not verify payment in
the Payments register. No status or database schema was added. The email footer
no longer includes the office phone; other contact details and links remain.

## Current limitations

- Email sending is best effort after the registration or status has been saved; an
  email failure does not roll back the saved data.
- The backend attempts to send a status notification after every successful
  status-update request, even if the requested status is already current. Status
  history records only actual changes. Repeating a request may therefore send
  another email, but this is not a controlled or audited resend feature.
- SMTP acceptance confirms that the configured SMTP server accepted the message
  for submission. It does not confirm delivery to the recipient's mailbox.
- Persistent notification-attempt history and operator resend controls are not
  implemented. Their agreed follow-up scope is tracked in
  [Future product backlog](Future-product-backlog.md#communication).

