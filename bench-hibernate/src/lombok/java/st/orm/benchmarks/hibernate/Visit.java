package st.orm.benchmarks.hibernate;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.Getter;
import lombok.Setter;
import jakarta.persistence.ManyToOne;

import java.time.LocalDate;

@Entity
@Getter
public class Visit {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    private Pet pet;

    private LocalDate visitDate;

    @Setter
    private String description;

    protected Visit() {
    }

    public Visit(Pet pet, LocalDate visitDate, String description) {
        this.pet = pet;
        this.visitDate = visitDate;
        this.description = description;
    }
}
