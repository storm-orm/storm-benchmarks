plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ksp)
    alias(libs.plugins.storm)
    alias(libs.plugins.jmh)
}

kotlin {
    jvmToolchain(21)
}

configurations["jmhImplementation"].extendsFrom(configurations["implementation"])
configurations["jmhRuntimeOnly"].extendsFrom(configurations["runtimeOnly"])

dependencies {
    implementation(project(":bench-common"))
    runtimeOnly(libs.storm.postgresql)
    // Storm 1.14 keeps the engine off the application's compile classpath, so the benchmarks
    // compile against the storm-kotlin facade alone and the st.orm plugin supplies storm-core at
    // runtime. Only the jmh source set opts back in, for the engine-level SqlInterceptor printSql
    // uses to dump the generated statements.
    jmhImplementation(libs.storm.core)
}

tasks.register<JavaExec>("printSql") {
    description = "Runs every Storm workload once and prints the generated SQL."
    classpath = sourceSets["jmh"].runtimeClasspath
    mainClass = "st.orm.benchmarks.storm.PrintSqlKt"
    providers.systemProperty("bench.jdbc.url").orNull?.let { systemProperty("bench.jdbc.url", it) }
}

tasks.register<JavaExec>("profileHotLoop") {
    description = "Dedicated hot loops over the by-id build path, one JIT profile per variant."
    classpath = sourceSets["jmh"].runtimeClasspath
    mainClass = "st.orm.benchmarks.storm.ProfileHotLoopKt"
}

tasks.register<JavaExec>("profileSplit") {
    description = "Splits Storm's per-query cost into build versus execution plus hydration."
    classpath = sourceSets["jmh"].runtimeClasspath
    mainClass = "st.orm.benchmarks.storm.ProfileSplitKt"
}

tasks.register<JavaExec>("profileGraphInsert") {
    description = "Splits the graphInsert cost into write-set discovery versus the underlying batched inserts."
    classpath = sourceSets["jmh"].runtimeClasspath
    mainClass = "st.orm.benchmarks.storm.ProfileGraphInsertKt"
    if (project.hasProperty("jfr")) {
        jvmArgs("-XX:StartFlightRecording=filename=${layout.buildDirectory.get()}/graphinsert.jfr,settings=profile")
    }
    (project.findProperty("only") as String?)?.let { systemProperty("profile.only", it) }
    (project.findProperty("iterations") as String?)?.let { systemProperty("profile.iterations", it) }
}

jmh {
    resultFormat.set("JSON")
    resultsFile.set(layout.buildDirectory.file("results/${project.name}.json"))
    (project.findProperty("benchIncludes") as String?)?.let { includes.add(it) }
    providers.systemProperty("bench.jdbc.url").orNull?.let { url ->
        jvmArgsAppend.add("-Dbench.jdbc.url=$url")
    }
    if (project.hasProperty("sample")) {
        benchmarkMode.set(listOf("sample"))
    }
    (project.findProperty("benchThreads") as String?)?.let { threads.set(it.toInt()) }
    if (project.hasProperty("quick")) {
        fork.set(1)
        warmupIterations.set(2)
        warmup.set("1s")
        iterations.set(3)
        timeOnIteration.set("1s")
    }
    // Opt-in A/B mode (-PabGc): deterministic GC + fixed heap to cut pause-driven variance, plus the
    // allocation profiler for a variance-free bytes/op read. Off by default so normal suite runs are unaffected.
    if (project.hasProperty("abGc")) {
        jvmArgsAppend.add("-XX:+UseParallelGC")
        jvmArgsAppend.add("-Xms4g")
        jvmArgsAppend.add("-Xmx4g")
        profilers.add("gc")
    }
}

tasks.register<JavaExec>("profileGrouped") {
    description = "Compares the ways to read owners with their pets: plain, ordered, grouped, and as a projection."
    classpath = sourceSets["jmh"].runtimeClasspath
    mainClass = "st.orm.benchmarks.storm.ProfileGroupedKt"
}

tasks.register<JavaExec>("profileAlloc") {
    description = "Splits the point-read allocation into build versus execute phases with precise counters."
    classpath = sourceSets["jmh"].runtimeClasspath
    mainClass = "st.orm.benchmarks.storm.ProfileAllocKt"
    if (project.hasProperty("jfr")) {
        jvmArgs("-XX:StartFlightRecording=filename=${layout.buildDirectory.get()}/alloc.jfr,settings=profile")
    }
    (project.findProperty("only") as String?)?.let { systemProperty("profile.only", it) }
    (project.findProperty("iterations") as String?)?.let { systemProperty("profile.iterations", it) }
}
