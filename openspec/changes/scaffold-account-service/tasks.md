## 0. Skeleton

- [x] 0.1 Register `account-service` module in `settings.gradle` and create `account-service/build.gradle` with Spring Boot + Actuator dependencies
- [x] 0.2 Create `ro.vspac.accountservice.AccountServiceApplication` with `@SpringBootApplication`
- [x] 0.3 Add `account-service/src/main/resources/application.yml` (server port 8080, management port 8081, app name)
- [x] 0.4 Create `ro.vspac.accountservice.hello.HelloController` stub — `GET /api/v1/hello` mapped, body throws `UnsupportedOperationException("TODO D.1: return greeting")`
- [x] 0.5 Add `account-service/src/archTest/` source set and wire `ConventionArchTest` from the template in `config/archunit/`
- [x] 0.6 Verify `./gradlew account-service:compileJava account-service:archTest` passes

## D. Controllers & DTOs

- [x] D.1 Implement `HelloController.hello()` — return `HelloResponse("hello")` record with `200 OK`; add `HelloResponse` record in the `hello` package
- [x] D.2 Write `HelloControllerTest` (`@WebMvcTest`) — assert `GET /api/v1/hello` returns `200`, body `{"message":"hello"}`, `Content-Type: application/json`

## E. Cross-cutting

- [x] E.1 Add Helm chart skeleton at `helm/account-service/` — `Chart.yaml`, `values.yaml`, `templates/deployment.yaml`, `templates/service.yaml`, `templates/configmap.yaml` (externalise port + log-level)
- [x] E.2 Run `helm lint helm/account-service/` and `helm template helm/account-service/` — fix any errors

## Build & verify

- [ ] V.1 `./gradlew account-service:spotlessCheck account-service:checkstyleMain account-service:test account-service:archTest` — all green
- [ ] V.2 `./gradlew lintAll` — no new violations
- [ ] V.3 Deploy to local OrbStack cluster via `helm install account-service helm/account-service/`; `kubectl port-forward` to `GET /api/v1/hello` → `200 {"message":"hello"}`

## OpenSpec finalization

- [ ] F.1 `openspec status --change "scaffold-account-service"` — confirm all artifacts done
- [ ] F.2 `openspec archive --change "scaffold-account-service"` — archive the change
