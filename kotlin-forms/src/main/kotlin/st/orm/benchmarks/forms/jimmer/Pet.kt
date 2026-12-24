package st.orm.benchmarks.forms.jimmer

import org.babyfish.jimmer.sql.Entity
import org.babyfish.jimmer.sql.GeneratedValue
import org.babyfish.jimmer.sql.GenerationType
import org.babyfish.jimmer.sql.Id
import org.babyfish.jimmer.sql.ManyToOne
import java.time.LocalDate

@Entity
interface Pet {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long
    val name: String
    val birthDate: LocalDate
    @ManyToOne
    val type: PetType
    @ManyToOne
    val owner: Owner
}
