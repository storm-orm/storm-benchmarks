package st.orm.benchmarks.jimmer;

import org.babyfish.jimmer.sql.Entity;
import org.babyfish.jimmer.sql.Id;
import org.babyfish.jimmer.sql.JoinTable;
import org.babyfish.jimmer.sql.ManyToMany;
import org.babyfish.jimmer.sql.ManyToOne;

import java.util.List;

/** A vet with its specialties, which the join table {@code vet_specialty} connects. */
@Entity
public interface Vet {

    @Id
    long id();

    String firstName();

    String lastName();

    @ManyToOne
    City city();

    @ManyToMany
    @JoinTable(name = "vet_specialty", joinColumnName = "vet_id", inverseJoinColumnName = "specialty_id")
    List<Specialty> specialties();
}
