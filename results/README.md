# Results

Each benchmark run gets a dated directory holding the merged results table, the raw per-library
JMH JSON, and a `metadata.md` recording the exact versions, runner, and JMH configuration. The
run at the top of the table below is the current one, and [`summary.md`](summary.md) in this
directory mirrors it for quick reference. Earlier runs are kept alongside it rather than removed,
so a published figure can always be traced back to the table it came from.

Read a score relative to the JDBC baseline **within the same table**. Absolute µs/op depends on
the runner instance, so numbers are not comparable across runs, and no chart or claim mixes two:
the JDBC baseline in each table is the fixed reference for that table. To measure a change in
Storm itself, use the workflow's `baseline_ref` A/B mode, which runs two refs back to back on one
instance. The ranking within a table can depend on the processor too: the `cpu_model` input stops a
run at once on any other processor than the one it names. See
[`../METHODOLOGY.md`](../METHODOLOGY.md) for what each workload measures and the fairness rules.

| Run | Storm | Runner | Notes |
|---|---|---|---|
| [2026-12-31](2026-12-31/) | 1.18.0 (`main` @ 7c8cf393) | dedicated 4 vCPU / 16 GB, Ubuntu 26.04, AMD EPYC 7763 | current. JDBC baseline 118.5 µs/op: the same CPU model as the run below. The suite has a new workload, `manyToMany`, and every library does the same work in each workload; the metadata lists the workloads that changed |
| [2026-12-24](2026-12-24/) | 1.17.0 (`main` @ 233c34dc) | dedicated 4 vCPU / 16 GB, Ubuntu 26.04, AMD EPYC 7763 | JDBC baseline 118.1 µs/op: a slower instance and a different CPU model than the run below, so the two tables are not cell-comparable. Every library on its latest version and in the form its documentation recommends |
| [2026-09-13](2026-09-13/) | 1.14.1 (`v1.14.1` @ 15f63804) | dedicated 4 vCPU / 16 GB, Ubuntu 24.04, AMD EPYC 9V74 | JDBC baseline 101.9 µs/op: a faster instance and a different CPU model than the run below, so the two tables are not cell-comparable |
| [2026-09-03](2026-09-03/) | 1.14.0 (`v1.14.0` @ c128ac47) | dedicated 4 vCPU / 16 GB, Ubuntu 24.04, AMD EPYC 7763 | JDBC baseline 140.7 µs/op: a slower instance than the run below, so the two tables are not cell-comparable |
| [2026-07-25](2026-07-25/) | `main` @ 5556faea (1.13.0) | dedicated 4 vCPU / 16 GB, Ubuntu 24.04 | JDBC baseline 83.6 µs/op. Full table-state discipline (per-trial `VACUUM ANALYZE`, pinned statistics, sampled plan log); see metadata |

## Reproducibility

[`2026-09-03-repeat/`](2026-09-03-repeat/) is a second execution of the whole suite, unchanged, on
an equivalent instance (JDBC baseline 138.6 against 140.7 µs/op, same CPU model). It is not a
published dataset and no figure is quoted from it; it exists to measure how much of a difference
between two libraries is the libraries and how much is the run.

Individual scores move by about 1%, which is enough to reorder a close group but not enough to
change the shape of the field: a 3% band around the fastest framework sorts the twelve workloads
into the same three groups, workload for workload, in both runs. That is why published claims
state a leading group rather than a ranking inside it. See
[Measured precision](../METHODOLOGY.md#measured-precision).
