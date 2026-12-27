package st.orm.benchmarks.forms.jimmer

import org.babyfish.jimmer.sql.Entity
import org.babyfish.jimmer.sql.Id

@Entity
interface Specialty {
    @Id
    val id: Long
    val name: String
}
