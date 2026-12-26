package st.orm.benchmarks.hibernate;

/** Row shape of the selected columns workload; instantiated by Hibernate from the query select list. */
public record PetRow(String petName, String ownerLastName, String cityName) {
}
