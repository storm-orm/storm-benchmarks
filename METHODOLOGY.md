# Methodology

This document describes what the suite measures, how it measures it, and the rules every
implementation follows, so that anyone can rerun the suite and verify published numbers.

## What is measured

Each benchmark measures the end-to-end latency of a database operation as an application
would issue it: building the query, executing it over JDBC against a local PostgreSQL
instance, and materializing the result into objects. With the database on the same host and
tuned for low variance, differences between libraries reflect their client-side overhead:
query construction, statement handling, and row-to-object mapping.

What this suite does not measure: PostgreSQL server performance, network latency beyond the
local loopback, connection acquisition under contention, or multi-threaded scaling. Numbers
are not transferable to other workloads; they compare libraries under identical conditions.

## Libraries

| Library | Language | Access style |
|---|---|---|
| JDBC | Java | Hand-written SQL and mapping (baseline) |
| Storm | Kotlin | Repositories, metamodel DSL, projections |
| Hibernate ORM | Java | JPA entities, HQL, session per operation |
| jOOQ | Java | Generated classes, type-safe DSL |
| Exposed | Kotlin | SQL DSL mapped to data classes |
| Exposed DAO | Kotlin | DAO entities (entity cache, lazy references, `with(...)` eager loading) |
| Ktorm | Kotlin | Entity sequence API with reference bindings, SQL DSL for selected columns |
| Jimmer | Java | Entity interfaces, object fetchers |

Exposed appears twice because its two APIs have different performance characteristics and
both are in wide use: the SQL DSL maps rows directly, while the DAO layer adds an entity
cache and lazy references. The DAO module drops to the DSL for the `selectedColumns` workload,
as DAO applications do.

Storm, Exposed, and Ktorm are benchmarked through their Kotlin APIs, which are their primary
interfaces. Storm's Java API is not part of the suite: the measured work is dominated by JDBC
interaction and mapping, which both languages drive through the same runtime.

