package st.orm.benchmarks.storm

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
import st.orm.Data
import st.orm.Projected
import st.orm.ProjectionOf
import st.orm.Ref
import st.orm.Scrollable
import st.orm.repository.EntityRepository
import st.orm.template.ORMTemplate
import st.orm.template.and
import st.orm.template.eq
import st.orm.template.greater
import st.orm.template.greaterEq
import st.orm.template.lessEq
import st.orm.template.refById
import st.orm.template.transactionBlocking
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

/**
 * Storm using its idiomatic Kotlin API: repositories, the metamodel select
 * DSL, a projection for the selected columns, a view with a list for the object graph, and the ambient transaction API.
 * A pet loads its owner in the same statement, and a query that needs the city of the owner fetches it in that
 * statement as well.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 2)
@Measurement(iterations = 5, time = 3)
@Fork(5)
@Threads(1)
@State(Scope.Benchmark)
open class StormBenchmark {

    lateinit var dataSource: DataSource
    lateinit var orm: ORMTemplate
    lateinit var visits: EntityRepository<Visit, Long>
    lateinit var pets: EntityRepository<Pet, Long>
    lateinit var owners: EntityRepository<Owner, Long>
    lateinit var vets: EntityRepository<Vet, Long>
    lateinit var params: Params

    @Setup(Level.Trial)
    fun setUp() {
        dataSource = BenchDatabase.dataSource()
        orm = ORMTemplate.of(dataSource)
        visits = orm.entity(Visit::class)
        pets = orm.entity(Pet::class)
        owners = orm.entity(Owner::class)
        vets = orm.entity(Vet::class)
        params = Params()
        Sanity.verify(singleRowById(), joinWithMapping10(), joinWithMapping100(), joinWithMapping1000(),
            selectedColumns(), batchInsert(), updateById(), objectGraph(), keyset(), dynamic(), multiStatement(),
            graphInsert(), { it.type.id() as Long }, { it.owner.city.getOrNull()?.name },
            { owner -> owner.pets.map { it.type.id() as Long } }, { it.city.name })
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

    fun singleRowById(id: Long) = visits.getById(id)

    @Benchmark
    fun joinWithMapping10(): List<Pet> = joinWithMapping(params.nextWindowBase(10), 10)

    @Benchmark
    fun joinWithMapping100(): List<Pet> = joinWithMapping(params.nextWindowBase(100), 100)

    @Benchmark
    fun joinWithMapping1000(): List<Pet> = joinWithMapping(params.nextWindowBase(1000), 1000)

    fun joinWithMapping(base: Long, rows: Int) = pets.select()
        .fetch(Pet_.owner.city)
        .where((Pet_.id greater base) and (Pet_.id lessEq base + rows))
        .resultList

    @Benchmark
    fun updateById(): Owner = updateById(params.nextOwnerId())

    fun updateById(id: Long) = transactionBlocking {
        val owner = owners.getById(id)
        owner.copy(telephone = Params.toggleTelephone(owner.telephone)).also { owners.update(it) }
    }

    /** A pet in one flat row, with the names of its owner and of the city its owner lives in. */
    @ProjectionOf(Pet::class)
    data class PetRow(
        @Projected("name") val petName: String,
        @Projected("owner.lastName") val ownerLastName: String,
        @Projected("owner.city.name") val cityName: String,
    ) : Data

    @Benchmark
    fun selectedColumns(): List<PetRow> = selectedColumns(params.nextCityId())

    fun selectedColumns(cityId: Long) = pets.select(PetRow::class)
        .where(Pet_.owner.city.id eq cityId)
        .resultList

    @Benchmark
    fun batchInsert(): List<Long> = batchInsert(params.nextBatchBase())

    fun batchInsert(base: Int) = transactionBlocking {
        val newVisits = (0 until Dataset.BATCH_SIZE).map { i ->
            Visit(
                pet = refById<Pet>(Params.petIdForBatch(base, i)),
                visitDate = Dataset.visitDate(base + i),
                description = Dataset.visitDescription(base + i),
            )
        }
        // The batch runs on a single connection either way; the transaction makes it atomic, matching the
        // insert semantics of the other implementations.
        visits.insertAndFetchIds(newVisits)
    }

    @Benchmark
    fun objectGraph(): List<OwnerView> = objectGraph(params.nextCityId())

    fun objectGraph(cityId: Long) = owners.select(OwnerView::class)
        .where(Owner_.city.id eq cityId)
        .orderBy(Owner_.id)
        .resultList

    @Benchmark
    fun manyToMany(): List<VetView> = manyToMany(params.nextCityId())

    fun manyToMany(cityId: Long) = vets.select(VetView::class)
        .where(Vet_.city.id eq cityId)
        .orderBy(Vet_.id)
        .resultList

    @Benchmark
    fun keyset(): List<Pet> = keyset(params.nextKeysetCursor())

    // Scroll (keyset) pagination: the request states the key and the page size, the position
    // seeks past the cursor.
    fun keyset(cursor: Long) = pets.select()
        .fetch(Pet_.owner.city)
        .scroll(Scrollable.of(Pet_.id, Dataset.PAGE_SIZE).after(cursor))
        .content

    @Benchmark
    fun dynamic(): List<PetRow> = dynamic(params.nextDynamicFilter())

    fun dynamic(filter: Params.DynamicFilter): List<PetRow> {
        var query = pets.select(PetRow::class).where(Pet_.owner.city.id eq filter.cityId)
        if (filter.byDate) query = query.where(Pet_.birthDate greaterEq filter.minBirthDate)
        if (filter.byType) query = query.where(Pet_.type.id eq filter.typeId)
        return query.resultList
    }

    @Benchmark
    fun multiStatement(): Long = multiStatement(params.nextMultiPetId())

    fun multiStatement(petId: Long) = transactionBlocking {
        // Insert returning the generated key, then update by that id, two statements with a data dependency.
        val visit = Visit(
            pet = refById<Pet>(petId),
            visitDate = Dataset.visitDate(petId),
            description = Dataset.visitDescription(petId),
        )
        val id = visits.insertAndFetchId(visit)
        visits.update(visit.copy(id = id, description = "${visit.description} (rechecked)"))
        id
    }

    @Benchmark
    fun graphInsert(): List<Long> = graphInsert(params.nextGraphInserts())

    fun graphInsert(graphs: List<Params.GraphInsert>) = transactionBlocking {
        // Build the unsaved graphs in memory, rooted at the visits. Passing only the visits, the write set's
        // insertion closure discovers every unsaved pet and owner through the refs and writes them with one
        // batch per type per dependency level: all owners, then all pets, then all visits, propagating keys.
        val visits = graphs.map { graph ->
            val seed = graph.seed
            val owner = Owner(
                firstName = Dataset.firstName(seed),
                lastName = Dataset.lastName(seed),
                address = Dataset.address(seed),
                telephone = Dataset.telephone(seed),
                city = refById<City>(graph.cityId),
            )
            val pet = Pet(
                name = Dataset.petName(seed),
                birthDate = Dataset.petBirthDate(seed),
                type = refById<PetType>(graph.typeId),
                owner = owner,
            )
            Visit(
                pet = Ref.of(pet),
                visitDate = Dataset.visitDate(seed),
                description = Dataset.visitDescription(seed),
            )
        }
        // The write set reports the visit keys it already holds for propagation; insertAndFetch
        // remains the API for callers who need the rows re-read with database-applied state.
        orm.writeSet().insertAndFetchIds(visits)
    }
}
