# Run: 2026-12-24, Storm 1.17.0

- **Date:** measured 2026-12-24
- **Storm:** `main` at commit `233c34dc`, built ahead of the release tag and resolved as `1.17.0`
- **Suite:** commit `9030031b`
- **Runner:** GitHub-hosted dedicated runner, 4 vCPU / 16 GB, Ubuntu 26.04.1, AMD EPYC 7763
- **Workflow run:** https://github.com/storm-orm/storm-benchmarks/actions/runs/51680164051
- **JDK:** OpenJDK 64-Bit Server VM 21 (21.0.13.1)
- **JMH:** 1.36 (as recorded in the raw output), average time (`avgt`), reported in µs/op; 5 forks, 5 × 2 s warmup, 5 × 3 s measurement; published score is the median of the five forks, with the fork range [fastest–slowest] alongside
- **Database:** PostgreSQL 17-alpine started by `scripts/run.sh` (one tuned container for the whole suite), pgjdbc 42.7.15, shared HikariCP pool

## Library versions

| Library | Version |
|---|---|
| Storm | 1.17.0 |
| Hibernate ORM | 7.4.18.Final |
| jOOQ | 3.21.10 |
| Exposed (DSL + DAO) | 1.6.2 |
| Ktorm | 4.2.1 |
| Jimmer | 0.12.6 |
| Kotlin | 2.5.0 |

## Files

- `summary.md` — merged results table for this run.
- `combined.json` — every library merged into one JMH-shaped array.
- `bench-<library>.json` — raw JMH output per library (each iteration, error, params, JVM info).

The workflow artifact for this run additionally carries `postgres-plans.log`, the container log
with the sampled `auto_explain` plans; it is not committed here for size, but every plan regime
behind these numbers can be verified from it.

See [`../../METHODOLOGY.md`](../../METHODOLOGY.md) for what each workload measures and the fairness rules.

## Notes

Table-state discipline: every fork runs `VACUUM ANALYZE` at trial setup, automatic statistics
collection is disabled on the container (vacuum itself stays on as a backstop), and `auto_explain`
samples 0.1% of executions into the container log. The trial-setup vacuum pays any pending table
cleanup untimed, so no fork inherits cleanup debt or stale statistics from the workload before it.

Storm was built from `main` before the 1.17.0 tag existed, at the commit named above, and the suite
resolved it as `1.17.0`.

This run landed on a slower instance than the 2026-09-13 run: the JDBC baseline measures 118.1 µs/op
against 101.9 µs/op there, +16%, on a different CPU model (AMD EPYC 7763 against 9V74). The two
tables therefore cannot be compared cell by cell, which is the standing rule for any two runs rather
than a caveat specific to this pair. Read each score against the JDBC baseline **inside this
table**; the `baseline_ref` A/B mode on one instance is the instrument for a real before/after.

The suite changed between the two runs. Every library moved to its latest version, and every query
is written in the form the documentation of its library recommends, with plain arguments. The one
change of strategy is in Jimmer: it loads the owner and the city of a pet with a join fetch, where
it loaded them through secondary queries, so its three join workloads are one statement each.
The join, projection and dynamic statements of Storm are those of the 2026-09-13 run; its keyset
query selects the key column once, where 1.14.1 selected it twice.

Every published figure and chart derives from this run alone.
