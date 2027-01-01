# Run: 2026-12-31, Storm 1.18.0

- **Date:** measured 2026-12-31
- **Storm:** `main` at commit `7c8cf393`, built ahead of the release tag and resolved as `1.18.0`
- **Suite:** commit `d0d329e7`
- **Runner:** GitHub-hosted dedicated runner, 4 vCPU / 16 GB, Ubuntu 26.04.1, AMD EPYC 7763
- **Workflow run:** https://github.com/storm-orm/storm-benchmarks/actions/runs/53046983206
- **JDK:** OpenJDK 64-Bit Server VM 21 (21.0.13.1)
- **JMH:** 1.36 (as recorded in the raw output), average time (`avgt`), reported in µs/op; 5 forks, 5 × 2 s warmup, 5 × 3 s measurement; published score is the median of the five forks, with the fork range [fastest–slowest] alongside
- **Database:** PostgreSQL 17-alpine started by `scripts/run.sh` (one tuned container for the whole suite), pgjdbc 42.7.15, shared HikariCP pool

## Library versions

| Library | Version |
|---|---|
| Storm | 1.18.0 |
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

Table-state discipline: every fork runs `CLUSTER` on the primary key of every table and then
`VACUUM ANALYZE` at trial setup, automatic statistics collection is disabled on the container
(vacuum itself stays on as a backstop), and `auto_explain` samples 0.1% of executions into the
container log. No fork inherits grown indexes, moved rows, cleanup debt or stale statistics from the
workload before it.

Storm was built from `main` before the 1.18.0 tag existed, at the commit named above, and the suite
resolved it as `1.18.0`.

The processor model is that of the 2026-12-24 run, and the JDBC baseline measures 118.5 µs/op, against
118.1 there. Two tables are still not compared cell by cell. Read each score against the
JDBC baseline **inside this table**; the `baseline_ref` A/B mode on one instance is the instrument for
a real before/after.

The suite changed between the two runs, so for these workloads the ratios to JDBC do not compare with
the 2026-12-24 table either:

- `manyToMany` is new, and `projection` is now called `selectedColumns`.
- `dynamic`: every library, the JDBC baseline included, now measures against tables in the same state.
- `objectGraph`: the JDBC baseline and Storm read the pets in a second query, where they used a single
  join before.
- `objectGraph` for Jimmer: a list batch size of 128 loads the pets of all owners in one statement,
  where the default of 16 took four.
- `joinWithMapping`, `keyset` and `objectGraph` for Jimmer: its fetchers now read the type of a pet, as
  every other library does.
- `updateById`: the JDBC baseline now reads the id of the city, as every other library does.
- `joinWithMapping` and `keyset` for jOOQ: flat columns, where it read a nested row.
- `objectGraph` for Exposed and Ktorm: the pets come with a second query, where they used one join.

Every published figure and chart derives from this run alone.
