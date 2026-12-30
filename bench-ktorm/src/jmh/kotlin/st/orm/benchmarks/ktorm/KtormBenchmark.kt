package st.orm.benchmarks.ktorm

import org.ktorm.database.Database
import org.ktorm.dsl.and
import org.ktorm.dsl.asc
import org.ktorm.dsl.eq
import org.ktorm.dsl.from
import org.ktorm.dsl.greater
import org.ktorm.dsl.greaterEq
import org.ktorm.dsl.inList
import org.ktorm.dsl.innerJoin
import org.ktorm.dsl.leftJoin
import org.ktorm.dsl.lessEq
import org.ktorm.dsl.map
import org.ktorm.dsl.orderBy
import org.ktorm.dsl.select
import org.ktorm.dsl.where
import org.ktorm.dsl.whereWithConditions
import org.ktorm.entity.add
import org.ktorm.entity.filter
import org.ktorm.entity.find
import org.ktorm.entity.groupBy
import org.ktorm.entity.sequenceOf
import org.ktorm.entity.sortedBy
import org.ktorm.entity.take
import org.ktorm.entity.toList
import org.ktorm.support.postgresql.PostgreSqlDialect
import org.ktorm.support.postgresql.bulkInsertReturning
import org.openjdk.jmh.annotations.Benchmark
import org.openjdk.jmh.annotations.BenchmarkMode
import org.openjdk.jmh.annotations.Fork
import org.openjdk.jmh.annotations.Level
import org.openjdk.jmh.annotations.Measurement
import org.openjdk.jmh.annotations.Mode
import org.openjdk.jmh.annotations.OutputTimeUnit
import org.openjdk.jmh.annotations.Scope
import org.openjdk.jmh.annotations.Setup
import org.openjdk.jmh.annotations.State
import org.openjdk.jmh.annotations.TearDown
import org.openjdk.jmh.annotations.Threads
import org.openjdk.jmh.annotations.Warmup
import st.orm.benchmarks.common.BenchDatabase
import st.orm.benchmarks.common.Dataset
import st.orm.benchmarks.common.Params
import st.orm.benchmarks.common.Sanity
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

