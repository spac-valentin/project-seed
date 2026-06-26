# helm/

Helm charts for deploying each service. The convention is one chart per service:

```
helm/
  <service-name>/
    Chart.yaml
    values.yaml
    values-<env>.yaml   # only once the chart actually needs an env-specific override
    templates/
```

`account-service/` is the first chart. Charts reference images produced by Jib (`./gradlew :<service>:jibDockerBuild`).

`helm` comes from [shell.nix](../shell.nix) (`pkgs.kubernetes-helm`), not a system install — there's no
`.envrc`/direnv in this repo, so always invoke it via `nix-shell --run "helm ..."` (e.g.
`nix-shell --run "helm lint helm/<service>"`), never a bare `helm` or a hardcoded `/nix/store/...` path. See
[.claude/skills/deploy-local/skill.md](../.claude/skills/deploy-local/skill.md) for the full local-deploy loop.
