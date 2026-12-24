package st.orm.benchmarks.forms.jimmer

import org.babyfish.jimmer.sql.Entity
import org.babyfish.jimmer.sql.GeneratedValue
import org.babyfish.jimmer.sql.GenerationType
import org.babyfish.jimmer.sql.Id
import org.babyfish.jimmer.sql.ManyToOne
import org.babyfish.jimmer.sql.OneToMany

@Entity
interface Owner {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long
    val firstName: String
    val lastName: String
    val address: String
    val telephone: String
    @ManyToOne
    val city: City
    @OneToMany(mappedBy = "owner")
    val pets: List<Pet>
}
