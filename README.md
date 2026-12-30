# storm-benchmarks

Reproducible benchmark suite comparing [Storm](https://github.com/storm-orm/storm-framework)
against plain JDBC, Hibernate ORM, jOOQ, Exposed (DSL and DAO), Ktorm, and Jimmer on realistic
PostgreSQL workloads. JMH with Testcontainers; identical schema, data, driver, and connection
pool for every library.

The plain-JDBC column is a hand-written baseline that uses the same technique as the fastest
ORM on each workload, so a library's score minus the baseline reads as its overhead rather than
a difference in approach. The exception is jOOQ's `MULTISET` on `objectGraph`, which returns the
children as JSON: the baseline keeps to plain queries there, and reads the children with a second one.

See [METHODOLOGY.md](METHODOLOGY.md) for what is measured, the fairness rules, and how to
interpret results.

## Workloads

| Workload | Shape |
|---|---|
| `singleRowById` | One row by primary key, foreign key left as a reference |
| `joinWithMapping10/100/1000` | 10, 100, or 1000 rows over a 3-table join, object graph materialized |
| `selectedColumns` | Same join, 3 columns into a flat row type |
| `batchInsert` | 100 rows in a transaction, generated keys returned |
| `updateById` | One row read by primary key, one column changed and persisted atomically |
| `objectGraph` | 50 parents with their child collections (N+1-prone shape) |
| `manyToMany` | 50 parents with the rows a join table connects to them, none to three each |
| `keyset` | One page of 20 rows via keyset (seek) pagination, object graph materialized |
| `dynamic` | A filtered search built at runtime from a cycling set of optional predicates |
| `multiStatement` | One transaction: insert a row, obtain the persisted entity, update it (create-then-amend) |
| `graphInsert` | One transaction: write 20 owner-pet-visit graphs, ordered by the ORM or the caller |

## Running

Requirements: JDK 21, Docker.

```bash
scripts/run.sh            # full suite (~30 min), merged results in results/
scripts/run.sh --quick    # smoke run (~5 min), numbers are indicative only
./gradlew :bench-storm:jmh    # one library, self-contained
```

Each `bench-<library>` module is a standalone JMH project; `bench-common` holds the schema,
the deterministic dataset, and the container lifecycle. Results land in
`results/combined.json` and `results/summary.md`.

## Versions

Dependency versions are pinned in [`gradle/libs.versions.toml`](gradle/libs.versions.toml).

## Results

Committed runs live in [`results/`](results/): each is a dated directory with the merged table,
the raw per-library JMH JSON, and a metadata file recording the exact versions, runner, and JMH
configuration. [`results/summary.md`](results/summary.md) mirrors the latest run. The `benchmark`
GitHub Actions workflow reproduces a run on a pinned runner; run `scripts/run.sh` to produce your
own.

Read a score relative to the JDBC baseline within the same table. Absolute numbers depend on the
runner instance, so they are not comparable across runs.

## Contributing

Improvements to any implementation are welcome, in particular from users of the compared
libraries: if an implementation is not what the library's documentation recommends, that is
a bug. Please include a pointer to the documentation in question.

## License

Apache License 2.0, see [LICENSE.txt](LICENSE.txt).
