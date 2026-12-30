package st.orm.benchmarks.hibernate;

import org.hibernate.SessionFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;

/**
 * Reads the type of a pet and the city of an owner for the checks of the set-up. The entities have an accessor for
 * what the workloads use, and none of them uses these.
 */
final class Loaded {

    static long typeId(Pet pet, SessionFactory sessionFactory) {
        return ((PetType) property(Pet.class, pet, "type", sessionFactory)).getId();
    }

    static String cityName(Pet pet, SessionFactory sessionFactory) {
        return cityName((Owner) property(Pet.class, pet, "owner", sessionFactory), sessionFactory);
    }

    static String cityName(Owner owner, SessionFactory sessionFactory) {
        return ((City) property(Owner.class, owner, "city", sessionFactory)).getName();
    }

    private static <T> Object property(Class<T> type, T entity, String name, SessionFactory sessionFactory) {
        return sessionFactory.unwrap(SessionFactoryImplementor.class).getMappingMetamodel()
                .getEntityDescriptor(type).getPropertyValue(entity, name);
    }

    private Loaded() {
    }
}
