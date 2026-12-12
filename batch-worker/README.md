# Batch worker

By default, the worker imports XML access logs from the inbox every day at 02:00 (Vienna time).

To test the import: start the worker from the project root & copy an XML from `examples/` into the inbox.

```bash
docker compose up -d --build batch-worker
docker compose cp batch-worker/examples/access-log-sample.xml batch-worker:/batch/inbox/
```

Use `ls` to see the file in the inbox before the run and in the dated archive folder afterwards.

```bash
docker compose exec batch-worker ls -R /batch/inbox /batch/archive
```

after the run, check PostgreSQL for the three sample events. (or direct database access)

```bash
docker compose exec db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "$1"' sh \
  "SELECT * FROM external_access_logs WHERE source_system = 'partner-archive' ORDER BY event_id;"
```
