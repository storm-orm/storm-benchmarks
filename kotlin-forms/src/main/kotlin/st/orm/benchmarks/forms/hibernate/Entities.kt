package st.orm.benchmarks.forms.hibernate

import jakarta.persistence.CascadeType
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.JoinTable
import jakarta.persistence.ManyToMany
import jakarta.persistence.ManyToOne
import jakarta.persistence.OneToMany
import org.hibernate.annotations.DynamicUpdate
import java.time.LocalDate

/**
 * The entities in the form the Kotlin documentation gives for JPA: regular classes with mutable properties and a
 * nullable generated id. The kotlin-jpa plugin opens the classes and adds the constructor without arguments.
 */
@Entity
class City(
    var name: String,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
}

@Entity
@DynamicUpdate
class Owner(
    var firstName: String,
    var lastName: String,
    var address: String,
    var telephone: String,
    @ManyToOne(fetch = FetchType.LAZY)
    var city: City,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    var id: Long? = null

    @OneToMany(mappedBy = "owner", cascade = [CascadeType.PERSIST])
    var pets: MutableList<Pet> = mutableListOf()
}

@Entity
class PetType(
    var name: String,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
}

@Entity
class Pet(
    var name: String,
    var birthDate: LocalDate,
    @ManyToOne(fetch = FetchType.LAZY)
    var type: PetType,
    @ManyToOne(fetch = FetchType.LAZY)
    var owner: Owner,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    var id: Long? = null

    @OneToMany(mappedBy = "pet", cascade = [CascadeType.PERSIST])
    var visits: MutableList<Visit> = mutableListOf()
}

@Entity
class Visit(
    @ManyToOne(fetch = FetchType.LAZY)
    var pet: Pet,
    var visitDate: LocalDate,
    var description: String,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    var id: Long? = null
}

data class PetRow(val petName: String, val ownerLastName: String, val cityName: String)

@Entity
class Specialty(
    var name: String,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
}

/** A vet with its specialties, which the join table `vet_specialty` connects. */
@Entity
class Vet(
    var firstName: String,
    var lastName: String,
    @ManyToOne(fetch = FetchType.LAZY)
    var city: City,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null

    @ManyToMany
    @JoinTable(
        name = "vet_specialty",
        joinColumns = [JoinColumn(name = "vet_id")],
        inverseJoinColumns = [JoinColumn(name = "specialty_id")],
    )
    var specialties: MutableList<Specialty> = mutableListOf()
}
