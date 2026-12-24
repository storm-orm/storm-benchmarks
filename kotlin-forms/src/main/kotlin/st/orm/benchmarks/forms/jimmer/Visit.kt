package st.orm.benchmarks.forms.jimmer

import org.babyfish.jimmer.sql.Entity
import org.babyfish.jimmer.sql.GeneratedValue
import org.babyfish.jimmer.sql.GenerationType
import org.babyfish.jimmer.sql.Id
import org.babyfish.jimmer.sql.ManyToOne
import java.time.LocalDate

@Entity
interface Visit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long
    @ManyToOne
    val pet: Pet
    val visitDate: LocalDate
    val description: String
}
