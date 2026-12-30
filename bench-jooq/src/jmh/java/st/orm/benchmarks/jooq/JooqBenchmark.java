package st.orm.benchmarks.jooq;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Records;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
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
import st.orm.benchmarks.common.model.Models.City;
import st.orm.benchmarks.common.model.Models.Owner;
import st.orm.benchmarks.common.model.Models.OwnerWithPets;
import st.orm.benchmarks.common.model.Models.Pet;
import st.orm.benchmarks.common.model.Models.Specialty;
import st.orm.benchmarks.common.model.Models.Vet;
import st.orm.benchmarks.common.model.Models.VetWithSpecialties;
import st.orm.benchmarks.common.model.Models.Visit;

import javax.sql.DataSource;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static java.util.stream.Collectors.filtering;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;
import static org.jooq.impl.DSL.multiset;
import static org.jooq.impl.DSL.row;
import static org.jooq.impl.DSL.select;
import static st.orm.benchmarks.jooq.generated.Tables.CITY;
import static st.orm.benchmarks.jooq.generated.Tables.OWNER;
import static st.orm.benchmarks.jooq.generated.Tables.PET;
import static st.orm.benchmarks.jooq.generated.Tables.SPECIALTY;
import static st.orm.benchmarks.jooq.generated.Tables.VET;
import static st.orm.benchmarks.jooq.generated.Tables.VET_SPECIALTY;
import static st.orm.benchmarks.jooq.generated.Tables.VISIT;

