---
name: deploy-local
description: >
  Deploy a service to the local OrbStack Kubernetes cluster. Use this skill when the user
  wants to deploy locally, run on OrbStack, helm install a service, test a service on the
  local cluster, or says things like "deploy local", "deploy to local", "helm install",
  "run on orbstack", "local cluster", "deploy to k8s", "local k8s", or invokes /deploy-local.
  Also trigger when an openspec task references local deployment or end-to-end verification
  on a local cluster.
---

# Local Deployment to OrbStack

Deploy a service to the local OrbStack Kubernetes cluster.

## Prerequisites

- OrbStack running with Kubernetes enabled
- `nix-shell` active (provides `helm`)
- Service has a Helm chart at `services/<service>/deploy/helm/<service>/`

## Steps

### 1. Set kubectl context to OrbStack

```bash
kubectl config use-context orbstack
```

Verify: `kubectl get nodes` should show the OrbStack node.

### 2. Build the container image with Jib

```bash
./gradlew :services:<service>:jibDockerBuild
```

This builds a local Docker image tagged `<service>:latest`.

### 3. Helm install (or upgrade)

First deploy:

```bash
helm install <service> services/<service>/deploy/helm/<service>/
```

Subsequent deploys (upgrade):

```bash
helm upgrade <service> services/<service>/deploy/helm/<service>/
```

### 4. Verify

```bash
kubectl get pods -l app.kubernetes.io/name=<service>
kubectl port-forward svc/<service> 8080:8080
curl http://localhost:8080/api/v1/hello
```

## Teardown

```bash
helm uninstall <service>
```

## Troubleshooting

- Pod not starting → `kubectl describe pod <pod-name>` + `kubectl logs <pod-name>`
- Image not found → ensure `jibDockerBuild` completed, check `docker images | grep <service>`
- Context wrong → `kubectl config get-contexts` to list, `kubectl config use-context orbstack` to switch
