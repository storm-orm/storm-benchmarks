package st.orm.benchmarks.forms.hibernate

import org.hibernate.SessionFactory
import st.orm.benchmarks.common.Dataset
import st.orm.benchmarks.common.Params

/** The queries of HibernateBenchmark, in Kotlin. */
class HibernateQueries(private val sessionFactory: SessionFactory) {

    fun singleRowById(id: Long) =
        sessionFactory.fromSession { session -> session.find(Visit::class.java, id) }

    fun joinWithMapping(base: Long, rows: Int) = sessionFactory.fromSession { session ->
        session.createSelectionQuery(
            "from Pet p join fetch p.owner o join fetch o.city where p.id > :base and p.id <= :top",
            Pet::class.java,
        )
            .setParameter("base", base)
            .setParameter("top", base + rows)
            .resultList
    }

    data class PetRow(val petName: String, val ownerLastName: String, val cityName: String)

    fun selectedColumns(cityId: Long) = sessionFactory.fromSession { session ->
        session.createSelectionQuery(
            "select p.name, o.lastName, c.name from Pet p join p.owner o join o.city c where c.id = :cityId",
            PetRow::class.java,
        )
            .setParameter("cityId", cityId)
            .resultList
    }

    fun dynamic(filter: Params.DynamicFilter): List<PetRow> {
        val hql = buildString {
            append("select p.name, o.lastName, c.name from Pet p join p.owner o join o.city c where o.city.id = :cityId")
            if (filter.byDate) append(" and p.birthDate >= :minDate")
            if (filter.byType) append(" and p.type.id = :typeId")
        }
        return sessionFactory.fromSession { session ->
            val query = session.createSelectionQuery(hql, PetRow::class.java)
                .setParameter("cityId", filter.cityId)
            if (filter.byDate) query.setParameter("minDate", filter.minBirthDate)
            if (filter.byType) query.setParameter("typeId", filter.typeId)
            query.resultList
        }
    }

    fun keyset(cursor: Long) = sessionFactory.fromSession { session ->
        session.createSelectionQuery(
            // The literal limit lets PostgreSQL settle on a cached generic plan.
            "from Pet p join fetch p.owner o join fetch o.city where p.id > :cursor order by p.id limit ${Dataset.PAGE_SIZE}",
            Pet::class.java,
        )
            .setParameter("cursor", cursor)
            .resultList
    }

    fun objectGraph(cityId: Long) = sessionFactory.fromSession { session ->
        session.createSelectionQuery(
            "from Owner o join fetch o.pets join fetch o.city where o.city.id = :cityId order by o.id",
            Owner::class.java,
        )
            .setParameter("cityId", cityId)
            .resultList
    }

    fun manyToMany(cityId: Long) = sessionFactory.fromSession { session ->
        session.createSelectionQuery(
            "from Vet v left join fetch v.specialties where v.city.id = :cityId order by v.id",
            Vet::class.java,
        )
            .setParameter("cityId", cityId)
            .resultList
    }

    // Dirty checking: the flush at commit detects the change and issues the UPDATE.
    fun updateById(id: Long) = sessionFactory.fromTransaction { session ->
        session.find(Owner::class.java, id).apply {
            telephone = Params.toggleTelephone(telephone)
        }
    }

    fun batchInsert(base: Int) = sessionFactory.fromTransaction { session ->
        val visits = List(Dataset.BATCH_SIZE) { i ->
            val pet = session.getReference(Pet::class.java, Params.petIdForBatch(base, i))
            Visit(pet, Dataset.visitDate(base + i), Dataset.visitDescription(base + i))
        }
        visits.forEach { session.persist(it) }
        session.flush()
        visits.map { it.id!! }
    }

    fun multiStatement(petId: Long) = sessionFactory.fromTransaction { session ->
        val pet = session.getReference(Pet::class.java, petId)
        val visit = Visit(pet, Dataset.visitDate(petId), Dataset.visitDescription(petId))
        session.persist(visit)
        session.flush()
        // The persisted instance is managed with its id assigned; amend it and let dirty checking flush.
        visit.description += " (rechecked)"
        visit.id!!
    }

    fun graphInsert(graphs: List<Params.GraphInsert>) = sessionFactory.fromTransaction { session ->
        val visits = graphs.map { graph ->
            val seed = graph.seed
            val owner = Owner(
                Dataset.firstName(seed), Dataset.lastName(seed), Dataset.address(seed), Dataset.telephone(seed),
                session.getReference(City::class.java, graph.cityId),
            )
            val pet = Pet(
                Dataset.petName(seed), Dataset.petBirthDate(seed),
                session.getReference(PetType::class.java, graph.typeId), owner,
            )
            owner.pets.add(pet)
            val visit = Visit(pet, Dataset.visitDate(seed), Dataset.visitDescription(seed))
            pet.visits.add(visit)
            // Cascade persist walks owner -> pets -> visits, ordering the inserts and batching by type.
            session.persist(owner)
            visit
        }
        session.flush()
        visits.map { it.id!! }
    }
}
