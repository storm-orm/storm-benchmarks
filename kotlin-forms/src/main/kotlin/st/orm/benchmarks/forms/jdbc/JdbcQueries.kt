package st.orm.benchmarks.forms.jdbc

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
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Statement
import java.time.LocalDate
import javax.sql.DataSource

/** The queries of JdbcBenchmark, in Kotlin. */
class JdbcQueries(private val dataSource: DataSource) {

    fun singleRowById(id: Long) = dataSource.connection.use { connection ->
        connection.prepareStatement("SELECT id, pet_id, visit_date, description FROM visit WHERE id = ?").use { statement ->
            statement.setLong(1, id)
            statement.executeQuery().use { resultSet ->
                check(resultSet.next()) { "visit $id not found" }
                Visit(
                    resultSet.getLong(1),
                    resultSet.getLong(2),
                    resultSet.getObject(3, LocalDate::class.java),
                    resultSet.getString(4),
                )
            }
        }
    }

    fun joinWithMapping(base: Long, rows: Int) = dataSource.connection.use { connection ->
        connection.prepareStatement(
            """
            SELECT p.id, p.name, p.birth_date, p.type_id,
                   o.id, o.first_name, o.last_name, o.address, o.telephone,
                   c.id, c.name
            FROM pet p
            JOIN owner o ON p.owner_id = o.id
            JOIN city c ON o.city_id = c.id
            WHERE p.id > ? AND p.id <= ?
            """.trimIndent(),
        ).use { statement ->
            statement.setLong(1, base)
            statement.setLong(2, base + rows)
            statement.executeQuery().use { it.mapRows { toPet() } }
        }
    }

    data class PetRow(val petName: String, val ownerLastName: String, val cityName: String)

    fun selectedColumns(cityId: Long) = dataSource.connection.use { connection ->
        connection.prepareStatement(
            """
            SELECT p.name, o.last_name, c.name
            FROM pet p
            JOIN owner o ON p.owner_id = o.id
            JOIN city c ON o.city_id = c.id
            WHERE o.city_id = ?
            """.trimIndent(),
        ).use { statement ->
            statement.setLong(1, cityId)
            statement.executeQuery().use { it.mapRows { PetRow(getString(1), getString(2), getString(3)) } }
        }
    }

    fun dynamic(filter: Params.DynamicFilter): List<PetRow> {
        val sql = buildString {
            append(
                """
                SELECT p.name, o.last_name, c.name
                FROM pet p
                JOIN owner o ON p.owner_id = o.id
                JOIN city c ON o.city_id = c.id
                WHERE o.city_id = ?
                """.trimIndent(),
            )
            if (filter.byDate) append(" AND p.birth_date >= ?")
            if (filter.byType) append(" AND p.type_id = ?")
        }
        dataSource.connection.use { connection ->
            connection.prepareStatement(sql).use { statement ->
                var index = 1
                statement.setLong(index++, filter.cityId)
                if (filter.byDate) statement.setObject(index++, filter.minBirthDate)
                if (filter.byType) statement.setLong(index, filter.typeId)
                statement.executeQuery().use { return it.mapRows { PetRow(getString(1), getString(2), getString(3)) } }
            }
        }
    }

    fun keyset(cursor: Long) = dataSource.connection.use { connection ->
        // The page size is a literal and not a parameter, so PostgreSQL can plan for the small page.
        connection.prepareStatement(
            """
            SELECT p.id, p.name, p.birth_date, p.type_id,
                   o.id, o.first_name, o.last_name, o.address, o.telephone,
                   c.id, c.name
            FROM pet p
            JOIN owner o ON p.owner_id = o.id
            JOIN city c ON o.city_id = c.id
            WHERE p.id > ?
            ORDER BY p.id
            LIMIT ${Dataset.PAGE_SIZE}
            """.trimIndent(),
        ).use { statement ->
            statement.setLong(1, cursor)
            statement.executeQuery().use { it.mapRows { toPet() } }
        }
    }

