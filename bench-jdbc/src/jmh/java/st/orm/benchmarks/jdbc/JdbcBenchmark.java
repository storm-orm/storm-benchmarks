package st.orm.benchmarks.jdbc;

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
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Hand-written JDBC baseline: prepared statements, manual mapping, explicit
 * transactions. This is the floor every mapping library adds overhead on top of.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 2)
@Measurement(iterations = 5, time = 3)
@Fork(5)
@Threads(1)
@State(Scope.Benchmark)
public class JdbcBenchmark {

    DataSource dataSource;
    Params params;

    @Setup(Level.Trial)
    public void setUp() throws SQLException {
        dataSource = BenchDatabase.dataSource();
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

    /**
     * Round-trip floor: a bare SELECT 1 with no mapping. Quantifies the wire and driver cost every other
     * benchmark includes, so library overhead can be read as score minus baseline.
     */
    @Benchmark
    public int baseline() throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT 1")) {
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getInt(1);
            }
        }
    }

    @Benchmark
    public Visit singleRowById() throws SQLException {
        return singleRowById(params.nextVisitId());
    }

    Visit singleRowById(long id) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id, pet_id, visit_date, description FROM visit WHERE id = ?")) {
            statement.setLong(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new IllegalStateException("visit " + id + " not found");
                }
                return new Visit(
                        resultSet.getLong(1),
                        resultSet.getLong(2),
                        resultSet.getObject(3, LocalDate.class),
                        resultSet.getString(4));
            }
        }
    }

    @Benchmark
    public List<Pet> joinWithMapping10() throws SQLException {
        return joinWithMapping(params.nextWindowBase(10), 10);
    }

    @Benchmark
    public List<Pet> joinWithMapping100() throws SQLException {
        return joinWithMapping(params.nextWindowBase(100), 100);
    }

    @Benchmark
    public List<Pet> joinWithMapping1000() throws SQLException {
        return joinWithMapping(params.nextWindowBase(1000), 1000);
    }

    List<Pet> joinWithMapping(long base, int rows) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT p.id, p.name, p.birth_date, p.type_id,
                            o.id, o.first_name, o.last_name, o.address, o.telephone,
                            c.id, c.name
                     FROM pet p
                     JOIN owner o ON p.owner_id = o.id
                     JOIN city c ON o.city_id = c.id
                     WHERE p.id > ? AND p.id <= ?""")) {
            statement.setLong(1, base);
            statement.setLong(2, base + rows);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<Pet> pets = new ArrayList<>(rows);
                while (resultSet.next()) {
                    pets.add(mapPet(resultSet));
                }
                return pets;
            }
        }
    }

    @Benchmark
    public Owner updateById() throws SQLException {
        return updateById(params.nextOwnerId());
    }

    Owner updateById(long id) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Owner owner;
                String telephone;
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT id, first_name, last_name, address, telephone, city_id FROM owner WHERE id = ?")) {
                    statement.setLong(1, id);
                    try (ResultSet resultSet = statement.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new IllegalStateException("owner " + id + " not found");
                        }
                        telephone = Params.toggleTelephone(resultSet.getString(5));
                        owner = new Owner(
                                resultSet.getLong(1),
                                resultSet.getString(2),
                                resultSet.getString(3),
                                resultSet.getString(4),
                                telephone,
                                new City(resultSet.getLong(6), null));
                    }
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE owner SET telephone = ? WHERE id = ?")) {
                    statement.setString(1, telephone);
                    statement.setLong(2, id);
                    statement.executeUpdate();
                }
                connection.commit();
                return owner;
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public record PetRow(String petName, String ownerLastName, String cityName) {}

    @Benchmark
    public List<PetRow> selectedColumns() throws SQLException {
        return selectedColumns(params.nextCityId());
    }

    List<PetRow> selectedColumns(long cityId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT p.name, o.last_name, c.name
                     FROM pet p
                     JOIN owner o ON p.owner_id = o.id
                     JOIN city c ON o.city_id = c.id
                     WHERE o.city_id = ?""")) {
            statement.setLong(1, cityId);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<PetRow> rows = new ArrayList<>();
                while (resultSet.next()) {
                    rows.add(new PetRow(resultSet.getString(1), resultSet.getString(2), resultSet.getString(3)));
                }
                return rows;
            }
        }
    }

    @Benchmark
    public List<Long> batchInsert() throws SQLException {
        return batchInsert(params.nextBatchBase());
    }

    List<Long> batchInsert(int batchBase) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // Match the single multi-row statement the ORMs emit: one INSERT ... VALUES (...),(...) RETURNING id.
                List<Long> ids = multiRowInsertReturningKeys(connection, "visit",
                        "pet_id, visit_date, description", 3, Dataset.BATCH_SIZE,
                        (statement, base, index) -> {
                            statement.setLong(base + 1, Params.petIdForBatch(batchBase, index));
                            statement.setObject(base + 2, Dataset.visitDate(batchBase + index));
                            statement.setString(base + 3, Dataset.visitDescription(batchBase + index));
                        });
                connection.commit();
                return ids;
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    @Benchmark
    public List<OwnerWithPets> objectGraph() throws SQLException {
        return objectGraph(params.nextCityId());
    }

    List<OwnerWithPets> objectGraph(long cityId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            Map<Long, OwnerWithPets> owners = new LinkedHashMap<>();
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT o.id, o.first_name, o.last_name, o.address, o.telephone,
                           c.id, c.name
                    FROM owner o
                    JOIN city c ON o.city_id = c.id
                    WHERE o.city_id = ?
                    ORDER BY o.id""")) {
                statement.setLong(1, cityId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        Owner owner = new Owner(
                                resultSet.getLong(1),
                                resultSet.getString(2),
                                resultSet.getString(3),
                                resultSet.getString(4),
                                resultSet.getString(5),
                                new City(resultSet.getLong(6), resultSet.getString(7)));
                        owners.put(owner.id(), new OwnerWithPets(owner, new ArrayList<>()));
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT id, name, birth_date, type_id, owner_id
                    FROM pet
                    WHERE owner_id = ANY (?)
                    ORDER BY id""")) {
                statement.setArray(1, connection.createArrayOf("bigint", owners.keySet().toArray()));
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        OwnerWithPets graph = owners.get(resultSet.getLong(5));
                        graph.pets().add(new Pet(
                                resultSet.getLong(1),
                                resultSet.getString(2),
                                resultSet.getObject(3, LocalDate.class),
                                resultSet.getLong(4),
                                graph.owner()));
                    }
                }
            }
            return new ArrayList<>(owners.values());
        }
    }

    @Benchmark
    public List<VetWithSpecialties> manyToMany() throws SQLException {
        return manyToMany(params.nextCityId());
    }

    List<VetWithSpecialties> manyToMany(long cityId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT v.id, v.first_name, v.last_name, s.id, s.name
                     FROM vet v
                     LEFT JOIN vet_specialty vs ON vs.vet_id = v.id
                     LEFT JOIN specialty s ON s.id = vs.specialty_id
                     WHERE v.city_id = ?
                     ORDER BY v.id, s.id""")) {
            statement.setLong(1, cityId);
            List<VetWithSpecialties> vets = new ArrayList<>();
            VetWithSpecialties current = null;
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    long id = resultSet.getLong(1);
                    if (current == null || current.vet().id() != id) {
                        current = new VetWithSpecialties(
                                new Vet(id, resultSet.getString(2), resultSet.getString(3)), new ArrayList<>());
                        vets.add(current);
                    }
                    // A vet without specialties has one row, whose specialty columns are null.
                    long specialtyId = resultSet.getLong(4);
                    if (!resultSet.wasNull()) {
                        current.specialties().add(new Specialty(specialtyId, resultSet.getString(5)));
                    }
                }
            }
            return vets;
        }
    }

    @Benchmark
    public List<Pet> keyset() throws SQLException {
        return keyset(params.nextKeysetCursor());
    }

    List<Pet> keyset(long cursor) throws SQLException {
        // Page size is inlined as a literal, not bound: a literal LIMIT lets the planner pick an early-terminating
        // plan for the small page, where a bound LIMIT forces a slower generic plan. PAGE_SIZE is a trusted constant.
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT p.id, p.name, p.birth_date, p.type_id,
                            o.id, o.first_name, o.last_name, o.address, o.telephone,
                            c.id, c.name
                     FROM pet p
                     JOIN owner o ON p.owner_id = o.id
                     JOIN city c ON o.city_id = c.id
                     WHERE p.id > ?
                     ORDER BY p.id
                     LIMIT %d""".formatted(Dataset.PAGE_SIZE))) {
            statement.setLong(1, cursor);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<Pet> pets = new ArrayList<>(Dataset.PAGE_SIZE);
                while (resultSet.next()) {
                    pets.add(mapPet(resultSet));
                }
                return pets;
            }
        }
    }

    @Benchmark
    public List<PetRow> dynamic() throws SQLException {
        return dynamic(params.nextDynamicFilter());
    }

    List<PetRow> dynamic(Params.DynamicFilter filter) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT p.name, o.last_name, c.name
                FROM pet p
                JOIN owner o ON p.owner_id = o.id
                JOIN city c ON o.city_id = c.id
                WHERE o.city_id = ?""");
        if (filter.byDate()) {
            sql.append(" AND p.birth_date >= ?");
        }
        if (filter.byType()) {
            sql.append(" AND p.type_id = ?");
        }
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            int index = 1;
            statement.setLong(index++, filter.cityId());
            if (filter.byDate()) {
                statement.setObject(index++, filter.minBirthDate());
            }
            if (filter.byType()) {
                statement.setLong(index, filter.typeId());
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                List<PetRow> rows = new ArrayList<>();
                while (resultSet.next()) {
                    rows.add(new PetRow(resultSet.getString(1), resultSet.getString(2), resultSet.getString(3)));
                }
                return rows;
            }
        }
    }

    @Benchmark
    public Long multiStatement() throws SQLException {
        return multiStatement(params.nextMultiPetId());
    }

    Long multiStatement(long petId) throws SQLException {
        String description = Dataset.visitDescription(petId);
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long id;
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO visit (pet_id, visit_date, description) VALUES (?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    insert.setLong(1, petId);
                    insert.setObject(2, Dataset.visitDate(petId));
                    insert.setString(3, description);
                    insert.executeUpdate();
                    try (ResultSet keys = insert.getGeneratedKeys()) {
                        keys.next();
                        id = keys.getLong(1);
                    }
                }
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE visit SET description = ? WHERE id = ?")) {
                    update.setString(1, description + " (rechecked)");
                    update.setLong(2, id);
                    update.executeUpdate();
                }
                connection.commit();
                return id;
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    @Benchmark
    public List<Long> graphInsert() throws SQLException {
        return graphInsert(params.nextGraphInserts());
    }

    List<Long> graphInsert(List<Params.GraphInsert> graphs) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                List<Long> ownerIds = multiRowInsertReturningKeys(connection, "owner",
                        "first_name, last_name, address, telephone, city_id", 5, graphs.size(),
                        (statement, base, index) -> {
                            Params.GraphInsert graph = graphs.get(index);
                            statement.setString(base + 1, Dataset.firstName(graph.seed()));
                            statement.setString(base + 2, Dataset.lastName(graph.seed()));
                            statement.setString(base + 3, Dataset.address(graph.seed()));
                            statement.setString(base + 4, Dataset.telephone(graph.seed()));
                            statement.setLong(base + 5, graph.cityId());
                        });
                List<Long> petIds = multiRowInsertReturningKeys(connection, "pet",
                        "name, birth_date, type_id, owner_id", 4, graphs.size(),
                        (statement, base, index) -> {
                            Params.GraphInsert graph = graphs.get(index);
                            statement.setString(base + 1, Dataset.petName(graph.seed()));
                            statement.setObject(base + 2, Dataset.petBirthDate(graph.seed()));
                            statement.setLong(base + 3, graph.typeId());
                            statement.setLong(base + 4, ownerIds.get(index));
                        });
                List<Long> visitIds = multiRowInsertReturningKeys(connection, "visit",
                        "pet_id, visit_date, description", 3, graphs.size(),
                        (statement, base, index) -> {
                            Params.GraphInsert graph = graphs.get(index);
                            statement.setLong(base + 1, petIds.get(index));
                            statement.setObject(base + 2, Dataset.visitDate(graph.seed()));
                            statement.setString(base + 3, Dataset.visitDescription(graph.seed()));
                        });
                connection.commit();
                return visitIds;
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    private interface RowBinder {
        void bind(PreparedStatement statement, int base, int index) throws SQLException;
    }

    /**
     * Inserts {@code rowCount} rows with a single {@code INSERT INTO t (...) VALUES (...),(...) RETURNING id} statement
     * and reads the generated keys from the result set. This mirrors the single multi-row statement the ORMs emit.
     * pgjdbc disables {@code reWriteBatchedInserts} whenever generated keys are requested, so an {@code executeBatch}
     * with {@code RETURN_GENERATED_KEYS} could not collapse into one statement; a multi-row {@code VALUES} with
     * {@code RETURNING} is the fair hand-written equivalent. Each row's parameters live at offset {@code index * columnCount}.
     */
    private static List<Long> multiRowInsertReturningKeys(Connection connection, String table, String columns,
            int columnCount, int rowCount, RowBinder binder) throws SQLException {
        String tuple = "(" + "?, ".repeat(columnCount - 1) + "?)";
        StringBuilder sql = new StringBuilder("INSERT INTO ").append(table).append(" (").append(columns).append(") VALUES ");
        for (int i = 0; i < rowCount; i++) {
            sql.append(i == 0 ? tuple : ", " + tuple);
        }
        sql.append(" RETURNING id");
        try (PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            for (int i = 0; i < rowCount; i++) {
                binder.bind(statement, i * columnCount, i);
            }
            List<Long> ids = new ArrayList<>(rowCount);
            try (ResultSet keys = statement.executeQuery()) {
                while (keys.next()) {
                    ids.add(keys.getLong(1));
                }
            }
            return ids;
        }
    }

    private static Pet mapPet(ResultSet resultSet) throws SQLException {
        City city = new City(resultSet.getLong(10), resultSet.getString(11));
        Owner owner = new Owner(
                resultSet.getLong(5),
                resultSet.getString(6),
                resultSet.getString(7),
                resultSet.getString(8),
                resultSet.getString(9),
                city);
        return new Pet(
                resultSet.getLong(1),
                resultSet.getString(2),
                resultSet.getObject(3, LocalDate.class),
                resultSet.getLong(4),
                owner);
    }
}
