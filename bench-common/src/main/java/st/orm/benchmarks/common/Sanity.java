package st.orm.benchmarks.common;

import java.util.List;
import java.util.function.Function;
import java.util.function.ToLongFunction;

/**
 * Result-shape assertions run once per trial before measurement starts. A
 * workload that returns the wrong number of rows fails the benchmark instead
 * of silently producing numbers for different work.
 */
public final class Sanity {

    /**
     * Verifies the result of every workload.
     *
     * <p>The type of a pet and the city of an owner are among them: a library that leaves one of them out reads less
     * than the others.</p>
     *
     * @param typeIdOf returns the id of the type of a pet.
     * @param cityNameOf returns the name of the city of the owner of a pet, without loading it.
     * @param typeIdsOf returns the ids of the types of the pets of an owner of the object graph.
     * @param graphCityNameOf returns the name of the city of an owner of the object graph, without loading it.
     * @param <P> the type of the pets.
     * @param <O> the type of the owners with their pets.
     */
    public static <P, O> void verify(Object singleRow, List<P> joined10, List<P> joined100, List<P> joined1000,
                                     List<?> projected, List<?> inserted, Object updated, List<O> graph,
                                     List<P> keyset, List<?> dynamic, Object multiStatement, List<?> graphInsert,
                                     ToLongFunction<P> typeIdOf, Function<P, String> cityNameOf,
                                     Function<O, List<Long>> typeIdsOf, Function<O, String> graphCityNameOf) {
        require(singleRow != null, "singleRowById returned no row");
        require(joined10.size() == 10, "joinWithMapping10 returned " + joined10.size() + " rows, expected 10");
        require(joined100.size() == 100, "joinWithMapping100 returned " + joined100.size() + " rows, expected 100");
        require(joined1000.size() == 1000, "joinWithMapping1000 returned " + joined1000.size() + " rows, expected 1000");
        require(projected.size() == Dataset.PETS_PER_CITY,
                "selectedColumns returned " + projected.size() + " rows, expected " + Dataset.PETS_PER_CITY);
        require(inserted.size() == Dataset.BATCH_SIZE,
                "batchInsert returned " + inserted.size() + " ids, expected " + Dataset.BATCH_SIZE);
        require(updated != null, "updateById returned no result");
        require(graph.size() == Dataset.OWNERS_PER_CITY,
                "objectGraph returned " + graph.size() + " owners, expected " + Dataset.OWNERS_PER_CITY);
        require(keyset.size() == Dataset.PAGE_SIZE,
                "keyset returned " + keyset.size() + " rows, expected " + Dataset.PAGE_SIZE);
        // The sanity call always sees dynamic-filter combination 0 (city only), so its count is deterministic.
        require(dynamic.size() == Dataset.PETS_PER_CITY,
                "dynamic returned " + dynamic.size() + " rows, expected " + Dataset.PETS_PER_CITY);
        require(multiStatement != null, "multiStatement returned no result");
        // One returned visit id per graph; the foreign keys make each visit unwritable unless its new pet, and
        // that pet's new owner, were inserted first, so a full-size list proves every graph committed.
        require(graphInsert.size() == Dataset.GRAPH_SIZE,
                "graphInsert returned " + graphInsert.size() + " visit ids, expected " + Dataset.GRAPH_SIZE);
        verifyTypes("joinWithMapping10", joined10, typeIdOf);
        verifyTypes("joinWithMapping100", joined100, typeIdOf);
        verifyTypes("joinWithMapping1000", joined1000, typeIdOf);
        verifyTypes("keyset", keyset, typeIdOf);
        verifyCities("joinWithMapping10", joined10, cityNameOf);
        verifyCities("joinWithMapping100", joined100, cityNameOf);
        verifyCities("joinWithMapping1000", joined1000, cityNameOf);
        verifyCities("keyset", keyset, cityNameOf);
        verifyCities("objectGraph", graph, graphCityNameOf);
        for (O owner : graph) {
            verifyTypes("objectGraph", typeIdsOf.apply(owner), typeId -> typeId);
        }
    }

    /**
     * Verifies the many-to-many workload: every vet of the city is there, also the ones without a specialty, and
     * the lists hold the specialties of all of them.
     *
     * @param vets the number of vets the workload returned.
     * @param specialties the number of specialties in the lists of those vets together.
     */
    public static void verifyManyToMany(int vets, int specialties) {
        require(vets == Dataset.VETS_PER_CITY,
                "manyToMany returned " + vets + " vets, expected " + Dataset.VETS_PER_CITY);
        require(specialties == Dataset.VET_SPECIALTIES_PER_CITY,
                "manyToMany returned " + specialties + " specialties, expected " + Dataset.VET_SPECIALTIES_PER_CITY);
    }

    private static <P> void verifyTypes(String workload, List<P> pets, ToLongFunction<P> typeIdOf) {
        for (P pet : pets) {
            long typeId = typeIdOf.applyAsLong(pet);
            require(typeId >= 1 && typeId <= Dataset.PET_TYPES, workload + " returned a pet with type " + typeId);
        }
    }

    private static <T> void verifyCities(String workload, List<T> rows, Function<T, String> cityNameOf) {
        for (T row : rows) {
            require(cityNameOf.apply(row) != null, workload + " returned an owner without the name of its city");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException("Sanity check failed: " + message);
        }
    }

    private Sanity() {
    }
}
