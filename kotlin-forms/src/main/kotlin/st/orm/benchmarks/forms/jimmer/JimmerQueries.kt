package st.orm.benchmarks.forms.jimmer

import org.babyfish.jimmer.kt.makeIdOnly
import org.babyfish.jimmer.sql.ast.mutation.AssociatedSaveMode
import org.babyfish.jimmer.sql.ast.mutation.SaveMode
import org.babyfish.jimmer.sql.fetcher.ReferenceFetchType
import org.babyfish.jimmer.sql.kt.KSqlClient
import org.babyfish.jimmer.sql.kt.ast.expression.asc
import org.babyfish.jimmer.sql.kt.ast.expression.eq
import org.babyfish.jimmer.sql.kt.ast.expression.ge
import org.babyfish.jimmer.sql.kt.ast.expression.gt
import org.babyfish.jimmer.sql.kt.ast.expression.le
import org.babyfish.jimmer.sql.kt.fetcher.newFetcher
import st.orm.benchmarks.common.Dataset
import st.orm.benchmarks.common.Params

/** The queries of JimmerBenchmark, in Kotlin. */
class JimmerQueries(private val sqlClient: KSqlClient) {

    private val petFetcher = newFetcher(Pet::class).by {
        allScalarFields()
        type()
        owner(ReferenceFetchType.JOIN_ALWAYS) {
            allScalarFields()
            city(ReferenceFetchType.JOIN_ALWAYS) { allScalarFields() }
        }
    }

    fun singleRowById(id: Long) = sqlClient.findOneById(Visit::class, id)

    fun joinWithMapping(base: Long, rows: Int) = sqlClient.createQuery(Pet::class) {
        where(table.id gt base)
        where(table.id le base + rows)
        select(table.fetch(petFetcher))
    }.execute()

    fun selectedColumns(cityId: Long) = sqlClient.createQuery(Pet::class) {
        where(table.owner.city.id eq cityId)
        select(table.name, table.owner.lastName, table.owner.city.name)
    }.execute()

    fun dynamic(filter: Params.DynamicFilter) =
        sqlClient.createQuery(Pet::class) {
            where(table.owner.city.id eq filter.cityId)
            if (filter.byDate) where(table.birthDate ge filter.minBirthDate)
            if (filter.byType) where(table.type.id eq filter.typeId)
            select(table.name, table.owner.lastName, table.owner.city.name)
        }.execute()

    fun keyset(cursor: Long) = sqlClient.createQuery(Pet::class) {
        where(table.id gt cursor)
        orderBy(table.id.asc())
        select(table.fetch(petFetcher))
    }.limit(Dataset.PAGE_SIZE).execute()

    fun objectGraph(cityId: Long) = sqlClient.createQuery(Owner::class) {
        where(table.city.id eq cityId)
        orderBy(table.id.asc())
        select(table.fetchBy {
            allScalarFields()
            city(ReferenceFetchType.JOIN_ALWAYS) { allScalarFields() }
            pets {
                allScalarFields()
                type()
            }
        })
    }.execute()

    fun manyToMany(cityId: Long) = sqlClient.createQuery(Vet::class) {
        where(table.city.id eq cityId)
        orderBy(table.id.asc())
        select(table.fetchBy {
            allScalarFields()
            specialties { allScalarFields() }
        })
    }.execute()

    fun updateById(id: Long) = sqlClient.transaction {
        val owner = sqlClient.findOneById(Owner::class, id)
        // Jimmer writes the properties that are set, so an object with only these two updates one column.
        sqlClient.save(Owner {
            this.id = id
            telephone = Params.toggleTelephone(owner.telephone)
        }, SaveMode.UPDATE_ONLY).modifiedEntity
    }

    fun batchInsert(base: Int) = sqlClient.transaction {
        val visits = List(Dataset.BATCH_SIZE) { i ->
            Visit {
                pet = makeIdOnly(Pet::class, Params.petIdForBatch(base, i))
                visitDate = Dataset.visitDate(base + i)
                description = Dataset.visitDescription(base + i)
            }
        }
        insertReturningIds(visits)
    }

    fun multiStatement(petId: Long) = sqlClient.transaction {
        // The save returns the modified entity with its generated id, so no reread is needed.
        val visit = sqlClient.save(Visit {
            pet = makeIdOnly(Pet::class, petId)
            visitDate = Dataset.visitDate(petId)
            description = Dataset.visitDescription(petId)
        }, SaveMode.INSERT_ONLY).modifiedEntity
        sqlClient.save(Visit {
            id = visit.id
            description = "${visit.description} (rechecked)"
        }, SaveMode.UPDATE_ONLY)
        visit.id
    }

    fun graphInsert(graphs: List<Params.GraphInsert>) = sqlClient.transaction {
        val visits = graphs.map { graph ->
            val seed = graph.seed
            Visit {
                pet = Pet {
                    name = Dataset.petName(seed)
                    birthDate = Dataset.petBirthDate(seed)
                    type = makeIdOnly(PetType::class, graph.typeId)
                    owner = Owner {
                        firstName = Dataset.firstName(seed)
                        lastName = Dataset.lastName(seed)
                        address = Dataset.address(seed)
                        telephone = Dataset.telephone(seed)
                        city = makeIdOnly(City::class, graph.cityId)
                    }
                }
                visitDate = Dataset.visitDate(seed)
                description = Dataset.visitDescription(seed)
            }
        }
        // The save command writes the unsaved owners and pets the visits point to first, one batch per type.
        insertReturningIds(visits)
    }

    private fun insertReturningIds(visits: List<Visit>) =
        sqlClient.saveEntities(visits, SaveMode.INSERT_ONLY, AssociatedSaveMode.APPEND)
            .items.map { it.modifiedEntity.id }
}