    fun objectGraph(cityId: Long) = dataSource.connection.use { connection ->
        val owners = LinkedHashMap<Long, OwnerWithPets>()
        connection.prepareStatement(
            """
            SELECT o.id, o.first_name, o.last_name, o.address, o.telephone,
                   c.id, c.name
            FROM owner o
            JOIN city c ON o.city_id = c.id
            WHERE o.city_id = ?
            ORDER BY o.id
            """.trimIndent(),
        ).use { statement ->
            statement.setLong(1, cityId)
            statement.executeQuery().use { resultSet ->
                while (resultSet.next()) {
                    val owner = Owner(
                        resultSet.getLong(1),
                        resultSet.getString(2),
                        resultSet.getString(3),
                        resultSet.getString(4),
                        resultSet.getString(5),
                        City(resultSet.getLong(6), resultSet.getString(7)),
                    )
                    owners[owner.id] = OwnerWithPets(owner, mutableListOf())
                }
            }
        }
        connection.prepareStatement(
            """
            SELECT id, name, birth_date, type_id, owner_id
            FROM pet
            WHERE owner_id = ANY (?)
            ORDER BY id
            """.trimIndent(),
        ).use { statement ->
            statement.setArray(1, connection.createArrayOf("bigint", owners.keys.toTypedArray()))
            statement.executeQuery().use { resultSet ->
                while (resultSet.next()) {
                    val graph = owners.getValue(resultSet.getLong(5))
                    graph.pets.add(Pet(
                        resultSet.getLong(1),
                        resultSet.getString(2),
                        resultSet.getObject(3, LocalDate::class.java),
                        resultSet.getLong(4),
                        graph.owner,
                    ))
                }
            }
        }
        owners.values.toList()
    }

    fun manyToMany(cityId: Long) = dataSource.connection.use { connection ->
        connection.prepareStatement(
            """
            SELECT v.id, v.first_name, v.last_name, s.id, s.name
            FROM vet v
            LEFT JOIN vet_specialty vs ON vs.vet_id = v.id
            LEFT JOIN specialty s ON s.id = vs.specialty_id
            WHERE v.city_id = ?
            ORDER BY v.id, s.id
            """.trimIndent(),
        ).use { statement ->
            statement.setLong(1, cityId)
            val vets = mutableListOf<VetWithSpecialties>()
            statement.executeQuery().use { resultSet ->
                while (resultSet.next()) {
                    val id = resultSet.getLong(1)
                    if (vets.lastOrNull()?.vet?.id != id) {
                        vets.add(VetWithSpecialties(Vet(id, resultSet.getString(2), resultSet.getString(3)), mutableListOf()))
                    }
                    // A vet without specialties has one row, whose specialty columns are null.
                    val specialtyId = resultSet.getLong(4)
                    if (!resultSet.wasNull()) {
                        vets.last().specialties.add(Specialty(specialtyId, resultSet.getString(5)))
                    }
                }
            }
            vets
        }
    }

    fun updateById(id: Long) = inTransaction { connection ->
        val owner = connection.prepareStatement(
            "SELECT id, first_name, last_name, address, telephone, city_id FROM owner WHERE id = ?",
        ).use { statement ->
            statement.setLong(1, id)
            statement.executeQuery().use { resultSet ->
                check(resultSet.next()) { "owner $id not found" }
                Owner(
                    resultSet.getLong(1),
                    resultSet.getString(2),
                    resultSet.getString(3),
                    resultSet.getString(4),
                    Params.toggleTelephone(resultSet.getString(5)),
                    City(resultSet.getLong(6), null),
                )
            }
        }
        connection.prepareStatement("UPDATE owner SET telephone = ? WHERE id = ?").use { statement ->
            statement.setString(1, owner.telephone)
            statement.setLong(2, id)
            statement.executeUpdate()
        }
        owner
    }

