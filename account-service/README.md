# account-service

Spring Boot 4.1 / Java 25 service for `project-seed`. Exposes a sanity-check endpoint, `GET /api/v1/hello`, and the
first real business endpoint, `GET /api/v1/accounts`, backed by Postgres, plus the Jib image build and Helm chart
needed to run it on Kubernetes.

See [openspec/changes/add-account-scaffold/specs/hello-endpoint/spec.md](../openspec/changes/add-account-scaffold/specs/hello-endpoint/spec.md),
[openspec/changes/add-account-scaffold/specs/helm-deployment/spec.md](../openspec/changes/add-account-scaffold/specs/helm-deployment/spec.md),
[openspec/changes/add-account-scaffold/design.md](../openspec/changes/add-account-scaffold/design.md),
[openspec/changes/add-list-accounts/specs/account-management/spec.md](../openspec/changes/add-list-accounts/specs/account-management/spec.md),
and [openspec/changes/add-list-accounts/design.md](../openspec/changes/add-list-accounts/design.md) for the
requirements and design decisions behind this service.

## Postgres (local dev)

`GET /api/v1/accounts` requires a Postgres database. Start one with the compose file under `local-dev/`:

```bash
docker compose -f account-service/local-dev/docker-compose.yml up -d
```

This starts Postgres 16 on `localhost:5432` with database `accountservice`, user/password `account_service`. Running
the app with the `local` Spring profile (the default — see `application-local.yml`) points at this instance.

Flyway migrations (`src/main/resources/db/migration/`) run automatically on application startup — no manual step
needed. `V001__account.sql` creates the `account` table.

### Seeding test data

There's no seed script; insert rows directly, e.g.:

```bash
docker exec -it $(docker compose -f account-service/local-dev/docker-compose.yml ps -q postgres) \
  psql -U account_service -d accountservice -c "
  INSERT INTO account (id, customer_id, currency, display_name, status, opened_at)
  VALUES (gen_random_uuid(), 'cust-1', 'USD', 'Checking', 'OPEN', now());"
```

Then:

```bash
curl http://localhost:8080/api/v1/accounts
```

## Local deployment quickstart

This loop targets any conformant local Kubernetes cluster (OrbStack, kind, minikube, etc.). Image loading is the one
step that differs by tool — OrbStack shares its image store with `docker build`/`jibDockerBuild` directly, so no
extra load step is needed there; other tools require an explicit "load image into cluster" step (e.g. `kind load
docker-image account-service:latest --name <cluster>` or `minikube image load account-service:latest`).

`helm` comes from [shell.nix](../shell.nix) (`pkgs.kubernetes-helm`), not a system install — always invoke it via
`nix-shell --run "helm ..."`, never a bare `helm` or a hardcoded `/nix/store/...` path.

1. **Build the image:**

   ```bash
   ./gradlew :account-service:jibDockerBuild
   ```

   Produces `account-service:latest` in the local Docker daemon.

2. **Load the image into the cluster** (skip for OrbStack):

   ```bash
   kind load docker-image account-service:latest --name <cluster-name>
   # or
   minikube image load account-service:latest
   ```

3. **Create the DB credentials secret** (name must match `database.passwordSecretName` in `values.yaml`):

   ```bash
   kubectl create secret generic account-service-db-credentials --from-literal=password=account_service
   ```

4. **Install the chart:**

   ```bash
   nix-shell --run "helm install account-service ../helm/account-service"
   ```

5. **Port-forward and call the endpoints:**

   ```bash
   kubectl port-forward svc/account-service 8080:8080
   curl http://localhost:8080/api/v1/hello
   # {"message":"Hello"}
   curl http://localhost:8080/api/v1/accounts
   # {"content":[],"totalElements":0,...}
   ```

## Uninstall / redeploy

Uninstall:

```bash
nix-shell --run "helm uninstall account-service"
```

Rolling redeploy after a code change (rebuild the image, then upgrade the release in place):

```bash
./gradlew :account-service:jibDockerBuild
nix-shell --run "helm upgrade account-service ../helm/account-service"
```

## API docs

- OpenAPI document: `/v3/api-docs`
- Swagger UI: `/swagger-ui.html`
