package st.orm.benchmarks.hibernate;

import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Threads;
import org.openjdk.jmh.annotations.Warmup;
import st.orm.benchmarks.common.BenchDatabase;
import st.orm.benchmarks.common.Dataset;
import st.orm.benchmarks.common.Params;
import st.orm.benchmarks.common.Sanity;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Hibernate ORM with its recommended high-performance settings: lazy
 * associations, explicit join fetch for graphs, sequence-backed ids with a
 * pooled optimizer, and JDBC statement batching for inserts.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 2)
@Measurement(iterations = 5, time = 3)
@Fork(5)
@Threads(1)
@State(Scope.Benchmark)
public class HibernateBenchmark {

    DataSource dataSource;
    SessionFactory sessionFactory;
    Params params;

    @Setup(Level.Trial)
    public void setUp() {
        dataSource = BenchDatabase.dataSource();
        var registry = new StandardServiceRegistryBuilder()
                .applySetting(AvailableSettings.JAKARTA_NON_JTA_DATASOURCE, dataSource)
                .applySetting(AvailableSettings.STATEMENT_BATCH_SIZE, 50)
                .applySetting(AvailableSettings.ORDER_INSERTS, true)
                // The snake case naming that Spring Boot applies too: the column of firstName is first_name.
                .applySetting(AvailableSettings.PHYSICAL_NAMING_STRATEGY, new PhysicalNamingStrategySnakeCaseImpl())
                .build();
        sessionFactory = new MetadataSources(registry)
                .addAnnotatedClass(City.class)
                .addAnnotatedClass(Owner.class)
                .addAnnotatedClass(PetType.class)
                .addAnnotatedClass(Pet.class)
                .addAnnotatedClass(Visit.class)
                .addAnnotatedClass(Specialty.class)
                .addAnnotatedClass(Vet.class)
                .buildMetadata()
                .buildSessionFactory();
        params = new Params();
        Sanity.verify(singleRowById(), joinWithMapping10(), joinWithMapping100(), joinWithMapping1000(), selectedColumns(),
                batchInsert(), updateById(), objectGraph(), keyset(), dynamic(), multiStatement(), graphInsert(),
                this::typeId, owner -> owner.getPets().stream().map(this::typeId).toList());
        List<Vet> vets = manyToMany();
        Sanity.verifyManyToMany(vets.size(), vets.stream().mapToInt(vet -> vet.getSpecialties().size()).sum());
        BenchDatabase.resetInsertedRows(dataSource);
        BenchDatabase.settleTables(dataSource);
    }

    /** Reads the type through the mapping: the entity has accessors for what the workloads use, and none reads it. */
    private long typeId(Pet pet) {
        PetType type = (PetType) sessionFactory.unwrap(SessionFactoryImplementor.class).getMappingMetamodel()
                .getEntityDescriptor(Pet.class).getPropertyValue(pet, "type");
        return type.getId();
    }

    @TearDown(Level.Iteration)
    public void resetInsertedRows() {
        BenchDatabase.resetInsertedRows(dataSource);
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        sessionFactory.close();
    }

    @Benchmark
    public Visit singleRowById() {
        return singleRowById(params.nextVisitId());
    }

    Visit singleRowById(long id) {
        return sessionFactory.fromSession(session -> session.find(Visit.class, id));
    }

    @Benchmark
    public List<Pet> joinWithMapping10() {
        return joinWithMapping(params.nextWindowBase(10), 10);
    }

    @Benchmark
    public List<Pet> joinWithMapping100() {
        return joinWithMapping(params.nextWindowBase(100), 100);
    }

    @Benchmark
    public List<Pet> joinWithMapping1000() {
        return joinWithMapping(params.nextWindowBase(1000), 1000);
    }

    List<Pet> joinWithMapping(long base, int rows) {
        return sessionFactory.fromSession(session -> session
                .createSelectionQuery(
                        "from Pet p join fetch p.owner o join fetch o.city where p.id > :base and p.id <= :top",
                        Pet.class)
                .setParameter("base", base)
                .setParameter("top", base + rows)
                .getResultList());
    }

    @Benchmark
    public Owner updateById() {
        return updateById(params.nextOwnerId());
    }

    Owner updateById(long id) {
        // Dirty checking: the flush at commit detects the change and issues the UPDATE.
        return sessionFactory.fromTransaction(session -> {
            Owner owner = session.find(Owner.class, id);
            owner.setTelephone(Params.toggleTelephone(owner.getTelephone()));
            return owner;
        });
    }

    public record PetRow(String petName, String ownerLastName, String cityName) {}

    @Benchmark
    public List<PetRow> selectedColumns() {
        return selectedColumns(params.nextCityId());
    }

    List<PetRow> selectedColumns(long cityId) {
        return sessionFactory.fromSession(session -> session
                .createSelectionQuery(
                        "select p.name, o.lastName, c.name from Pet p join p.owner o join o.city c where c.id = :cityId",
                        PetRow.class)
                .setParameter("cityId", cityId)
                .getResultList());
    }

