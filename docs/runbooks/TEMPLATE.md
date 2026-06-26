# Runbook: `<service-name>` on-call

> Copy this file to `docs/runbooks/<service-name>-on-call.md` and fill in each section as the service grows
> alerts worth documenting. Keep entries terse — an on-call engineer reads this at 3am, not at their desk.

## Alerts

One entry per alert. Add entries as alerting thresholds are introduced (usually alongside the metric they
watch) — don't pre-fill speculative alerts.

### `<metric.name.gauge> <condition>`

- **Meaning:** what this alert firing actually indicates.
- **Triage:** the first 1-3 things to check, in order.
- **Mitigation:** what to do once the cause is confirmed.
- **Escalation:** when to page someone else / open an incident, if applicable.

## Dashboards

Links to the Grafana/observability dashboards relevant to this service, if any exist.

## Common operational tasks

- Rolling redeploy: see the service's own `README.md` (`helm upgrade ...`).
- Rollback: `helm rollback <release> <revision>`.

## Incident history

Optional — link past incidents/postmortems involving this service, newest first.
