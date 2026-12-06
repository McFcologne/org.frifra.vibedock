### Monitoring

- **The usage Flux query is sorted by time.** `group(columns: ["_field"])` after the join did not guarantee rows came
  back time-ordered, so Grafana drew line segments in response order instead of chronological order (a sawtooth with
  a spurious near-vertical double spike). Replace any earlier query with the generated one in *Settings → Monitoring*.
- **A quota point is re-affirmed once per heartbeat interval even when unchanged.** A quota was written only on
  change, so a source whose reading stayed constant longer than a chart's time range had no point in it at all,
  indistinguishable from missing data.