    @Benchmark
    public List<Long> batchInsert() {
        return batchInsert(params.nextBatchBase());
    }

    List<Long> batchInsert(int base) {
        return sessionFactory.fromTransaction(session -> {
            List<Visit> visits = new ArrayList<>(Dataset.BATCH_SIZE);
            for (int i = 0; i < Dataset.BATCH_SIZE; i++) {
                Pet pet = session.getReference(Pet.class, Params.petIdForBatch(base, i));
                Visit visit = new Visit(pet, Dataset.visitDate(base + i), Dataset.visitDescription(base + i));
                session.persist(visit);
                visits.add(visit);
            }
            session.flush();
            return visits.stream().map(Visit::getId).toList();
        });
    }

    @Benchmark
    public List<Owner> objectGraph() {
        return objectGraph(params.nextCityId());
    }

    List<Owner> objectGraph(long cityId) {
        return sessionFactory.fromSession(session -> session
                .createSelectionQuery(
                        "from Owner o join fetch o.pets join fetch o.city where o.city.id = :cityId order by o.id",
                        Owner.class)
                .setParameter("cityId", cityId)
                .getResultList());
    }

    @Benchmark
    public List<Vet> manyToMany() {
        return manyToMany(params.nextCityId());
    }

    List<Vet> manyToMany(long cityId) {
        return sessionFactory.fromSession(session -> session
                .createSelectionQuery(
                        "from Vet v left join fetch v.specialties where v.city.id = :cityId order by v.id",
                        Vet.class)
                .setParameter("cityId", cityId)
                .getResultList());
    }

    @Benchmark
    public List<Pet> keyset() {
        return keyset(params.nextKeysetCursor());
    }

    List<Pet> keyset(long cursor) {
        return sessionFactory.fromSession(session -> session
                .createSelectionQuery(
                        // The literal limit lets PostgreSQL settle on a cached generic plan; a bound
                        // row count (setMaxResults) keeps the statement on per-execution custom planning.
                        "from Pet p join fetch p.owner o join fetch o.city where p.id > :cursor order by p.id limit "
                                + Dataset.PAGE_SIZE,
                        Pet.class)
                .setParameter("cursor", cursor)
                .getResultList());
    }

    @Benchmark
    public List<PetRow> dynamic() {
        return dynamic(params.nextDynamicFilter());
    }

    List<PetRow> dynamic(Params.DynamicFilter filter) {
        StringBuilder hql = new StringBuilder(
                "select p.name, o.lastName, c.name from Pet p join p.owner o join o.city c where o.city.id = :cityId");
        if (filter.byDate()) {
            hql.append(" and p.birthDate >= :minDate");
        }
        if (filter.byType()) {
            hql.append(" and p.type.id = :typeId");
        }
        return sessionFactory.fromSession(session -> {
            var query = session.createSelectionQuery(hql.toString(), PetRow.class)
                    .setParameter("cityId", filter.cityId());
            if (filter.byDate()) {
                query.setParameter("minDate", filter.minBirthDate());
            }
            if (filter.byType()) {
                query.setParameter("typeId", filter.typeId());
            }
            return query.getResultList();
        });
    }

    @Benchmark
    public Long multiStatement() {
        return multiStatement(params.nextMultiPetId());
    }

    Long multiStatement(long petId) {
        return sessionFactory.fromTransaction(session -> {
            Pet pet = session.getReference(Pet.class, petId);
            Visit visit = new Visit(pet, Dataset.visitDate(petId), Dataset.visitDescription(petId));
            session.persist(visit);
            session.flush();
            // The persisted instance is managed with its id assigned; amend it and let dirty checking flush.
            visit.setDescription(visit.getDescription() + " (rechecked)");
            return visit.getId();
        });
    }

    @Benchmark
    public List<Long> graphInsert() {
        return graphInsert(params.nextGraphInserts());
    }

    List<Long> graphInsert(List<Params.GraphInsert> graphs) {
        return sessionFactory.fromTransaction(session -> {
            List<Visit> visits = new ArrayList<>(graphs.size());
            for (Params.GraphInsert graph : graphs) {
                int seed = graph.seed();
                Owner owner = new Owner(Dataset.firstName(seed), Dataset.lastName(seed), Dataset.address(seed),
                        Dataset.telephone(seed), session.getReference(City.class, graph.cityId()));
                Pet pet = new Pet(Dataset.petName(seed), Dataset.petBirthDate(seed),
                        session.getReference(PetType.class, graph.typeId()), owner);
                owner.getPets().add(pet);
                Visit visit = new Visit(pet, Dataset.visitDate(seed), Dataset.visitDescription(seed));
                pet.getVisits().add(visit);
                // Cascade persist walks owner -> pets -> visits, ordering the inserts and batching by type.
                session.persist(owner);
                visits.add(visit);
            }
            session.flush();
            return visits.stream().map(Visit::getId).toList();
        });
    }
}
