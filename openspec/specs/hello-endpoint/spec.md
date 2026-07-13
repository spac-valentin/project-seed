# hello-endpoint Specification

## Purpose
TBD - created by archiving change scaffold-account-service. Update Purpose after archive.
## Requirements
### Requirement: Service responds to smoke-test request
The service SHALL expose `GET /api/v1/hello` that returns HTTP `200 OK` with a JSON body `{"message":"hello"}` and `Content-Type: application/json`.

#### Scenario: Healthy service returns greeting
- **WHEN** a client sends `GET /api/v1/hello`
- **THEN** the response status SHALL be `200 OK`
- **THEN** the response body SHALL be `{"message":"hello"}`
- **THEN** the `Content-Type` header SHALL be `application/json`

#### Scenario: Endpoint is reachable through Helm-deployed Service
- **WHEN** the service is deployed via its Helm chart on the local OrbStack cluster
- **THEN** `GET /api/v1/hello` SHALL return `200 OK` with the expected body via `kubectl port-forward` or equivalent

