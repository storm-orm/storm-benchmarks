package st.orm.benchmarks.forms.jooq

import org.jooq.DSLContext
import org.jooq.Records.mapping
import org.jooq.impl.DSL.inline
import org.jooq.impl.DSL.multiset
import org.jooq.impl.DSL.row
import org.jooq.impl.DSL.select
import st.orm.benchmarks.common.Dataset
import st.orm.benchmarks.common.Params
import st.orm.benchmarks.common.model.Models.City
import st.orm.benchmarks.common.model.Models.Owner
import st.orm.benchmarks.common.model.Models.OwnerWithPets
import st.orm.benchmarks.common.model.Models.Pet
import st.orm.benchmarks.common.model.Models.Specialty
import st.orm.benchmarks.common.model.Models.Vet
import st.orm.benchmarks.common.model.Models.VetWithSpecialties
import st.orm.benchmarks.common.model.Models.Visit
import st.orm.benchmarks.jooq.generated.Tables.CITY
import st.orm.benchmarks.jooq.generated.Tables.OWNER
import st.orm.benchmarks.jooq.generated.Tables.PET
import st.orm.benchmarks.jooq.generated.Tables.SPECIALTY
import st.orm.benchmarks.jooq.generated.Tables.VET
import st.orm.benchmarks.jooq.generated.Tables.VET_SPECIALTY
import st.orm.benchmarks.jooq.generated.Tables.VISIT
import java.time.LocalDate

/** The queries of JooqBenchmark, in Kotlin. */
class JooqQueries(private val ctx: DSLContext) {

    fun singleRowById(id: Long) = ctx.select(VISIT.ID, VISIT.PET_ID, VISIT.VISIT_DATE, VISIT.DESCRIPTION)
        .from(VISIT)
        .where(VISIT.ID.eq(id))
        .fetchOne(mapping(::Visit))!!

    fun joinWithMapping(base: Long, rows: Int) = ctx.select(
        PET.ID, PET.NAME, PET.BIRTH_DATE, PET.TYPE_ID,
        OWNER.ID, OWNER.FIRST_NAME, OWNER.LAST_NAME, OWNER.ADDRESS, OWNER.TELEPHONE,
        CITY.ID, CITY.NAME,
    )
        .from(PET)
        .join(OWNER).on(PET.OWNER_ID.eq(OWNER.ID))
        .join(CITY).on(OWNER.CITY_ID.eq(CITY.ID))
        .where(PET.ID.gt(base).and(PET.ID.le(base + rows)))
        .fetch(mapping(::toPet))

    data class PetRow(val petName: String, val ownerLastName: String, val cityName: String)

    fun selectedColumns(cityId: Long) = ctx.select(PET.NAME, OWNER.LAST_NAME, CITY.NAME)
        .from(PET)
        .join(OWNER).on(PET.OWNER_ID.eq(OWNER.ID))
        .join(CITY).on(OWNER.CITY_ID.eq(CITY.ID))
        .where(OWNER.CITY_ID.eq(cityId))
        .fetch(mapping(::PetRow))

    fun dynamic(filter: Params.DynamicFilter): List<PetRow> {
        var condition = OWNER.CITY_ID.eq(filter.cityId)
        if (filter.byDate) condition = condition.and(PET.BIRTH_DATE.ge(filter.minBirthDate))
        if (filter.byType) condition = condition.and(PET.TYPE_ID.eq(filter.typeId))
        return ctx.select(PET.NAME, OWNER.LAST_NAME, CITY.NAME)
            .from(PET)
            .join(OWNER).on(PET.OWNER_ID.eq(OWNER.ID))
            .join(CITY).on(OWNER.CITY_ID.eq(CITY.ID))
            .where(condition)
            .fetch(mapping(::PetRow))
    }

    // jOOQ's native keyset pagination: ORDER BY .. SEEK(cursor) LIMIT.
    fun keyset(cursor: Long) = ctx.select(
        PET.ID, PET.NAME, PET.BIRTH_DATE, PET.TYPE_ID,
        OWNER.ID, OWNER.FIRST_NAME, OWNER.LAST_NAME, OWNER.ADDRESS, OWNER.TELEPHONE,
        CITY.ID, CITY.NAME,
    )
        .from(PET)
        .join(OWNER).on(PET.OWNER_ID.eq(OWNER.ID))
        .join(CITY).on(OWNER.CITY_ID.eq(CITY.ID))
        .orderBy(PET.ID)
        .seek(cursor)
        // Inlined so PostgreSQL can settle on a cached generic plan.
        .limit(inline(Dataset.PAGE_SIZE))
        .fetch(mapping(::toPet))

