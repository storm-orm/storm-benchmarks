package st.orm.benchmarks.jimmer;

import org.babyfish.jimmer.ImmutableObjects;
import org.babyfish.jimmer.sql.JSqlClient;
import org.babyfish.jimmer.sql.ast.mutation.AssociatedSaveMode;
import org.babyfish.jimmer.sql.ast.mutation.SaveMode;
import org.babyfish.jimmer.sql.ast.tuple.Tuple3;
import org.babyfish.jimmer.sql.dialect.PostgresDialect;
import org.babyfish.jimmer.sql.fetcher.Fetcher;
import org.babyfish.jimmer.sql.fetcher.ReferenceFetchType;
import org.babyfish.jimmer.sql.runtime.ConnectionManager;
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
 * Jimmer with its object-fetcher model: a reference association loads through
 * a join fetch, a collection through one batched query, and predicates join
 * through the DSL.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 2)
@Measurement(iterations = 5, time = 3)
@Fork(5)
@Threads(1)
@State(Scope.Benchmark)
public class JimmerBenchmark {

    private static final Fetcher<Pet> PET_WITH_OWNER = Fetchers.PET_FETCHER
            .allScalarFields()
            .type()
            .owner(ReferenceFetchType.JOIN_ALWAYS, Fetchers.OWNER_FETCHER
                    .allScalarFields()
                    .city(ReferenceFetchType.JOIN_ALWAYS, Fetchers.CITY_FETCHER.allScalarFields()));

    DataSource dataSource;
    JSqlClient sqlClient;
    Params params;

    @Setup(Level.Trial)
    public void setUp() {
        dataSource = BenchDatabase.dataSource();
        sqlClient = JSqlClient.newBuilder()
                .setConnectionManager(ConnectionManager.simpleConnectionManager(dataSource))
                .setDialect(new PostgresDialect())
                // Constraint-violation translation wraps every mutation in SAVEPOINT / RELEASE on
                // PostgreSQL to classify failures into typed exceptions. These workloads never read
                // those exception types, so the documented toggle trades that classification away
                // and removes two round trips per save command.
                .setConstraintViolationTranslatable(false)
                // The default loads the lists of 16 parents per statement. The documentation advises to set the size
                // for the whole application; 128 is the default for references.
                .setDefaultListBatchSize(128)
                .build();
        params = new Params();
        Sanity.verify(singleRowById(), joinWithMapping10(), joinWithMapping100(), joinWithMapping1000(), selectedColumns(),
                batchInsert(), updateById(), objectGraph(), keyset(), dynamic(), multiStatement(), graphInsert(),
                pet -> pet.type().id(), pet -> pet.owner().city().name(),
                owner -> owner.pets().stream().map(pet -> pet.type().id()).toList(), owner -> owner.city().name());
        List<Vet> vets = manyToMany();
        Sanity.verifyManyToMany(vets.size(), vets.stream().mapToInt(vet -> vet.specialties().size()).sum());
        BenchDatabase.resetInsertedRows(dataSource);
        BenchDatabase.settleTables(dataSource);
    }

    @TearDown(Level.Iteration)
    public void resetInsertedRows() {
        BenchDatabase.resetInsertedRows(dataSource);
    }

    @Benchmark
    public Visit singleRowById() {
        return singleRowById(params.nextVisitId());
    }

    Visit singleRowById(long id) {
        return sqlClient.findById(Visit.class, id);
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
        PetTable table = PetTable.$;
        return sqlClient.createQuery(table)
                .where(table.id().gt(base))
                .where(table.id().le(base + rows))
                .select(table.fetch(PET_WITH_OWNER))
                .execute();
    }

    @Benchmark
    public Owner updateById() {
        return updateById(params.nextOwnerId());
    }

    Owner updateById(long id) {
        return sqlClient.transaction(() -> {
            Owner owner = sqlClient.findById(Owner.class, id);
            // Jimmer writes the properties that are set, so an object with only these two updates one column.
            return sqlClient.saveCommand(Immutables.createOwner(draft -> {
                draft.setId(id);
                draft.setTelephone(Params.toggleTelephone(owner.telephone()));
            })).setMode(SaveMode.UPDATE_ONLY).execute().getModifiedEntity();
        });
    }

    @Benchmark
    public List<Tuple3<String, String, String>> selectedColumns() {
        return selectedColumns(params.nextCityId());
    }

    List<Tuple3<String, String, String>> selectedColumns(long cityId) {
        PetTable table = PetTable.$;
        return sqlClient.createQuery(table)
                .where(table.owner().city().id().eq(cityId))
                .select(table.name(), table.owner().lastName(), table.owner().city().name())
                .execute();
    }

    @Benchmark
    public List<Long> batchInsert() {
        return batchInsert(params.nextBatchBase());
    }

    List<Long> batchInsert(int base) {
        List<Visit> visits = new ArrayList<>(Dataset.BATCH_SIZE);
        for (int i = 0; i < Dataset.BATCH_SIZE; i++) {
            int index = base + i;
            long petId = Params.petIdForBatch(base, i);
            visits.add(Immutables.createVisit(draft -> {
                draft.setPet(ImmutableObjects.makeIdOnly(Pet.class, petId));
                draft.setVisitDate(Dataset.visitDate(index));
                draft.setDescription(Dataset.visitDescription(index));
            }));
        }
        return sqlClient.transaction(() -> insertReturningIds(visits));
    }

