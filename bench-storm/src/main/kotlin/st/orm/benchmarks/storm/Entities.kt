package st.orm.benchmarks.storm

import st.orm.Data
import st.orm.Entity
import st.orm.FK
import st.orm.GenerationStrategy.NONE
import st.orm.PK
import st.orm.Projected
import st.orm.Projection
import st.orm.ProjectionOf
import st.orm.Ref
import java.time.LocalDate

data class City(
    @PK val id: Long = 0,
    val name: String,
) : Entity<Long>

data class Owner(
    @PK val id: Long = 0,
    val firstName: String,
    val lastName: String,
    val address: String,
    val telephone: String,
    @FK val city: Ref<City>,
) : Entity<Long>

data class PetType(
    @PK val id: Long = 0,
    val name: String,
) : Entity<Long>

data class Pet(
    @PK val id: Long = 0,
    val name: String,
    val birthDate: LocalDate,
    @FK val type: Ref<PetType>,
    @FK val owner: Owner,
) : Entity<Long>

data class Visit(
    @PK val id: Long = 0,
    @FK val pet: Ref<Pet>,
    val visitDate: LocalDate,
    val description: String,
) : Entity<Long>

data class Specialty(
    @PK val id: Long = 0,
    val name: String,
) : Entity<Long>

data class Vet(
    @PK val id: Long = 0,
    val firstName: String,
    val lastName: String,
    @FK val city: Ref<City>,
) : Entity<Long>

data class VetSpecialtyPk(val vetId: Long, val specialtyId: Long)

/** The coupling table between vets and specialties: its primary key is its two foreign keys. */
data class VetSpecialty(
    @PK(generation = NONE) val id: VetSpecialtyPk,
    @FK val vet: Ref<Vet>,
    @FK val specialty: Ref<Specialty>,
) : Entity<VetSpecialtyPk>

/** The read shape of the object graph: an owner with its city and its pets. */
@ProjectionOf(Owner::class)
data class OwnerView(
    val id: Long,
    val firstName: String,
    val lastName: String,
    val address: String,
    val telephone: String,
    val city: City,
    val pets: List<PetView>,
) : Projection<Long>

@ProjectionOf(Pet::class)
data class PetView(
    val id: Long,
    val name: String,
    val birthDate: LocalDate,
    val type: Ref<PetType>,
) : Projection<Long>

/** A pet in one flat row, with the names of its owner and of the city its owner lives in. */
@ProjectionOf(Pet::class)
data class PetSummary(
    @Projected("name") val petName: String,
    @Projected("owner.lastName") val ownerLastName: String,
    @Projected("owner.city.name") val cityName: String,
) : Data

/**
 * The read shape of the many-to-many workload: a vet with its specialties, read through the coupling table. The
 * lists are short and the vets few, so they are read in the statement of the vets.
 */
@ProjectionOf(Vet::class)
data class VetView(
    val id: Long,
    val firstName: String,
    val lastName: String,
    @Projected(joined = true) val specialties: List<Specialty>,
) : Projection<Long>
