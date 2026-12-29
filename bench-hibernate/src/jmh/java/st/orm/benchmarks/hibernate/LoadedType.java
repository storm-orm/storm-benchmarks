package st.orm.benchmarks.hibernate;

import org.hibernate.SessionFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;

/**
 * Reads the type of a pet for the checks of the set-up. The entity has an accessor for what the workloads use, and
 * none of them uses the type.
 */
final class LoadedType {

    static long idOf(Pet pet, SessionFactory sessionFactory) {
        PetType type = (PetType) sessionFactory.unwrap(SessionFactoryImplementor.class).getMappingMetamodel()
                .getEntityDescriptor(Pet.class).getPropertyValue(pet, "type");
        return type.getId();
    }

    private LoadedType() {
    }
}
