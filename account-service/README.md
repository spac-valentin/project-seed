# account-service

Scaffold runtime for the project-seed mono-repo. Exposes a sanity-check endpoint
at `GET /api/v1/hello` and serves as the base for upcoming account/ledger capabilities.

## Local deployment

### Prerequisites

- Java 25
- Gradle (wrapper included)
- Docker (for Jib image build)
- A local Kubernetes cluster (OrbStack, minikube, kind, etc.)
- Helm 3

### Build and deploy

```bash
# 1. Build the container image into the local Docker daemon
./gradlew :account-service:jibDockerBuild

# 2. Load the image into your local cluster (if needed — OrbStack shares the
#    Docker daemon automatically; minikube/kind may require an explicit load step)

# 3. Install the Helm chart
helm install account-service ./helm/account-service

# 4. Port-forward to the service
kubectl port-forward svc/account-service 8080:8080

# 5. Verify
curl http://localhost:8080/api/v1/hello
# → {"message":"Hello"}
```

### Uninstall

```bash
helm uninstall account-service
```

### Rolling redeploy

After rebuilding the image:

```bash
./gradlew :account-service:jibDockerBuild
helm upgrade account-service ./helm/account-service
```

## API documentation

- OpenAPI spec: `/v3/api-docs`
- Swagger UI: `/swagger-ui.html`

## Related

- [Hello endpoint spec](../openspec/changes/add-account-scaffold/specs/hello-endpoint/spec.md)
- [Helm deployment spec](../openspec/changes/add-account-scaffold/specs/helm-deployment/spec.md)
- [Design](../openspec/changes/add-account-scaffold/design.md)
