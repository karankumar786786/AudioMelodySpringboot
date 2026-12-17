# Event pipeline (Kafka)

```
 app ──POST /interaction/batch──▶ coreEngine ──Avro──▶ activity.v1 ──▶ coreEngine ActivityConsumer
                                  │                                      ├─ user_history (+ total_streams)
 coreEngine (app + admin API)     │                                      ├─ song_listen_daily / song_quality_daily / song_timeline
   write change + outbox row ─────┘                                      └─ Recombee batch, Algolia partial updates
   in one transaction       outbox_events ──OutboxRelay──▶ notification.email.v1 ──▶ EmailConsumer → SMTP / SES / Resend
                                                           (retries; then pipeline.dlq.v1)
```

Everything runs inside **coreEngine**; Kafka is Aiven (SASL_SSL, SCRAM-SHA-256, Avro via the Aiven schema
registry). There are three topics, listed in [`topics.yaml`](topics.yaml) and created by hand in the Aiven console.

- **Contracts:** Avro schemas in `communication/src/main/avro`. The 8 activity schemas share
  `activity.v1` through `TopicRecordNameStrategy`; the logical event name travels in the `event-type`
  header (`Topics.physical()`). `SchemaCompatibilityTest` enforces BACKWARD compatibility against
  `communication/src/test/resources/schema-snapshots`; after a compatible change run
  `./mvnw -pl communication test -Dschemas.update=true` and commit the snapshots.
- **Outbox:** writers add an `outbox_events` row in their own transaction. After commit an in-process
  signal wakes `OutboxRelay`, which publishes and marks the row; it also sweeps at start-up and every 6 h.
  Failed rows retry 5 times, then go to `pipeline.dlq.v1`.
- **Duplicates:** every event has an `event_id`. A play is counted once because its `user_history` insert
  is keyed by it; skips are deduped in memory. Resending is always safe.
- **Switches:** `KAFKA_CONSUMERS_ENABLED` and `OUTBOX_RELAY_ENABLED` (default on). Dev and prod share the
  Aiven cluster, so turn both off on a local coreEngine once production runs on Aiven, or a laptop
  will consume production's events.

## Fresh setup

1. Create the Aiven Kafka service with the schema registry enabled, and the three topics above.
2. Put `KAFKA_BOOTSTRAP_SERVERS`, `KAFKA_SECURITY_PROTOCOL=SASL_SSL`, `KAFKA_SASL_MECHANISM=SCRAM-SHA-256`,
   `KAFKA_SASL_JAAS_CONFIG`, `SCHEMA_REGISTRY_URL`, `SCHEMA_REGISTRY_AUTH_SOURCE=USER_INFO` and
   `SCHEMA_REGISTRY_USER_INFO` in Infisical `dev` / `prod` `/core`.
3. Download the service's CA certificate to `coreEngine/certs/ca.pem` (dev, gitignored). For prod, store it
   base64-encoded in Infisical `prod` `/terraform` as `TF_VAR_kafka_ca_pem_b64`; Terraform mounts it on
   the Render core service at `/etc/secrets/ca.pem`.