    fun batchInsert(batchBase: Int) = inTransaction { connection ->
        connection.insertReturningKeys("visit", "pet_id, visit_date, description", 3, Dataset.BATCH_SIZE) { base, index ->
            setLong(base + 1, Params.petIdForBatch(batchBase, index))
            setObject(base + 2, Dataset.visitDate(batchBase + index))
            setString(base + 3, Dataset.visitDescription(batchBase + index))
        }
    }

    fun multiStatement(petId: Long) = inTransaction { connection ->
        val description = Dataset.visitDescription(petId)
        val id = connection.prepareStatement(
            "INSERT INTO visit (pet_id, visit_date, description) VALUES (?, ?, ?)",
            Statement.RETURN_GENERATED_KEYS,
        ).use { insert ->
            insert.setLong(1, petId)
            insert.setObject(2, Dataset.visitDate(petId))
            insert.setString(3, description)
            insert.executeUpdate()
            insert.generatedKeys.use { keys ->
                keys.next()
                keys.getLong(1)
            }
        }
        connection.prepareStatement("UPDATE visit SET description = ? WHERE id = ?").use { update ->
            update.setString(1, "$description (rechecked)")
            update.setLong(2, id)
            update.executeUpdate()
        }
        id
    }

    fun graphInsert(graphs: List<Params.GraphInsert>) = inTransaction { connection ->
        val ownerIds = connection.insertReturningKeys(
            "owner", "first_name, last_name, address, telephone, city_id", 5, graphs.size,
        ) { base, index ->
            val graph = graphs[index]
            setString(base + 1, Dataset.firstName(graph.seed))
            setString(base + 2, Dataset.lastName(graph.seed))
            setString(base + 3, Dataset.address(graph.seed))
            setString(base + 4, Dataset.telephone(graph.seed))
            setLong(base + 5, graph.cityId)
        }
        val petIds = connection.insertReturningKeys(
            "pet", "name, birth_date, type_id, owner_id", 4, graphs.size,
        ) { base, index ->
            val graph = graphs[index]
            setString(base + 1, Dataset.petName(graph.seed))
            setObject(base + 2, Dataset.petBirthDate(graph.seed))
            setLong(base + 3, graph.typeId)
            setLong(base + 4, ownerIds[index])
        }
        connection.insertReturningKeys(
            "visit", "pet_id, visit_date, description", 3, graphs.size,
        ) { base, index ->
            val graph = graphs[index]
            setLong(base + 1, petIds[index])
            setObject(base + 2, Dataset.visitDate(graph.seed))
            setString(base + 3, Dataset.visitDescription(graph.seed))
        }
    }

    private fun <T> inTransaction(block: (Connection) -> T) =
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                block(connection).also { connection.commit() }
            } catch (e: Exception) {
                connection.rollback()
                throw e
            } finally {
                connection.autoCommit = true
            }
        }

    /** One INSERT with a row of parameters per index, whose generated keys come back with RETURNING. */
    private fun Connection.insertReturningKeys(
        table: String, columns: String, columnCount: Int, rowCount: Int,
        bind: PreparedStatement.(base: Int, index: Int) -> Unit,
    ): List<Long> {
        val tuple = List(columnCount) { "?" }.joinToString(prefix = "(", postfix = ")")
        val tuples = List(rowCount) { tuple }.joinToString()
        return prepareStatement("INSERT INTO $table ($columns) VALUES $tuples RETURNING id").use { statement ->
            repeat(rowCount) { index -> statement.bind(index * columnCount, index) }
            statement.executeQuery().use { keys -> keys.mapRows { getLong(1) } }
        }
    }

    private inline fun <T> ResultSet.mapRows(map: ResultSet.() -> T) =
        buildList { while (next()) add(map()) }

    private fun ResultSet.toPet() = Pet(
        getLong(1),
        getString(2),
        getObject(3, LocalDate::class.java),
        getLong(4),
        Owner(
            getLong(5),
            getString(6),
            getString(7),
            getString(8),
            getString(9),
            City(getLong(10), getString(11)),
        ),
    )
}
