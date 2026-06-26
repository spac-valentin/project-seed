# account-service

Scaffold runtime for the `project-seed` mono-repo: a Spring Boot 4.1 / Java 25 service exposing a single sanity-check
endpoint, `GET /api/v1/hello`, plus the Jib image build and Helm chart needed to run it on Kubernetes.

See [openspec/changes/add-account-scaffold/specs/hello-endpoint/spec.md](../openspec/changes/add-account-scaffold/specs/hello-endpoint/spec.md),
[openspec/changes/add-account-scaffold/specs/helm-deployment/spec.md](../openspec/changes/add-account-scaffold/specs/helm-deployment/spec.md),
and [openspec/changes/add-account-scaffold/design.md](../openspec/changes/add-account-scaffold/design.md) for the
requirements and design decisions behind this scaffold.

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

3. **Install the chart:**

   ```bash
   nix-shell --run "helm install account-service ../helm/account-service"
   ```

4. **Port-forward and call the endpoint:**

   ```bash
   kubectl port-forward svc/account-service 8080:8080
   curl http://localhost:8080/api/v1/hello
   # {"message":"Hello"}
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
