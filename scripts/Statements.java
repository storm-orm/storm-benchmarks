import java.sql.DriverManager;
import java.util.List;

/**
 * Calls every workload of one benchmark class, with a marker before each call in the statement log of PostgreSQL.
 * scripts/statements.sh starts it with the class path of the module, and scripts/statements.py reads the log.
 */
public class Statements {

    private static final List<String> WORKLOADS = List.of("singleRowById", "joinWithMapping100", "selectedColumns",
            "dynamic", "keyset", "objectGraph", "manyToMany", "updateById", "batchInsert", "multiStatement",
            "graphInsert");

    /**
     * The statements of a workload can differ from call to call: the dynamic query has other filters, and a
     * sequence that hands out ids in blocks is not asked every time. They come round within this number of calls.
     */
    private static final int CALLS = 8;

    public static void main(String[] args) throws Exception {
        var library = args[0];
        var type = Class.forName(args[1]);
        var benchmark = type.getConstructor().newInstance();
        type.getMethod("setUp").invoke(benchmark);
        try (var connection = DriverManager.getConnection(System.getProperty("bench.jdbc.url"), "bench", "bench");
                var marker = connection.createStatement()) {
            for (var workload : WORKLOADS) {
                // What a library does only once is not part of the workload.
                type.getMethod(workload).invoke(benchmark);
                for (int call = 0; call < CALLS; call++) {
                    marker.execute("SELECT 'call " + library + " " + workload + "'");
                    type.getMethod(workload).invoke(benchmark);
                }
                marker.execute("SELECT 'call end'");
            }
        }
        // The next library finds the data as this one did.
        type.getMethod("resetInsertedRows").invoke(benchmark);
        System.exit(0);
    }
}
