package st.orm.benchmarks.storm

import st.orm.benchmarks.common.BenchDatabase
import st.orm.benchmarks.common.Dataset
import st.orm.benchmarks.common.Params
import st.orm.Ref
import st.orm.Scrollable
import st.orm.benchmarks.storm.StormBenchmark.PetRow
import st.orm.core.template.SqlInterceptor
import st.orm.template.ORMTemplate
import st.orm.template.and
import st.orm.template.eq
import st.orm.template.greater
import st.orm.template.greaterEq
import st.orm.template.lessEq
import st.orm.template.refById
import st.orm.template.transactionBlocking

/**
 * Runs every Storm workload once and prints the SQL it generates, so the
 * statements behind the benchmarks can be inspected without a profiler:
 *
 *   ./gradlew :bench-storm:printSql
 */
fun main() {
    val dataSource = BenchDatabase.dataSource()
    val orm = ORMTemplate.of(dataSource)
    val visits = orm.entity(Visit::class)
    val pets = orm.entity(Pet::class)
    val owners = orm.entity(Owner::class)

    fun show(label: String, block: () -> Any?) {
        println("=== $label ===")
        SqlInterceptor.observe({ sql -> println(sql.statement().trim() + "\n") }) {
            block()
        }
    }

    show("singleRowById") {
        visits.getById(1L)
    }

    show("joinWithMapping") {
        pets.select()
            .fetch(Pet_.owner.city)
            .where((Pet_.id greater 0L) and (Pet_.id lessEq 100L))
            .resultList
    }

    show("selectedColumns") {
        pets.select(PetRow::class) { "${Pet_.name}, ${Pet_.owner.lastName}, ${Pet_.owner.city.name}" }
            .where(Pet_.owner.city.id eq 1L)
            .resultList
    }

    show("batchInsert") {
        val newVisits = (0 until Dataset.BATCH_SIZE).map { i ->
            Visit(
                pet = refById<Pet>(Params.petIdForBatch(0, i)),
                visitDate = Dataset.visitDate(i),
                description = Dataset.visitDescription(i),
            )
        }
        transactionBlocking {
            visits.insertAndFetchIds(newVisits)
        }
    }

    show("updateById") {
        transactionBlocking {
            val owner = owners.getById(1L)
            owners.update(owner.copy(telephone = "5550000000"))
        }
    }

    show("objectGraph") {
        owners.select(OwnerView::class)
            .where(Owner_.city.id eq 1L)
            .orderBy(Owner_.id)
            .resultList
    }

    show("manyToMany") {
        orm.entity(Vet::class).select(VetView::class)
            .where(Vet_.city.id eq 1L)
            .orderBy(Vet_.id)
            .resultList
    }

    show("keyset") {
        pets.select()
            .fetch(Pet_.owner.city)
            .scroll(Scrollable.of(Pet_.id, Dataset.PAGE_SIZE).after(100L))
            .content
    }

    show("dynamic (city + date + type)") {
        pets.select(PetRow::class) { "${Pet_.name}, ${Pet_.owner.lastName}, ${Pet_.owner.city.name}" }
            .where(Pet_.owner.city.id eq 1L)
            .where(Pet_.birthDate greaterEq Dataset.DYNAMIC_MIN_BIRTH_DATE)
            .where(Pet_.type.id eq 1L)
            .resultList
    }

    show("multiStatement") {
        transactionBlocking {
            val visit = Visit(pet = refById<Pet>(1L), visitDate = Dataset.visitDate(1), description = Dataset.visitDescription(1))
            val id = visits.insertAndFetchId(visit)
            visits.update(visit.copy(id = id, description = "${visit.description} (rechecked)"))
            id
        }
    }

    show("graphInsert") {
        val graphVisits = (0 until Dataset.GRAPH_SIZE).map { seed ->
            val owner = Owner(
                firstName = Dataset.firstName(seed),
                lastName = Dataset.lastName(seed),
                address = Dataset.address(seed),
                telephone = Dataset.telephone(seed),
                city = refById<City>(1L),
            )
            val pet = Pet(
                name = Dataset.petName(seed),
                birthDate = Dataset.petBirthDate(seed),
                type = refById<PetType>(1L),
                owner = owner,
            )
            Visit(
                pet = Ref.of(pet),
                visitDate = Dataset.visitDate(seed),
                description = Dataset.visitDescription(seed),
            )
        }
        transactionBlocking {
            orm.writeSet().insertAndFetchIds(graphVisits)
        }
    }

    BenchDatabase.resetInsertedRows(dataSource)
}
