# helm/

Helm charts for deploying each service. The convention is one chart per service:

```
helm/
  <service-name>/
    Chart.yaml
    values.yaml
    values-<env>.yaml
    templates/
```

Charts are not yet present in this seed — add one when the first service is ready to deploy. Charts should reference images produced by Jib (`./gradlew :<service>:jib`).
