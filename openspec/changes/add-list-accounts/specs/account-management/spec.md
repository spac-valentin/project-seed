## ADDED Requirements

### Requirement: List accounts

The system SHALL expose `GET /api/v1/accounts` supporting optional filters `customerId`, `status`, and `currency` and Spring `Pageable` parameters (`page`, `size`, `sort`). Filters are AND-combined. Default sort is `openedAt DESC`. Default page size is `50`. Maximum page size is `200`; values above MUST be clamped server-side. The response body MUST be a Spring `Page<AccountResponse>` (or equivalent) carrying `content`, `pageable`, `totalElements`, `totalPages`, `first`, `last`, `number`, `size`, `sort`, `numberOfElements`, `empty`.

#### Scenario: Empty page when no accounts exist

- **WHEN** the client requests `GET /api/v1/accounts` against a fresh deployment
- **THEN** the system returns `200 OK` with `content: []`, `totalElements: 0`, `empty: true`

#### Scenario: Filter by customer

- **WHEN** the client requests `GET /api/v1/accounts?customerId=cust-1`
- **THEN** the system returns only accounts whose `customerId` equals `cust-1`

#### Scenario: Filter by status

- **WHEN** the client requests `GET /api/v1/accounts?status=OPEN`
- **THEN** the system returns only accounts whose `status` is `OPEN`

#### Scenario: Filters AND-combined

- **WHEN** the client requests `GET /api/v1/accounts?customerId=cust-1&status=FROZEN`
- **THEN** the system returns only accounts with `customerId=cust-1` AND `status=FROZEN`

#### Scenario: Page size clamped

- **WHEN** the client requests `GET /api/v1/accounts?size=10000`
- **THEN** the system returns at most `200` items in the page

#### Scenario: Default page size

- **WHEN** the client requests `GET /api/v1/accounts` without a `size` parameter
- **THEN** the page size is `50`

#### Scenario: Default sort

- **WHEN** the client requests `GET /api/v1/accounts` without a `sort` parameter and multiple accounts exist
- **THEN** the result is sorted by `openedAt` descending

#### Scenario: Invalid status value rejected

- **WHEN** the client requests `GET /api/v1/accounts?status=BANANA`
- **THEN** the system returns `400 Bad Request` with a descriptive error