/**
 * jOOQ with generated classes: type-safe queries whose rows map to records with
 * Records.mapping, and MULTISET for the object graph (single query, JSON
 * aggregation under the hood).
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 2)
@Measurement(iterations = 5, time = 3)
@Fork(5)
@Threads(1)
@State(Scope.Benchmark)
public class JooqBenchmark {

    DataSource dataSource;
    DSLContext ctx;
    Params params;

    @Setup(Level.Trial)
    public void setUp() {
        dataSource = BenchDatabase.dataSource();
        ctx = DSL.using(dataSource, SQLDialect.POSTGRES);
        params = new Params();
        Sanity.verify(singleRowById(), joinWithMapping10(), joinWithMapping100(), joinWithMapping1000(), selectedColumns(),
                batchInsert(), updateById(), objectGraph(), keyset(), dynamic(), multiStatement(), graphInsert(),
                Pet::typeId, pet -> pet.owner().city().name(),
                owner -> owner.pets().stream().map(Pet::typeId).toList(), owner -> owner.owner().city().name());
        List<VetWithSpecialties> vets = manyToMany();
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
        return ctx.select(VISIT.ID, VISIT.PET_ID, VISIT.VISIT_DATE, VISIT.DESCRIPTION)
                .from(VISIT)
                .where(VISIT.ID.eq(id))
                .fetchOne(Records.mapping(Visit::new));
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
        return ctx.select(
                        PET.ID, PET.NAME, PET.BIRTH_DATE, PET.TYPE_ID,
                        OWNER.ID, OWNER.FIRST_NAME, OWNER.LAST_NAME, OWNER.ADDRESS, OWNER.TELEPHONE,
                        CITY.ID, CITY.NAME)
                .from(PET)
                .join(OWNER).on(PET.OWNER_ID.eq(OWNER.ID))
                .join(CITY).on(OWNER.CITY_ID.eq(CITY.ID))
                .where(PET.ID.gt(base).and(PET.ID.le(base + rows)))
                .fetch(Records.mapping(JooqBenchmark::toPet));
    }

    @Benchmark
    public Long updateById() {
        return updateById(params.nextOwnerId());
    }

    Long updateById(long id) {
        // UpdatableRecord.store() tracks changed fields and updates only those.
        return ctx.transactionResult(transaction -> {
            var record = transaction.dsl().fetchOne(OWNER, OWNER.ID.eq(id));
            record.setTelephone(Params.toggleTelephone(record.getTelephone()));
            record.store();
            return record.getId();
        });
    }

    public record PetRow(String petName, String ownerLastName, String cityName) {}

    @Benchmark
    public List<PetRow> selectedColumns() {
        return selectedColumns(params.nextCityId());
    }

    List<PetRow> selectedColumns(long cityId) {
        return ctx.select(PET.NAME, OWNER.LAST_NAME, CITY.NAME)
                .from(PET)
                .join(OWNER).on(PET.OWNER_ID.eq(OWNER.ID))
                .join(CITY).on(OWNER.CITY_ID.eq(CITY.ID))
                .where(OWNER.CITY_ID.eq(cityId))
                .fetch(Records.mapping(PetRow::new));
    }

    @Benchmark
    public List<Long> batchInsert() {
        return batchInsert(params.nextBatchBase());
    }

    List<Long> batchInsert(int base) {
        // The multi-row insert is atomic as a single statement; the transaction keeps the implementation
        // mechanism-robust, since larger batches would have to chunk into multiple statements.
        return ctx.transactionResult(transaction -> {
            var rows = IntStream.range(0, Dataset.BATCH_SIZE)
                    .mapToObj(i -> row(Params.petIdForBatch(base, i), Dataset.visitDate(base + i),
                            Dataset.visitDescription(base + i)))
                    .toList();
            return transaction.dsl().insertInto(VISIT, VISIT.PET_ID, VISIT.VISIT_DATE, VISIT.DESCRIPTION)
                    .valuesOfRows(rows)
                    .returning(VISIT.ID)
                    .fetch(VISIT.ID);
        });
    }

    @Benchmark
    public List<OwnerWithPets> objectGraph() {
        return objectGraph(params.nextCityId());
    }

    List<OwnerWithPets> objectGraph(long cityId) {
        return ctx.select(
                        OWNER.ID, OWNER.FIRST_NAME, OWNER.LAST_NAME, OWNER.ADDRESS, OWNER.TELEPHONE,
                        CITY.ID, CITY.NAME,
                        multiset(
                                select(PET.ID, PET.NAME, PET.BIRTH_DATE, PET.TYPE_ID)
                                        .from(PET)
                                        .where(PET.OWNER_ID.eq(OWNER.ID))))
                .from(OWNER)
                .join(CITY).on(OWNER.CITY_ID.eq(CITY.ID))
                .where(OWNER.CITY_ID.eq(cityId))
                .orderBy(OWNER.ID)
                .fetch(record -> {
                    Owner owner = new Owner(record.value1(), record.value2(), record.value3(), record.value4(),
                            record.value5(), new City(record.value6(), record.value7()));
                    List<Pet> pets = record.value8()
                            .map(pet -> new Pet(pet.value1(), pet.value2(), pet.value3(), pet.value4(), owner));
                    return new OwnerWithPets(owner, pets);
                });
    }

    @Benchmark
    public List<VetWithSpecialties> manyToMany() {
        return manyToMany(params.nextCityId());
    }

    List<VetWithSpecialties> manyToMany(long cityId) {
        return ctx.select(VET.ID, VET.FIRST_NAME, VET.LAST_NAME, SPECIALTY.ID, SPECIALTY.NAME)
                .from(VET)
                .leftJoin(VET_SPECIALTY).on(VET_SPECIALTY.VET_ID.eq(VET.ID))
                .leftJoin(SPECIALTY).on(VET_SPECIALTY.SPECIALTY_ID.eq(SPECIALTY.ID))
                .where(VET.CITY_ID.eq(cityId))
                .orderBy(VET.ID)
                .collect(groupingBy(
                        vet -> new Vet(vet.value1(), vet.value2(), vet.value3()),
                        LinkedHashMap::new,
                        // A vet without specialties has one row, whose specialty columns are null.
                        filtering(specialty -> specialty.value4() != null,
                                mapping(specialty -> new Specialty(specialty.value4(), specialty.value5()), toList()))))
                .entrySet().stream()
                .map(vet -> new VetWithSpecialties(vet.getKey(), vet.getValue()))
                .toList();
    }

    @Benchmark
    public List<Pet> keyset() {
        return keyset(params.nextKeysetCursor());
    }

    List<Pet> keyset(long cursor) {
        // jOOQ's native keyset pagination: ORDER BY .. SEEK(cursor) LIMIT.
        return ctx.select(
                        PET.ID, PET.NAME, PET.BIRTH_DATE, PET.TYPE_ID,
                        OWNER.ID, OWNER.FIRST_NAME, OWNER.LAST_NAME, OWNER.ADDRESS, OWNER.TELEPHONE,
                        CITY.ID, CITY.NAME)
                .from(PET)
                .join(OWNER).on(PET.OWNER_ID.eq(OWNER.ID))
                .join(CITY).on(OWNER.CITY_ID.eq(CITY.ID))
                .orderBy(PET.ID)
                .seek(cursor)
                // Inlined so PostgreSQL can settle on a cached generic plan; a bound row count keeps
                // the statement on per-execution custom planning.
                .limit(DSL.inline(Dataset.PAGE_SIZE))
                .fetch(Records.mapping(JooqBenchmark::toPet));
    }

    @Benchmark
    public List<PetRow> dynamic() {
        return dynamic(params.nextDynamicFilter());
    }

    List<PetRow> dynamic(Params.DynamicFilter filter) {
        Condition condition = OWNER.CITY_ID.eq(filter.cityId());
        if (filter.byDate()) {
            condition = condition.and(PET.BIRTH_DATE.ge(filter.minBirthDate()));
        }
        if (filter.byType()) {
            condition = condition.and(PET.TYPE_ID.eq(filter.typeId()));
        }
        return ctx.select(PET.NAME, OWNER.LAST_NAME, CITY.NAME)
                .from(PET)
                .join(OWNER).on(PET.OWNER_ID.eq(OWNER.ID))
                .join(CITY).on(OWNER.CITY_ID.eq(CITY.ID))
                .where(condition)
                .fetch(Records.mapping(PetRow::new));
    }

    @Benchmark
    public Long multiStatement() {
        return multiStatement(params.nextMultiPetId());
    }

    Long multiStatement(long petId) {
        String description = Dataset.visitDescription(petId);
        return ctx.transactionResult(transaction -> {
            DSLContext c = transaction.dsl();
            Long id = c.insertInto(VISIT, VISIT.PET_ID, VISIT.VISIT_DATE, VISIT.DESCRIPTION)
                    .values(petId, Dataset.visitDate(petId), description)
                    .returning(VISIT.ID)
                    .fetchOne()
                    .getId();
            c.update(VISIT)
                    .set(VISIT.DESCRIPTION, description + " (rechecked)")
                    .where(VISIT.ID.eq(id))
                    .execute();
            return id;
        });
    }

    @Benchmark
    public List<Long> graphInsert() {
        return graphInsert(params.nextGraphInserts());
    }

    List<Long> graphInsert(List<Params.GraphInsert> graphs) {
        return ctx.transactionResult(transaction -> {
            DSLContext c = transaction.dsl();
            List<Long> ownerIds = c.insertInto(OWNER,
                            OWNER.FIRST_NAME, OWNER.LAST_NAME, OWNER.ADDRESS, OWNER.TELEPHONE, OWNER.CITY_ID)
                    .valuesOfRows(graphs.stream()
                            .map(graph -> row(Dataset.firstName(graph.seed()), Dataset.lastName(graph.seed()),
                                    Dataset.address(graph.seed()), Dataset.telephone(graph.seed()), graph.cityId()))
                            .toList())
                    .returning(OWNER.ID)
                    .fetch(OWNER.ID);
            List<Long> petIds = c.insertInto(PET, PET.NAME, PET.BIRTH_DATE, PET.TYPE_ID, PET.OWNER_ID)
                    .valuesOfRows(IntStream.range(0, graphs.size())
                            .mapToObj(i -> row(Dataset.petName(graphs.get(i).seed()),
                                    Dataset.petBirthDate(graphs.get(i).seed()), graphs.get(i).typeId(), ownerIds.get(i)))
                            .toList())
                    .returning(PET.ID)
                    .fetch(PET.ID);
            return c.insertInto(VISIT, VISIT.PET_ID, VISIT.VISIT_DATE, VISIT.DESCRIPTION)
                    .valuesOfRows(IntStream.range(0, graphs.size())
                            .mapToObj(i -> row(petIds.get(i), Dataset.visitDate(graphs.get(i).seed()),
                                    Dataset.visitDescription(graphs.get(i).seed())))
                            .toList())
                    .returning(VISIT.ID)
                    .fetch(VISIT.ID);
        });
    }

    private static Pet toPet(Long id, String name, LocalDate birthDate, Long typeId,
                             Long ownerId, String firstName, String lastName, String address, String telephone,
                             Long cityId, String cityName) {
        return new Pet(id, name, birthDate, typeId,
                new Owner(ownerId, firstName, lastName, address, telephone, new City(cityId, cityName)));
    }
}