    fun objectGraph(cityId: Long) = ctx.select(
        OWNER.ID, OWNER.FIRST_NAME, OWNER.LAST_NAME, OWNER.ADDRESS, OWNER.TELEPHONE,
        CITY.ID, CITY.NAME,
        multiset(
            select(PET.ID, PET.NAME, PET.BIRTH_DATE, PET.TYPE_ID)
                .from(PET)
                .where(PET.OWNER_ID.eq(OWNER.ID)),
        ),
    )
        .from(OWNER)
        .join(CITY).on(OWNER.CITY_ID.eq(CITY.ID))
        .where(OWNER.CITY_ID.eq(cityId))
        .orderBy(OWNER.ID)
        .fetch { (id, firstName, lastName, address, telephone, ownerCityId, cityName, pets) ->
            val owner = Owner(id, firstName, lastName, address, telephone, City(ownerCityId, cityName))
            OwnerWithPets(owner, pets.map { (id, name, birthDate, typeId) -> Pet(id, name, birthDate, typeId, owner) })
        }

    fun manyToMany(cityId: Long) = ctx.select(
        VET.ID, VET.FIRST_NAME, VET.LAST_NAME, SPECIALTY.ID, SPECIALTY.NAME,
    )
        .from(VET)
        .leftJoin(VET_SPECIALTY).on(VET_SPECIALTY.VET_ID.eq(VET.ID))
        .leftJoin(SPECIALTY).on(VET_SPECIALTY.SPECIALTY_ID.eq(SPECIALTY.ID))
        .where(VET.CITY_ID.eq(cityId))
        .orderBy(VET.ID)
        .fetch()
        .groupBy { (id, firstName, lastName) -> Vet(id, firstName, lastName) }
        .map { (vet, rows) ->
            // A vet without specialties has one row, whose specialty columns are null.
            VetWithSpecialties(vet, rows.mapNotNull { row -> row.value4()?.let { Specialty(it, row.value5()) } })
        }

    // UpdatableRecord.store() tracks changed fields and updates only those.
    fun updateById(id: Long) = ctx.transactionResult { transaction ->
        val owner = transaction.dsl().fetchOne(OWNER, OWNER.ID.eq(id))!!
        owner.telephone = Params.toggleTelephone(owner.telephone)
        owner.store()
        owner.id
    }

    fun batchInsert(base: Int) = ctx.transactionResult { transaction ->
        val rows = (0 until Dataset.BATCH_SIZE).map { i ->
            row(Params.petIdForBatch(base, i), Dataset.visitDate(base + i), Dataset.visitDescription(base + i))
        }
        transaction.dsl().insertInto(VISIT, VISIT.PET_ID, VISIT.VISIT_DATE, VISIT.DESCRIPTION)
            .valuesOfRows(rows)
            .returning(VISIT.ID)
            .fetch(VISIT.ID)
    }

    fun multiStatement(petId: Long) = ctx.transactionResult { transaction ->
        val description = Dataset.visitDescription(petId)
        val dsl = transaction.dsl()
        val id = dsl.insertInto(VISIT, VISIT.PET_ID, VISIT.VISIT_DATE, VISIT.DESCRIPTION)
            .values(petId, Dataset.visitDate(petId), description)
            .returning(VISIT.ID)
            .fetchOne()!!
            .id
        dsl.update(VISIT)
            .set(VISIT.DESCRIPTION, "$description (rechecked)")
            .where(VISIT.ID.eq(id))
            .execute()
        id
    }

    fun graphInsert(graphs: List<Params.GraphInsert>) = ctx.transactionResult { transaction ->
        val dsl = transaction.dsl()
        val ownerIds = dsl.insertInto(
            OWNER, OWNER.FIRST_NAME, OWNER.LAST_NAME, OWNER.ADDRESS, OWNER.TELEPHONE, OWNER.CITY_ID,
        ).valuesOfRows(graphs.map { graph ->
            row(
                Dataset.firstName(graph.seed), Dataset.lastName(graph.seed),
                Dataset.address(graph.seed), Dataset.telephone(graph.seed), graph.cityId,
            )
        }).returning(OWNER.ID).fetch(OWNER.ID)
        val petIds = dsl.insertInto(PET, PET.NAME, PET.BIRTH_DATE, PET.TYPE_ID, PET.OWNER_ID)
            .valuesOfRows(graphs.mapIndexed { i, graph ->
                row(Dataset.petName(graph.seed), Dataset.petBirthDate(graph.seed), graph.typeId, ownerIds[i])
            }).returning(PET.ID).fetch(PET.ID)
        dsl.insertInto(VISIT, VISIT.PET_ID, VISIT.VISIT_DATE, VISIT.DESCRIPTION)
            .valuesOfRows(graphs.mapIndexed { i, graph ->
                row(petIds[i], Dataset.visitDate(graph.seed), Dataset.visitDescription(graph.seed))
            }).returning(VISIT.ID).fetch(VISIT.ID)
    }

    private fun toPet(
        id: Long, name: String, birthDate: LocalDate, typeId: Long,
        ownerId: Long, firstName: String, lastName: String, address: String, telephone: String,
        cityId: Long, cityName: String,
    ) = Pet(id, name, birthDate, typeId, Owner(ownerId, firstName, lastName, address, telephone, City(cityId, cityName)))
}
