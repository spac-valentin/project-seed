# hello-endpoint Specification

## Purpose
TBD - created by archiving change add-account-scaffold. Update Purpose after archive.
## Requirements
### Requirement: Hello endpoint

The system SHALL expose `GET /api/v1/hello` returning HTTP `200 OK` with content-type `application/json` and body `{"message":"Hello"}`. The endpoint MUST be side-effect-free, idempotent, and require no headers, query parameters, or request body.

#### Scenario: Hello returns greeting

- **WHEN** a client requests `GET /api/v1/hello`
- **THEN** the system returns `200 OK` with body `{"message":"Hello"}` and content-type `application/json`

#### Scenario: Method not allowed

- **WHEN** a client requests `POST /api/v1/hello`
- **THEN** the system returns `405 Method Not Allowed`

#### Scenario: Path not found

- **WHEN** a client requests `GET /api/v1/hello/anything`
- **THEN** the system returns `404 Not Found`

### Requirement: Hello endpoint OpenAPI documentation

The endpoint MUST be documented in the auto-published OpenAPI document at `/v3/api-docs` with an `@Operation` summary and an example response showing `{"message":"Hello"}`. The Swagger UI at `/swagger-ui.html` MUST render the endpoint with a working "Try it out" button.

#### Scenario: OpenAPI documents the endpoint

- **WHEN** a client requests `GET /v3/api-docs`
- **THEN** the response contains a path entry for `/api/v1/hello` with a `GET` operation, a `200` response, and an example body matching `{"message":"Hello"}`

#### Scenario: Swagger UI renders the endpoint

- **WHEN** a developer opens `/swagger-ui.html` in a browser
- **THEN** the page lists the Hello endpoint and clicking "Try it out" + "Execute" returns the same `200 OK` body