    @Benchmark
    public List<Owner> objectGraph() {
        return objectGraph(params.nextCityId());
    }

    List<Owner> objectGraph(long cityId) {
        OwnerTable table = OwnerTable.$;
        return sqlClient.createQuery(table)
                .where(table.city().id().eq(cityId))
                .orderBy(table.id().asc())
                .select(table.fetch(
                        Fetchers.OWNER_FETCHER
                                .allScalarFields()
                                .city(ReferenceFetchType.JOIN_ALWAYS, Fetchers.CITY_FETCHER.allScalarFields())
                                .pets(Fetchers.PET_FETCHER.allScalarFields().type())))
                .execute();
    }

    @Benchmark
    public List<Vet> manyToMany() {
        return manyToMany(params.nextCityId());
    }

    List<Vet> manyToMany(long cityId) {
        VetTable table = VetTable.$;
        return sqlClient.createQuery(table)
                .where(table.city().id().eq(cityId))
                .orderBy(table.id().asc())
                .select(table.fetch(
                        Fetchers.VET_FETCHER
                                .allScalarFields()
                                .specialties(Fetchers.SPECIALTY_FETCHER.allScalarFields())))
                .execute();
    }

    @Benchmark
    public List<Pet> keyset() {
        return keyset(params.nextKeysetCursor());
    }

    List<Pet> keyset(long cursor) {
        PetTable table = PetTable.$;
        return sqlClient.createQuery(table)
                .where(table.id().gt(cursor))
                .orderBy(table.id().asc())
                .select(table.fetch(PET_WITH_OWNER))
                .limit(Dataset.PAGE_SIZE)
                .execute();
    }

    @Benchmark
    public List<Tuple3<String, String, String>> dynamic() {
        return dynamic(params.nextDynamicFilter());
    }

    List<Tuple3<String, String, String>> dynamic(Params.DynamicFilter filter) {
        PetTable table = PetTable.$;
        // Jimmer ignores null predicates, its idiom for dynamic queries.
        return sqlClient.createQuery(table)
                .where(table.owner().city().id().eq(filter.cityId()))
                .where(filter.byDate() ? table.birthDate().ge(filter.minBirthDate()) : null)
                .where(filter.byType() ? table.type().id().eq(filter.typeId()) : null)
                .select(table.name(), table.owner().lastName(), table.owner().city().name())
                .execute();
    }

    @Benchmark
    public Long multiStatement() {
        return multiStatement(params.nextMultiPetId());
    }

    Long multiStatement(long petId) {
        return sqlClient.transaction(() -> {
            // The save returns the modified entity with its generated id, so no reread is needed.
            Visit visit = sqlClient.saveCommand(Immutables.createVisit(draft -> {
                draft.setPet(ImmutableObjects.makeIdOnly(Pet.class, petId));
                draft.setVisitDate(Dataset.visitDate(petId));
                draft.setDescription(Dataset.visitDescription(petId));
            })).setMode(SaveMode.INSERT_ONLY).execute().getModifiedEntity();
            sqlClient.saveCommand(Immutables.createVisit(draft -> {
                draft.setId(visit.id());
                draft.setDescription(visit.description() + " (rechecked)");
            })).setMode(SaveMode.UPDATE_ONLY).execute();
            return visit.id();
        });
    }

    @Benchmark
    public List<Long> graphInsert() {
        return graphInsert(params.nextGraphInserts());
    }

    List<Long> graphInsert(List<Params.GraphInsert> graphs) {
        List<Visit> visits = new ArrayList<>(Dataset.GRAPH_SIZE);
        for (Params.GraphInsert graph : graphs) {
            int seed = graph.seed();
            Owner owner = Immutables.createOwner(draft -> {
                draft.setFirstName(Dataset.firstName(seed));
                draft.setLastName(Dataset.lastName(seed));
                draft.setAddress(Dataset.address(seed));
                draft.setTelephone(Dataset.telephone(seed));
                draft.setCity(ImmutableObjects.makeIdOnly(City.class, graph.cityId()));
            });
            Pet pet = Immutables.createPet(draft -> {
                draft.setName(Dataset.petName(seed));
                draft.setBirthDate(Dataset.petBirthDate(seed));
                draft.setType(ImmutableObjects.makeIdOnly(PetType.class, graph.typeId()));
                draft.setOwner(owner);
            });
            visits.add(Immutables.createVisit(draft -> {
                draft.setPet(pet);
                draft.setVisitDate(Dataset.visitDate(seed));
                draft.setDescription(Dataset.visitDescription(seed));
            }));
        }
        // The save command writes the unsaved owners and pets the visits point to first, one batch per type.
        return sqlClient.transaction(() -> insertReturningIds(visits));
    }

    private List<Long> insertReturningIds(List<Visit> visits) {
        return sqlClient.saveEntitiesCommand(visits)
                .setMode(SaveMode.INSERT_ONLY)
                .setAssociatedModeAll(AssociatedSaveMode.APPEND)
                .execute()
                .getItems().stream().map(item -> item.getModifiedEntity().id()).toList();
    }
}
