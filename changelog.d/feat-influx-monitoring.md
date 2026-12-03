- **Settings → Monitoring** reports the usage of every connected source to InfluxDB v2, like PlcDock does for its
  PLCs: a point whenever a reading changes and one per heartbeat (five minutes by default) when it does not, so
  Influx draws clean curves without counting anything in VibeDock. A source is tagged with its id, so a rename keeps
  the series; suspended sources are left out. Measurement `vibedock_usage`, tags `source`, `type` and `name`, fields
  `five_hour_percent`, `week_percent`, `status`, `period` and `changed`. URL, organization, bucket, token and the
  heartbeat are set in the administration; the token is kept in `influx.json` of the data directory, and **Write
  now** reports every source once to try the settings out.
