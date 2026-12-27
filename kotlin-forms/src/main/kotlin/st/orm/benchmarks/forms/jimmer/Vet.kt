package st.orm.benchmarks.forms.jimmer

import org.babyfish.jimmer.sql.Entity
import org.babyfish.jimmer.sql.Id
import org.babyfish.jimmer.sql.JoinTable
import org.babyfish.jimmer.sql.ManyToMany
import org.babyfish.jimmer.sql.ManyToOne

/** A vet with its specialties, which the join table `vet_specialty` connects. */
@Entity
interface Vet {
    @Id
    val id: Long
    val firstName: String
    val lastName: String
    @ManyToOne
    val city: City
    @ManyToMany
    @JoinTable(name = "vet_specialty", joinColumnName = "vet_id", inverseJoinColumnName = "specialty_id")
    val specialties: List<Specialty>
}
