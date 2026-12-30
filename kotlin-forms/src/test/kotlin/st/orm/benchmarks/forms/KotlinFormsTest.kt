package st.orm.benchmarks.forms

import org.babyfish.jimmer.sql.dialect.PostgresDialect
import org.babyfish.jimmer.sql.kt.newKSqlClient
import org.babyfish.jimmer.sql.runtime.ConnectionManager
import org.hibernate.boot.MetadataSources
import org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl
import org.hibernate.boot.registry.StandardServiceRegistryBuilder
import org.hibernate.cfg.AvailableSettings
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import st.orm.benchmarks.common.BenchDatabase
import st.orm.benchmarks.common.Params
import st.orm.benchmarks.common.Sanity
import st.orm.benchmarks.forms.hibernate.City
import st.orm.benchmarks.forms.hibernate.HibernateQueries
import st.orm.benchmarks.forms.hibernate.Owner
import st.orm.benchmarks.forms.hibernate.Pet
import st.orm.benchmarks.forms.hibernate.PetType
import st.orm.benchmarks.forms.hibernate.Specialty
import st.orm.benchmarks.forms.hibernate.Vet
import st.orm.benchmarks.forms.hibernate.Visit
import st.orm.benchmarks.forms.jdbc.JdbcQueries
import st.orm.benchmarks.forms.jimmer.JimmerQueries
import st.orm.benchmarks.forms.jooq.JooqQueries
import kotlin.test.AfterTest
import kotlin.test.Test

/** Runs every query in Kotlin once, with the configuration and the checks of the Java benchmark it belongs to. */
class KotlinFormsTest {

    private val dataSource = BenchDatabase.dataSource()
    private val params = Params()

    @AfterTest
    fun resetInsertedRows() = BenchDatabase.resetInsertedRows(dataSource)

    @Test
    fun hibernate() {
        val registry = StandardServiceRegistryBuilder()
            .applySetting(AvailableSettings.JAKARTA_NON_JTA_DATASOURCE, dataSource)
            .applySetting(AvailableSettings.STATEMENT_BATCH_SIZE, 50)
            .applySetting(AvailableSettings.ORDER_INSERTS, true)
            .applySetting(AvailableSettings.PHYSICAL_NAMING_STRATEGY, PhysicalNamingStrategySnakeCaseImpl())
            .build()
        MetadataSources(registry)
            .addAnnotatedClasses(
                City::class.java, Owner::class.java, PetType::class.java, Pet::class.java, Visit::class.java,
                Specialty::class.java, Vet::class.java,
            )
            .buildMetadata()
            .buildSessionFactory()
            .use { sessionFactory ->
                with(HibernateQueries(sessionFactory)) {
                    Sanity.verify(
                        singleRowById(params.nextVisitId()),
                        joinWithMapping(params.nextWindowBase(10), 10),
                        joinWithMapping(params.nextWindowBase(100), 100),
                        joinWithMapping(params.nextWindowBase(1000), 1000),
                        selectedColumns(params.nextCityId()), batchInsert(params.nextBatchBase()), updateById(params.nextOwnerId()),
                        objectGraph(params.nextCityId()), keyset(params.nextKeysetCursor()), dynamic(params.nextDynamicFilter()),
                        multiStatement(params.nextMultiPetId()), graphInsert(params.nextGraphInserts()),
                        { it.type.id!! }, { it.owner.city.name },
                        { owner -> owner.pets.map { it.type.id!! } }, { it.city.name },
                    )
                    manyToMany(params.nextCityId()).let { vets ->
                        Sanity.verifyManyToMany(vets.size, vets.sumOf { it.specialties.size })
                    }
                }
            }
    }

    @Test
    fun jooq() = with(JooqQueries(DSL.using(dataSource, SQLDialect.POSTGRES))) {
        Sanity.verify(
            singleRowById(params.nextVisitId()),
            joinWithMapping(params.nextWindowBase(10), 10),
            joinWithMapping(params.nextWindowBase(100), 100),
            joinWithMapping(params.nextWindowBase(1000), 1000),
            selectedColumns(params.nextCityId()), batchInsert(params.nextBatchBase()), updateById(params.nextOwnerId()),
            objectGraph(params.nextCityId()), keyset(params.nextKeysetCursor()), dynamic(params.nextDynamicFilter()),
            multiStatement(params.nextMultiPetId()), graphInsert(params.nextGraphInserts()),
            { it.typeId }, { it.owner.city.name },
            { owner -> owner.pets.map { it.typeId } }, { it.owner.city.name },
        )
        manyToMany(params.nextCityId()).let { vets ->
            Sanity.verifyManyToMany(vets.size, vets.sumOf { it.specialties.size })
        }
    }

    @Test
    fun jimmer() {
        val sqlClient = newKSqlClient {
            setConnectionManager(ConnectionManager.simpleConnectionManager(dataSource))
            setDialect(PostgresDialect())
            setConstraintViolationTranslatable(false)
            setDefaultListBatchSize(128)
        }
        with(JimmerQueries(sqlClient)) {
            Sanity.verify(
                singleRowById(params.nextVisitId()),
                joinWithMapping(params.nextWindowBase(10), 10),
                joinWithMapping(params.nextWindowBase(100), 100),
                joinWithMapping(params.nextWindowBase(1000), 1000),
                selectedColumns(params.nextCityId()), batchInsert(params.nextBatchBase()), updateById(params.nextOwnerId()),
                objectGraph(params.nextCityId()), keyset(params.nextKeysetCursor()), dynamic(params.nextDynamicFilter()),
                multiStatement(params.nextMultiPetId()), graphInsert(params.nextGraphInserts()),
                { it.type.id }, { it.owner.city.name },
                { owner -> owner.pets.map { it.type.id } }, { it.city.name },
            )
            manyToMany(params.nextCityId()).let { vets ->
                Sanity.verifyManyToMany(vets.size, vets.sumOf { it.specialties.size })
            }
        }
    }

    @Test
    fun jdbc() = with(JdbcQueries(dataSource)) {
        Sanity.verify(
            singleRowById(params.nextVisitId()),
            joinWithMapping(params.nextWindowBase(10), 10),
            joinWithMapping(params.nextWindowBase(100), 100),
            joinWithMapping(params.nextWindowBase(1000), 1000),
            selectedColumns(params.nextCityId()), batchInsert(params.nextBatchBase()), updateById(params.nextOwnerId()),
            objectGraph(params.nextCityId()), keyset(params.nextKeysetCursor()), dynamic(params.nextDynamicFilter()),
            multiStatement(params.nextMultiPetId()), graphInsert(params.nextGraphInserts()),
            { it.typeId }, { it.owner.city.name },
            { owner -> owner.pets.map { it.typeId } }, { it.owner.city.name },
        )
        manyToMany(params.nextCityId()).let { vets ->
            Sanity.verifyManyToMany(vets.size, vets.sumOf { it.specialties.size })
        }
    }
}
