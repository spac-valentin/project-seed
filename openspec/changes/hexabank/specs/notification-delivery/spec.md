## ADDED Requirements

### Requirement: Consume transfer events from Pub/Sub
Notification-service SHALL subscribe to the `transfer-events` Pub/Sub topic and invoke the `HandleTransferEvent` inbound port for each received message. The consumer SHALL be idempotent: duplicate events with the same `eventId` SHALL be ignored.

#### Scenario: TransferCompleted event triggers notification creation
- **WHEN** a `TransferCompleted` message arrives on `transfer-events`
- **THEN** notification-service SHALL create a `Notification` record in `PENDING` state for each of the recipient's preferred channels

#### Scenario: Duplicate eventId is ignored
- **WHEN** a message with an already-processed `eventId` arrives
- **THEN** notification-service SHALL acknowledge the message without creating duplicate notifications

#### Scenario: TransferFailed event triggers failure notification
- **WHEN** a `TransferFailed` message arrives
- **THEN** notification-service SHALL create a `Notification` with type `TRANSFER_FAILED` for the recipient's preferred channels

### Requirement: Manage notification preferences
Notification-service SHALL expose a REST API for users to configure their notification preferences.

#### Scenario: Create or update preferences
- **WHEN** a client sends `PUT /api/v1/preferences/{userId}` with `{"channels":["EMAIL","SMS"],"quietHoursStart":"22:00","quietHoursEnd":"08:00","zoneId":"Europe/Bucharest","language":"ro"}`
- **THEN** the response status SHALL be `200 OK`
- **THEN** the preferences SHALL be persisted and used for subsequent notifications

#### Scenario: Retrieve preferences
- **WHEN** a client sends `GET /api/v1/preferences/{userId}`
- **THEN** the response status SHALL be `200 OK` with the stored preference record

#### Scenario: Default preferences when none configured
- **WHEN** no preference record exists for a user
- **THEN** notification-service SHALL default to `channels = ["EMAIL"]` and no quiet hours

### Requirement: Route notifications to preferred channels
Notification-service SHALL create one `Notification` per user-preferred channel for each triggering event. Quiet-hours check: if delivery time falls within the user's configured quiet window, the notification SHALL be scheduled for delivery after the quiet period ends.

#### Scenario: Multi-channel routing
- **WHEN** user prefers `["EMAIL","SMS"]` and a `TransferCompleted` event arrives
- **THEN** two `Notification` records SHALL be created — one for `EMAIL` and one for `SMS`

#### Scenario: Single-channel routing
- **WHEN** user prefers `["PUSH"]` only
- **THEN** one `Notification` record SHALL be created for `PUSH`

#### Scenario: Quiet hours — notification deferred
- **WHEN** current time falls within the user's quiet window (`quietHoursStart` to `quietHoursEnd` in user's `zoneId`)
- **THEN** the `Notification` `scheduledAt` SHALL be set to the end of the quiet period
- **THEN** the notification SHALL NOT be sent until `scheduledAt` is reached

#### Scenario: Outside quiet hours — notification sent immediately
- **WHEN** current time is outside the quiet window
- **THEN** `scheduledAt` SHALL be `null` and the notification SHALL be eligible for immediate sending

### Requirement: Send notifications via pluggable MessageSender
Notification-service SHALL invoke the `MessageSender` outbound port to deliver each `PENDING` notification. The port implementation is selected by Spring profile: `local` → `FakeMessageSender` (logs to stdout), `prod` → real adapters.

#### Scenario: FakeMessageSender logs in local profile
- **WHEN** `spring.profiles.active = local`
- **THEN** `FakeMessageSender` SHALL log the notification channel, recipient, and content at INFO level
- **THEN** the `Notification` status SHALL transition to `SENT`

#### Scenario: MessageSender failure marks notification FAILED
- **WHEN** the `MessageSender` throws an exception
- **THEN** the `Notification` status SHALL transition to `FAILED`
- **THEN** a `DeliveryAttempt` record SHALL be created with `outcome = FAILED` and the error message

#### Scenario: Successful send records DeliveryAttempt
- **WHEN** `MessageSender` returns successfully
- **THEN** a `DeliveryAttempt` record SHALL be created with `outcome = SENT` and `channel`, `attemptedAt` fields

### Requirement: Retry failed notifications with exponential backoff
A scheduled poller (`@Scheduled`) SHALL query for `FAILED` notifications with `attemptCount < 3` where the backoff delay has elapsed, and retry sending. After 3 failed attempts the notification SHALL remain `FAILED` and no further retries SHALL occur.

#### Scenario: First retry after delay
- **WHEN** a `FAILED` notification has `attemptCount = 1` and the backoff interval (2^1 * 30 s = 60 s) has elapsed
- **THEN** the retry poller SHALL attempt delivery again
- **THEN** a new `DeliveryAttempt` record SHALL be created for the retry

#### Scenario: Max attempts reached — no more retries
- **WHEN** a `FAILED` notification has `attemptCount = 3`
- **THEN** the retry poller SHALL NOT attempt further delivery
- **THEN** the notification SHALL remain in `FAILED` state permanently

#### Scenario: Retry succeeds → SENT
- **WHEN** a retry delivery attempt succeeds
- **THEN** the `Notification` status SHALL transition to `SENT`

### Requirement: Write immutable audit entries
For every event processed, notification-service SHALL write one `AuditEntry` record (append-only, no updates/deletes allowed) capturing `userId`, `eventId`, `eventType`, `notifiedAt`, and `channels`. This provides a compliance trail proving a user was notified.

#### Scenario: AuditEntry created on event processing
- **WHEN** a transfer event is processed for user Alice
- **THEN** an `AuditEntry` record SHALL be written with `userId = Alice.id`, `eventId`, `eventType`, and `notifiedAt` timestamp

#### Scenario: AuditEntry is never modified
- **WHEN** any operation occurs after the audit entry is written
- **THEN** the `AuditEntry` row SHALL remain unchanged (no UPDATE or DELETE is issued to the audit table)

### Requirement: Query notification history
Notification-service SHALL expose `GET /api/v1/notifications/{userId}` returning a list of notifications and their delivery attempts for the given user, ordered by `createdAt` descending.

#### Scenario: History returned for user
- **WHEN** a client sends `GET /api/v1/notifications/{userId}`
- **THEN** the response status SHALL be `200 OK`
- **THEN** the response body SHALL contain a list of notifications with nested `deliveryAttempts`

#### Scenario: Empty list when no notifications
- **WHEN** no notifications exist for the user
- **THEN** the response SHALL be `200 OK` with an empty array