Ktorm is benchmarked through its entity sequence API, its recommended interface for entity
work: reference bindings drive the join and nested materialization for the read workloads,
and it drops to the SQL DSL for the flat rows, as its documentation shows. The batch
workloads use `bulkInsertReturning` from `ktorm-support-postgresql`, Ktorm's documented API for
multi-row `INSERT ... RETURNING` on PostgreSQL, so the generated keys come back with the
statement. (Core Ktorm's `batchInsert` returns affected-row counts only; on databases without
the support module's bulk API, key retrieval would fall back to one insert per row.)

Exact dependency versions are pinned in `gradle/libs.versions.toml`.

## Fairness rules

1. Every library runs against the same schema, the same deterministically generated data,
   the same PostgreSQL instance, the same JDBC driver, and an identical HikariCP pool.
2. Every library gets the most performant solution its ecosystem documents for the
   workload. Database-specific solutions are allowed when they come through the library's
   own modules or configuration; the benchmark code itself stays within the library's API,
   and the JDBC driver and database run stock, identically for everyone: the suite measures
   how the ORM performs when the ORM is configured, not what driver tuning can paper over. An optimization qualifies only if it passes three tests: it is
   documented, it is what production guidance for that library actually recommends, and it
   carries no semantic penalty for the workload it touches. Best practice takes precedence
   over raw speed: a trick a well-informed production team would not ship does not qualify.
   No library is forced through another library's access pattern.
   Within these tests the code takes the form most users of the library write, as its documentation shows it.
   Where the two differ, the faster documented form stays, and the table below names it.
   The Java modules run plain Java, without Lombok. The Hibernate entities are also there in a Lombok form
   (`bench-hibernate/src/lombok`), which is compiled and not measured.
   The queries of Hibernate, jOOQ, Jimmer and JDBC are also there in Kotlin (`kotlin-forms`): a test runs them with
   the checks of the suite, and they are not measured.
3. Every library maps a table with one entity, which all workloads use. A type that any query on
   the table can return, such as an owner with its pets, counts as model code for every library
   that declares one. The row of `selectedColumns` and `dynamic`, `PetRow`, maps no table: it is declared
   with these queries and counts as query code. Jimmer returns its own `Tuple3` there and declares no row
   type: its `@TypedTuple` does not accept a Java record in the version used.
4. Libraries are free to use their natural mechanism for a workload. Hibernate uses
   `join fetch`, jOOQ uses `MULTISET` for the pets of an owner, Jimmer uses object fetchers that join the references
   and load a collection with one batched query, Exposed DAO loads references with batched
   queries, and Storm joins the references and loads a list with one batched query. The JDBC
   baseline takes the technique of the fastest of them in plain SQL, without the JSON of
   `MULTISET`. Query counts therefore differ per library; they are listed per workload below.
5. Applications of rule 2 are tracked in the table below and noted with the workloads they
   touch.
6. Result shapes are equivalent across libraries per workload: the same rows, the same
   materialized fields. A sanity check runs every workload once per trial and fails the
   benchmark if the row counts are wrong, or if a pet comes without its type or an owner
   without the city that the workload asks for.

### Optimizations applied

Every entry passes the three tests of rule 2. Storm runs unconfigured
(`ORMTemplate.of(dataSource)`) with the `storm-postgresql` dialect module. Its row in the table is part of the
model in the code, not a setting of the ORM. Its fast paths
(updates of the changed columns, multi-row RETURNING batches, the literal scroll limit, the
write-set dependency ordering) are defaults, not settings.

| Scope | Optimization | Effect |
|---|---|---|
| Everyone | Sequence-fed primary keys on the insert-target tables | No library loses JDBC batching to an identity column; Hibernate's pooled generator (`allocationSize = 50`) allocates ids client-side. |
| Storm | `@Projected(joined = true)` on the specialties of a vet in `manyToMany` | The lists come with the statement of the vets; without it they are read by a second one. |
| Hibernate | `@DynamicUpdate` on the owner entity | Writes only the changed column. |
| Hibernate | HQL `limit 20`, a literal | PostgreSQL caches the generic plan for the keyset join instead of replanning it per call. |
| jOOQ | `limit(DSL.inline(20))` | The same plan-cache effect on the keyset query. |
| jOOQ | Flat columns and `Records.mapping` in `joinWithMapping` and `keyset` | A nested `row(...)` arrives from PostgreSQL as one composite value in text form, which jOOQ parses for every row; flat columns are read from the result set directly. |
| jOOQ | One left join, grouped by the vet, in `manyToMany` | jOOQ [advises](https://blog.jooq.org/the-performance-of-various-to-many-nesting-algorithms/) `MULTISET` where a nested loop join would do, and care where a hash join is better. Here PostgreSQL runs a hash join with the specialties for every vet. In `objectGraph`, where the subquery reads one index range, `MULTISET` is the fastest form and stays. |
| Exposed | Two queries in `objectGraph` | The owners with their city, then the pets of all of them: one join repeats the owner and the city for every pet. |
| Exposed, Exposed DAO (graph insert) | `batchInsert(..., useMultiRowValues = true)` | One multi-row `INSERT ... RETURNING` per batch; the default sends one statement per row in a JDBC batch. |
| Ktorm | Two entity sequences in `objectGraph` | The owners with their city, then the pets with `withReferences = false`; one join creates an owner and a city entity for every pet. |
| Ktorm | `select(Vets.columns + Specialties.columns)` in `manyToMany` | Ktorm finds a named column by its label, and a column of a `select *` by the names of its table and column, for every value. |
| Ktorm | `bulkInsertReturning` from `ktorm-support-postgresql` | One multi-row `INSERT ... RETURNING` per batch; core Ktorm would retrieve keys row by row. |
| Jimmer | `ReferenceFetchType.JOIN_ALWAYS` on the owner and city of a fetcher | The references come with the main query; the default loads each with a separate batched query. |
| Jimmer | `setDefaultListBatchSize(128)` | The lists of up to 128 parents come with one statement; the default of 16 takes four for the 50 owners or vets of a city. |
| Jimmer | `setConstraintViolationTranslatable(false)` | Removes the SAVEPOINT / RELEASE pair around each save command; constraint violations surface as raw exceptions, which these workloads never read. |

These documented options were measured as well and are not used, because they change nothing beyond the
measured precision of the suite or cost time:

| Library | Option | Result |
|---|---|---|
| Hibernate | `setReadOnly(true)` on the queries | Level. |
| Hibernate | Entities enhanced at build time, for dirty tracking without snapshots | Level. |
| Hibernate | `StatelessSession` | Level for the reads. `insertMultiple` is a few percent faster for the batch, but only with references to the pets that exist before the call, since a stateless session has no `getReference`. |
| Hibernate | Subselect or batch fetching for the collections | Slower than `join fetch`, which its documentation prefers too. |
| jOOQ | `MULTISET_AGG`, or `MULTISET` as JSON instead of JSONB, in `manyToMany` | Faster than the default `MULTISET`, slower than the left join. |
| jOOQ | One join or two queries in `objectGraph` | Slower than `MULTISET`. |

Exposed DAO can also fill its entity cache from the rows of one join (`wrapRow`), which was faster than `with(...)` up to
100 rows and slower at 1,000. Its documentation shows `with(...)` for loading references, so that form stays. The `batchInsert` of the SQL DSL is faster
for the 100 rows of `batchInsert` than new entities that flush together. The documentation of the DAO shows the entities for a batch, so
that form stays too. In `graphInsert` the entities do not flush together: each pet needs the key of its owner, and each visit
that of its pet, so 20 graphs built one by one take 60 single-row inserts. There Exposed DAO uses the `batchInsert` of the SQL DSL.

## Environment

- **Harness**: JMH 1.36. `Mode.AverageTime` in microseconds, 5 forks, 5 warmup iterations
  of 2 s, 5 measurement iterations of 3 s, single thread. The `--quick` profile (1 fork,
  2 x 1 s warmup, 3 x 1 s measurement) exists for smoke testing only; quick numbers are not
  publishable. Two further profiles: `--sample` switches to `Mode.SampleTime` and reports
  p50/p99 latency percentiles instead of averages (tail behavior differs from means when
  allocation and GC profiles differ), and `--threads N` runs every benchmark with N
  concurrent threads against the shared pool.
- **Database**: PostgreSQL 17 (alpine image) in Docker with a tmpfs data directory and
  `fsync=off`, `synchronous_commit=off`, `full_page_writes=off`, `shared_buffers=256MB`.
  These settings trade durability for run-to-run stability, identically for every library.
- **Planner statistics and table state**: every fork runs `CLUSTER` on the primary key of every
  table and then `VACUUM ANALYZE` at trial setup, so every library measures against the same
  tables, indexes and statistics regardless of which workloads ran before it. Deleting the rows a
  write workload inserted is not enough: the indexes keep the size they grew to and updated rows
  stay on other pages, so the planner chooses another plan for the same statement. Results up to
  2026-12-24 ran `VACUUM ANALYZE` only. The JDBC baseline ran `dynamic` before the first
  `graphInsert` and every library after it, so the gap to the baseline on that workload is too
  wide in those results. The statistics refresh matters because automatic statistics
  collection is disabled on the container (`autovacuum_analyze_threshold` set unreachably
  high; autovacuum's vacuum stays on as a backstop): the write workloads churn enough rows
  that an autovacuum `ANALYZE` landing mid-suite can flip cached prepared plans between the
  custom and generic regime, moving join-heavy workloads by 2x between otherwise identical
  runs. The container also loads `auto_explain` at a 0.1% sample rate, so the plans actually
  used land in the container log (`results/postgres-plans.log`, part of the CI artifacts) and
  each run's plan regimes can be verified after the fact.
- **Connections**: one HikariCP pool per fork, 10 connections, default isolation.
  Benchmarks run single-threaded, so pool contention is not a factor.
- **Container lifecycle**: `scripts/run.sh` starts one container for the whole suite and
  runs the library modules sequentially. A standalone `:bench-<lib>:jmh` invocation starts
  its own Testcontainers instance instead.
- **JDK**: 21 (the minimum both Storm and current Hibernate support).

## Schema and dataset

PetClinic-style domain: `city` (100 rows), `owner` (5,000; 50 per city), `pet_type` (6),
`pet` (10,000; 2 per owner), `visit` (30,000; 3 per pet), `vet` (5,000; 50 per city),
`specialty` (20) and the join table `vet_specialty` (7,300; none to three per vet, 73 per
city), whose primary key is its two foreign keys. All foreign keys are indexed.
Data is generated from the row index alone (`bench-common`), so every run and every library
sees identical bytes. Seeded ids start at 1; the `visit` sequence starts at 1,000,000 so
rows written by the insert workload can be removed between iterations without touching seed
data. See `bench-common/src/main/resources/schema.sql`.

Parameters cycle deterministically (visit ids 1..30,000, city ids 1..100), so all
implementations touch the same rows in the same order.

## Workloads

### baseline

A bare `SELECT 1` over plain JDBC, with no mapping. This quantifies the loopback round trip and driver floor
that every other score includes, so library overhead can be read as score minus baseline, and results from
different sessions can be normalized. It appears only in the JDBC column.

### singleRowById

Fetch one `visit` row by primary key. The `pet` foreign key stays a reference (lazy proxy,
`Ref`, id-only object, or plain id, depending on the library); no join is executed.
1 query per operation for every library.

### selectedColumns

Results up to 2026-12-24 list this workload as `projection`.

Same join shape, but only three columns (`pet.name`, `owner.last_name`, `city.name`)
mapped into a flat row type. 1 query per operation for every library. Storm selects a projection
that maps the three columns by their path. The delta against `joinWithMapping` isolates
entity-materialization cost from query cost.

### keyset

Fetch one page of `PAGE_SIZE` (20) pets by keyset (seek) pagination: `WHERE id > cursor
ORDER BY id LIMIT 20`, with owner and city materialized (the same 3-table graph as
`joinWithMapping`). Keyset paging is the performant alternative to offset paging, which is why
this variant is measured: the cursor moves through the id space with no `OFFSET` scan cost, so
the page fetch stays flat regardless of how deep into the list it is. Each library uses its
keyset idiom: Storm its `scroll(Scrollable.of(...))` cursor API (its recommended scroll form,
as opposed to page/offset paging), jOOQ its native `ORDER BY ... SEEK(cursor) LIMIT`, and JDBC,
Hibernate, Exposed, Exposed DAO, Ktorm, and Jimmer an explicit `WHERE id > cursor ORDER BY id
LIMIT 20`. 1 query per operation for every library except Exposed DAO, which adds its batched
association queries. The cursor cycles so successive pages walk the id space.

The page size is inlined as a literal wherever the library can express it: Storm, JDBC, and Exposed by
construction, Hibernate through the HQL `limit` clause, and jOOQ through `DSL.inline` (rule 2; the page size
is a constant of the workload, not data). The reason: the execution plan is the same either way, but
PostgreSQL never adopts a cached generic plan when the row count arrives as a bind parameter (the unknown
count inflates the generic plan's cost estimate), so it replans the three-table join on every execution, at a
cost comparable to executing it. Verified with `PREPARE`/`EXECUTE`: after any number of executions the
parameter form still shows a custom plan with folded constants, while the literal form switches to the cached
generic plan. Ktorm's `take(n)` has no literal form and keeps the bind parameter; Jimmer's `limit(int)` also
binds.

### dynamic

A filtered pet search whose predicate set is built at runtime. A city equality is always
applied (bounding the result to one city's pets), and a `birth_date >=` range and a `type_id =`
equality are toggled on and off across a four-way cycle, so the SQL text and bind-parameter
list differ from call to call. This measures query-construction cost with runtime-variable
predicates, the shape of a search form or filter panel: JDBC and Hibernate assemble the
statement text conditionally, jOOQ composes a `Condition`, Storm adds a `where()` per filter,
Exposed and Exposed DAO build an `Op<Boolean>`, Ktorm reduces a condition list, and Jimmer
relies on its null-predicate-ignoring `where()`. 1 query per operation for every library. The
result is a flat row (`pet.name`, `owner.last_name`, `city.name`). The sanity check
always sees the first combination (city only), so its row count is a stable
`PETS_PER_CITY`; the measured calls average over the whole cycle.

### joinWithMapping10 / joinWithMapping100 / joinWithMapping1000

Fetch a window of 10, 100, or 1000 consecutive pets (by id range) with owner and city fully materialized
(3-table join). The three sizes separate per-query fixed cost from per-row mapping cost: the 10-row score is
dominated by query overhead, the 1000-row score by materialization, and the slope between them is each
library's mapping cost per row. Every library except Exposed DAO executes 1 join query (Ktorm's reference
bindings emit left joins, equivalent here since every foreign key is non-null; Jimmer's fetcher joins the
owner and the city). Exposed DAO follows its eager-loading model: 1 main query plus batched association queries.

The type of a pet stays a reference, as the pet of a visit does in `singleRowById`, so every library reads the
`type_id` column and holds its value. The set-up of each trial checks this for `joinWithMapping`, `keyset` and
`objectGraph`, and it checks there that every owner has its city, with the name. In results up to 2026-12-24 the
Jimmer fetchers left the column out, because `allScalarFields()` does not include the foreign keys, so Jimmer read
one column less than the others in these workloads.

The per-query fixed cost can include a planning pass on every execution: with both range bounds arriving as
bind parameters, PostgreSQL chooses between replanning each call (custom plans, a nested loop) and a cached
generic plan (a hash join over owner and city, no planning). Verified with `PREPARE`/`EXECUTE`, the decision
follows the bind values seen in the first executions: 10-row spans stay on custom plans, 100-row spans sit at
the cost crossover and can settle either way, and each library's slightly different statement text races that
decision independently. A run can therefore place implementations on different sides of the crossover for the
100-row variant; a baseline whose 100-row window measures faster than its own 10-row window is the signature
of the cached generic plan. Read the 100-row column with that caveat; the 1000-row variant, where the regimes
converge, is the cleaner read of per-row mapping cost.

### objectGraph

Load the 50 owners of one city in the order of their id, each with their list of pets (an
N+1-prone shape). Every library uses its recommended efficient strategy: Hibernate `join fetch`
on the collection, jOOQ `MULTISET`, Jimmer a fetcher that joins the city and loads the pets with
a batched query (2 queries), Storm a view of the owner with a list of pets, which joins the city and
loads the pets with a batched query (2 queries), Exposed DAO `with(...)` eager loading (3
queries), and Exposed (DSL) and Ktorm the owners with their city and then the pets of all of them,
grouped by owner in memory (2 queries), since neither documents a form for one-to-many: these are two of their regular queries. Storm can read the list in the statement of the owners as well
(`@Projected(joined = true)`); for the 50 owners of this workload its default, the batched query,
is the faster of the two. The JDBC baseline reads the owners with their city and then all their pets (2 queries),
the fastest technique in the suite without JSON.
Every library returns the owners with their city, its name included.
This workload compares each library's sanctioned answer to the N+1 problem, not a naive
lazy loop. In results up to 2026-12-24 Jimmer ran with its default list batch size of 16, so it
loaded the pets in four statements instead of one.

### manyToMany

Load the 50 vets of one city in the order of their id, each with its specialties, which the
join table `vet_specialty` connects. A vet has none to three specialties, so a quarter of the
vets come with an empty list, and the lists of a city hold 73 specialties together. Every
library uses its own mapping of a many-to-many relationship where it has one: Hibernate
`@ManyToMany` with `@JoinTable` and a `left join fetch`, Jimmer `@ManyToMany` with
`@JoinTable` and a fetcher that loads the specialties with a batched query (2 queries), Exposed DAO `via`
with `with(...)` eager loading (2 queries), and Storm a view of the
vet with a list of specialties, read through the join table in the statement of the vets
(`@Projected(joined = true)`, 1 query), since the vets are few and their lists short.
Exposed (DSL) and Ktorm have no mapping for
it and read one left join over the three tables that is grouped in memory. jOOQ reads the same left join:
its `MULTISET` would join the specialties again for every vet. The JDBC baseline
reads the same left join and groups the rows as it reads them (1 query), which is the
fastest technique for lists this short: a second query costs more than the vet columns that
the join repeats.
The vets are read without their city, which only selects them. The lists are in the order each
library returns them.

### batchInsert

Insert 100 `visit` rows; every library returns the generated keys from the batch. Every
implementation runs inside an explicit transaction. The
JDBC baseline issues a single multi-row `INSERT INTO visit (...) VALUES (...),(...) RETURNING`
and reads the keys from the result set: the same technique the fastest ORMs use, so the
baseline reads as the raw floor for the workload rather than a naive per-row batch. (This is
also why the baseline is not `executeBatch` with `RETURN_GENERATED_KEYS`: pgjdbc disables
`reWriteBatchedInserts` when generated keys are requested, so that path cannot collapse into
one statement.) The libraries use their idiomatic mechanisms: Exposed uses `batchInsert` with
`useMultiRowValues`, a single multi-row `INSERT ... RETURNING`, Exposed DAO creates entities whose pending inserts flush as a batch, Hibernate
persists with a sequence-backed id and JDBC batching, Storm runs its repository batch insert
inside the ambient `transaction { }`, jOOQ issues a single multi-row `INSERT .. RETURNING` through `valuesOfRows`, and
Jimmer runs its save command. Ktorm uses `bulkInsertReturning` from its PostgreSQL support
module, a single multi-row `INSERT ... RETURNING` like the jOOQ and JDBC implementations. The
multi-row statement covers the 100-row batch in one statement; larger batches would chunk into
multiple statements within the same transaction (PostgreSQL caps bind parameters at 65,535 per
statement). Inserted rows are deleted in an untimed teardown between iterations.

### updateById

Load one owner by primary key, change its telephone, and persist the change, atomically. The new value is
derived from the one just read (a prefix toggle), so every update is structurally guaranteed to be a real
change. This matters for fairness: libraries with change detection silently skip the UPDATE when the written
value equals the current one, and a generated value sequence repeats across JMH forks, which would turn the
second fork into a read-only benchmark for those libraries.

Every implementation issues a single UPDATE against the row just read: Hibernate annotates the owner entity with
its `@DynamicUpdate` option (the documented setting for write-heavy entities), Storm's repository update, jOOQ's
`UpdatableRecord.store()`, Exposed DAO's flush, and Ktorm's `flushChanges()` write only the changed column by
default, and the JDBC and Exposed (DSL) implementations update the single column explicitly. Jimmer
writes the properties that are set on the object it saves, so its implementation saves an object with only the id
and the telephone, the partial update its documentation shows. This workload exercises each library's change
detection: Hibernate flushes via snapshot-based dirty checking, jOOQ's `UpdatableRecord.store()` updates
changed fields, Exposed DAO flushes tracked field writes at commit, Ktorm's `flushChanges()` writes only the
properties modified on the entity, Jimmer saves a partial object with `UPDATE_ONLY`, Storm updates an
immutable copy through its repository, Exposed (DSL) and JDBC issue an explicit UPDATE after the read. Every
implementation reads the owner without its city: the JPA-style libraries declare `FetchType.LAZY` (or are
lazy by design), Storm declares the city of the owner as a `Ref`, which the workloads that need the city load
with `fetch(...)` in their query, and Ktorm reads the owner with `withReferences = false` so the city reference
is not joined. The id of the city is a column of the owner, and every implementation reads it. In results up to
2026-12-24 the JDBC baseline left that column out.

### multiStatement

One transactional unit of work with a data dependency between statements: insert a `visit`,
obtain what identifies the inserted row, then update its description, all inside one
transaction. This is the shape of a create-then-amend endpoint, and each library obtains the
just-inserted row its natural way: Hibernate and the entity/DAO libraries (Exposed DAO, Ktorm,
Jimmer) get the persisted entity back from the insert (a managed instance, a populated draft, or
an entity `add`) and let dirty tracking or an explicit update flush the change; and JDBC, jOOQ,
Exposed (DSL) and Storm read the
generated id out of the insert result — Storm through `insertAndFetchId` — and update by it. So
the workload is two statements (insert, update), with no separate read-back. The updates differ
in width: Storm and Hibernate write every column of the visit row, JDBC, jOOQ, Exposed
(DSL and DAO), Ktorm and Jimmer write only `description`. Storm compares a row with what the
transaction read, and this row was inserted and not read. The `@DynamicUpdate` option of Hibernate under
[Optimizations applied](#optimizations-applied) is on the owner entity only, for the workload that
measures change detection. On
PostgreSQL an UPDATE rewrites the whole tuple either way, so the wider statement costs extra
parameter binds rather than extra write work. Every implementation runs in an explicit
transaction, and the inserted rows are removed in the untimed teardown between iterations, like
`batchInsert`.

### graphInsert

Write a batch of 20 fresh `owner` → `pet` → `visit` graphs in one transaction, each owner in an
existing city and each pet an existing type. The foreign keys force an insertion order (owners
before pets before visits) and require the generated parent keys to reach the children, so the
workload measures how a library handles dependency-ordered bulk writes with key propagation, and
whether the ordering is the ORM's job or the caller's. Storm, Hibernate and Jimmer let the ORM do it:
Storm passes only the visits to `writeSet().insertAndFetch(...)`, whose insertion closure
discovers the unsaved pets and owners through the visits and writes one batch per type per
dependency level; Hibernate builds the object graph and `persist`s each owner root, letting
cascade persist plus `ORDER_INSERTS` order and batch the inserts; Jimmer saves the visits in one
command, which inserts the pets and owners they point to first. The others order it in the
benchmark: JDBC, jOOQ, and Ktorm use three multi-row `INSERT ... RETURNING` statements (Ktorm
through `bulkInsertReturning` from its PostgreSQL support module), and Exposed and Exposed DAO three
`batchInsert`s with `useMultiRowValues`, each threading the returned parent ids into the next level. Every implementation returns the generated visit ids and runs
in an explicit transaction; the inserted owners, pets, and visits are removed in the untimed
teardown between iterations.

The workload returns the generated visit ids: the realistic contract of a create endpoint, and
one that keeps key retrieval mandatory at every level. No implementation re-reads or assembles
result entities. Storm reports the ids through `writeSet().insertAndFetchIds`, which the
execution already holds for foreign-key propagation; its `insertAndFetch` variant, which
re-selects the written rows so the returned entities reflect database-applied state (column
defaults, triggers), is the API for callers who need that stronger contract and is not what this
workload asks for.

## Statement auditing

`scripts/count-statements.sh` runs each workload against a PostgreSQL container with `log_statement=all` and
summarizes the statements each implementation sends, as counts per statement kind. This makes round-trip
patterns auditable: transaction wrapping shows up as BEGIN counts matching query counts, and secondary-query
loading strategies show up as multiples of the primary query count. Rerun it whenever an implementation or a
library version changes; the numbers in this document were verified with it.

## Running

```bash
# Full suite, one tuned container, results merged into results/
scripts/run.sh

# Smoke run (~5 minutes)
scripts/run.sh --quick

# One library, self-contained (starts its own container)
./gradlew :bench-storm:jmh

# One workload across a library
./gradlew :bench-hibernate:jmh -PbenchIncludes='objectGraph'

# Against an existing PostgreSQL
BENCH_JDBC_URL=jdbc:postgresql://localhost:5432/bench scripts/run.sh
```

Requirements: JDK 21, Docker. Released Storm versions resolve from Maven Central;
`mavenLocal()` is consulted first, so a locally installed build of the pinned version wins.
That is how the `benchmark` workflow benchmarks an unreleased `storm-framework` ref.

## Publishing

Per-release results are produced by the `benchmark` GitHub Actions workflow (full mode) on
a standard GitHub-hosted runner, uploaded as an artifact, and published alongside the
release notes. Absolute numbers from CI runners vary with the underlying hardware; the
published tables always state the runner type and the exact library versions. Rerun the
suite locally to verify relative results on your own hardware.

The published table reports, per cell, the median of the five forks (each fork scored as the
mean of its measurement iterations), with the fork range, fastest to slowest, in brackets
alongside. The median is robust to individual forks drawing an unlucky garbage
collection, scheduling or JIT profile, and it does not reward implementations whose forks vary
more, the way an optimistic fastest-fork estimator would. Under the table-state discipline
(tables rewritten per trial, pinned planner statistics) fork means agree closely, so the median
and the fastest fork tell the same story: on the published run, switching between the two moves
three leading-group memberships across the thirteen workloads, Storm on the hundred-row join, jOOQ
on the ten-row join and Ktorm on the selected columns. Those three are 3.4% to 4.2% behind the
fastest framework by the median and 2.5% to 3.0% by the fastest fork. The rule is applied to every
implementation and every workload identically, and the raw per-fork data is published alongside
each table, so any other estimator can be recomputed from the same artifacts.

## Measured precision

The suite has been run twice on equivalent hardware with nothing changed between the executions,
so the size of a difference worth reporting is measured rather than assumed. The repeat is
published under [`results/2026-09-03-repeat/`](results/2026-09-03-repeat/) with its own metadata;
no figure is quoted from it.

Individual scores move by about 1% between the two runs (median absolute change per library 0.6%
to 1.5%, worst case 6.5%). That is enough to reorder a close group: counting outright wins, Storm
takes eight of twelve workloads on the 2026-09-03 run and six on the repeat, with the winner
changing on the projection, the update and the create-then-amend. Nothing changed but the run.
Those three workloads are decided inside 1.3%, so the ordering there records which way the noise
fell.

What does reproduce is the shape of the field. Sorting each workload by a 3% band around the
fastest framework gives the identical partition in both runs, with the same workloads in each
group: five where Storm is alone at the front with nothing within 3%, six where the leaders are
level, and one that goes to jOOQ. Every workload is either inside 1.3% or clear by more than
4.0%, and nothing lands between, so the band sits in an empty stretch of the distribution and 2%,
3% or 4% partition the field identically.

Two consequences follow, and both are applied to every published claim. A difference smaller than
the band is reported as a shared lead rather than a ranking, because naming a winner inside it
records noise. And a claim derived from one run is checked against the other before it is
published, so a figure that turns on which run shipped does not reach a reader.

## Known caveats

- Loopback round-trip time (roughly 50-100 us) is part of every score and compresses
  relative differences; mapping-heavy workloads (`joinWithMapping`, `objectGraph`) show
  library differences more clearly than `singleRowById`.
- Single-threaded latency only; throughput under concurrency is a different benchmark.
- `AverageTime` mode reports means. Tail latency (sample mode with percentiles) is a
  possible extension.
- Shared-container runs execute libraries sequentially on a warm database; the first
  library seeds it. Order effects are mitigated by per-benchmark JVM forks and by the
  database-side cache being fully warm after seeding.
- On laptops, sustained load throttles the CPU as a module run progresses, inflating
  workloads that run later in the (alphabetical) benchmark order. Measured effect: up to
  roughly 40 percent for `objectGraph` (second-to-last) versus an isolated run. Every
  module runs its workloads in the same order, so comparing libraries within one workload
  row stays position-matched and fair; comparing different workload rows against each
  other, or reading rows as absolute costs, carries the position penalty. For absolute
  numbers, benchmark the workload in isolation or run on hardware with thermal headroom.