/**
 * Ktorm using its entity sequence API for the entity-shaped workloads and the
 * SQL DSL for the flat projection and the many-to-many relationship. Reference
 * bindings drive the join and nested materialization; reads run in autocommit,
 * as idiomatic Ktorm does. Writes run inside `useTransaction { }`.
 *
 * The batch workloads use the PostgreSQL support module's `bulkInsertReturning`,
 * Ktorm's documented API for multi-row `INSERT ... RETURNING` on PostgreSQL: one
 * statement per batch (one per dependency level in the graph insert), with the
 * generated keys read from the RETURNING clause.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 2)
@Measurement(iterations = 5, time = 3)
@Fork(5)
@Threads(1)
@State(Scope.Benchmark)
open class KtormBenchmark {

    lateinit var dataSource: DataSource
    lateinit var database: Database
    lateinit var params: Params

    @Setup(Level.Trial)
    fun setUp() {
        dataSource = BenchDatabase.dataSource()
        database = Database.connect(dataSource, dialect = PostgreSqlDialect())
        params = Params()
        Sanity.verify(
            singleRowById(), joinWithMapping10(), joinWithMapping100(), joinWithMapping1000(),
            selectedColumns(), batchInsert(), updateById(), objectGraph(),
            keyset(), dynamic(), multiStatement(), graphInsert(),
            Pet::typeId, { it.owner.city.name },
            { owner -> owner.pets.map { it.typeId } }, { it.owner.city.name },
        )
        manyToMany().let { vets -> Sanity.verifyManyToMany(vets.size, vets.sumOf { it.specialties.size }) }
        BenchDatabase.resetInsertedRows(dataSource)
        BenchDatabase.settleTables(dataSource)
    }

    @TearDown(Level.Iteration)
    fun resetInsertedRows() {
        BenchDatabase.resetInsertedRows(dataSource)
    }

    @Benchmark
    fun singleRowById(): Visit = singleRowById(params.nextVisitId())

    fun singleRowById(id: Long) =
        database.sequenceOf(Visits).find { it.id eq id }!!

    @Benchmark
    fun joinWithMapping10(): List<Pet> = joinWithMapping(params.nextWindowBase(10), 10)

    @Benchmark
    fun joinWithMapping100(): List<Pet> = joinWithMapping(params.nextWindowBase(100), 100)

    @Benchmark
    fun joinWithMapping1000(): List<Pet> = joinWithMapping(params.nextWindowBase(1000), 1000)

    fun joinWithMapping(base: Long, rows: Int) = database.sequenceOf(Pets)
        .filter { (it.id greater base) and (it.id lessEq base + rows) }
        .toList()

    @Benchmark
    fun updateById(): String = updateById(params.nextOwnerId())

    fun updateById(id: Long) = database.useTransaction {
        // withReferences = false keeps the read lazy: owner columns only, no city join.
        val owner = database.sequenceOf(Owners, withReferences = false).find { it.id eq id }!!
        val telephone = Params.toggleTelephone(owner.telephone)
        owner.telephone = telephone
        // flushChanges writes only the changed column, Ktorm's dirty tracking in action.
        owner.flushChanges()
        telephone
    }

    data class PetRow(val petName: String, val ownerLastName: String, val cityName: String)

    @Benchmark
    fun selectedColumns(): List<PetRow> = selectedColumns(params.nextCityId())

    fun selectedColumns(cityId: Long) = database.from(Pets)
        .innerJoin(Owners, on = Pets.ownerId eq Owners.id)
        .innerJoin(Cities, on = Owners.cityId eq Cities.id)
        .select(Pets.name, Owners.lastName, Cities.name)
        .where { Owners.cityId eq cityId }
        .map { PetRow(it[Pets.name]!!, it[Owners.lastName]!!, it[Cities.name]!!) }

    @Benchmark
    fun batchInsert(): List<Long> = batchInsert(params.nextBatchBase())

    fun batchInsert(base: Int) = database.useTransaction {
        // One multi-row INSERT ... RETURNING carrying all rows; the keys come back with the statement.
        database.bulkInsertReturning(Visits, Visits.id) {
            for (i in 0 until Dataset.BATCH_SIZE) {
                item {
                    set(it.petId, Params.petIdForBatch(base, i))
                    set(it.visitDate, Dataset.visitDate(base + i))
                    set(it.description, Dataset.visitDescription(base + i))
                }
            }
        }.filterNotNull()
    }

    @Benchmark
    fun objectGraph(): List<OwnerWithPets> = objectGraph(params.nextCityId())

    fun objectGraph(cityId: Long): List<OwnerWithPets> {
        val owners = database.sequenceOf(Owners)
            .filter { it.cityId eq cityId }
            .sortedBy { it.id }
            .toList()
        // withReferences = false reads the pets without a join: the owners are in hand already.
        val pets = database.sequenceOf(Pets, withReferences = false)
            .filter { it.ownerId inList owners.map { owner -> owner.id } }
            .groupBy { it.owner.id }
        return owners.map { OwnerWithPets(it, pets[it.id].orEmpty()) }
    }

    @Benchmark
    fun manyToMany(): List<VetWithSpecialties> = manyToMany(params.nextCityId())

    fun manyToMany(cityId: Long) = database.from(Vets)
        .leftJoin(VetSpecialties, on = VetSpecialties.vetId eq Vets.id)
        .leftJoin(Specialties, on = Specialties.id eq VetSpecialties.specialtyId)
        .select(Vets.columns + Specialties.columns)
        .where { Vets.cityId eq cityId }
        .orderBy(Vets.id.asc())
        // A vet without specialties has one row, whose specialty columns are null.
        .map { row -> Vets.createEntity(row) to row[Specialties.id]?.let { Specialties.createEntity(row) } }
        .groupBy { (vet, _) -> vet.id }
        .map { (_, rows) -> VetWithSpecialties(rows.first().first, rows.mapNotNull { it.second }) }

    @Benchmark
    fun keyset(): List<Pet> = keyset(params.nextKeysetCursor())

    fun keyset(cursor: Long) = database.sequenceOf(Pets)
        .filter { it.id greater cursor }
        .sortedBy { it.id }
        .take(Dataset.PAGE_SIZE)
        .toList()

    @Benchmark
    fun dynamic(): List<PetRow> = dynamic(params.nextDynamicFilter())

    fun dynamic(filter: Params.DynamicFilter) = database.from(Pets)
        .innerJoin(Owners, on = Pets.ownerId eq Owners.id)
        .innerJoin(Cities, on = Owners.cityId eq Cities.id)
        .select(Pets.name, Owners.lastName, Cities.name)
        .whereWithConditions {
            it += Owners.cityId eq filter.cityId
            if (filter.byDate) it += Pets.birthDate greaterEq filter.minBirthDate
            if (filter.byType) it += Pets.typeId eq filter.typeId
        }
        .map { PetRow(it[Pets.name]!!, it[Owners.lastName]!!, it[Cities.name]!!) }

    @Benchmark
    fun multiStatement(): Long = multiStatement(params.nextMultiPetId())

    fun multiStatement(pid: Long) = database.useTransaction {
        // add() inserts and populates the entity's generated id; flushChanges() writes the amend.
        val visit = Visit {
            petId = pid
            visitDate = Dataset.visitDate(pid)
            description = Dataset.visitDescription(pid)
        }
        database.sequenceOf(Visits).add(visit)
        visit.description = "${visit.description} (rechecked)"
        visit.flushChanges()
        visit.id
    }

    @Benchmark
    fun graphInsert(): List<Long> = graphInsert(params.nextGraphInserts())

    fun graphInsert(graphs: List<Params.GraphInsert>) = database.useTransaction {
        // One multi-row INSERT ... RETURNING per dependency level, generated keys threaded between levels.
        val ownerIds = database.bulkInsertReturning(Owners, Owners.id) {
            for (graph in graphs) {
                item {
                    set(it.firstName, Dataset.firstName(graph.seed))
                    set(it.lastName, Dataset.lastName(graph.seed))
                    set(it.address, Dataset.address(graph.seed))
                    set(it.telephone, Dataset.telephone(graph.seed))
                    set(it.cityId, graph.cityId)
                }
            }
        }.filterNotNull()
        val petIds = database.bulkInsertReturning(Pets, Pets.id) {
            graphs.forEachIndexed { i, graph ->
                item {
                    set(it.name, Dataset.petName(graph.seed))
                    set(it.birthDate, Dataset.petBirthDate(graph.seed))
                    set(it.typeId, graph.typeId)
                    set(it.ownerId, ownerIds[i])
                }
            }
        }.filterNotNull()
        database.bulkInsertReturning(Visits, Visits.id) {
            graphs.forEachIndexed { i, graph ->
                item {
                    set(it.petId, petIds[i])
                    set(it.visitDate, Dataset.visitDate(graph.seed))
                    set(it.description, Dataset.visitDescription(graph.seed))
                }
            }
        }.filterNotNull()
    }
}
