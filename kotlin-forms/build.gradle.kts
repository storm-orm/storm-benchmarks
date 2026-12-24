// The queries of the libraries that the suite runs from Java, written in Kotlin. They are not
// benchmarked: a test runs each of them once against the database, with the checks of the suite.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.jpa)
    alias(libs.plugins.ksp)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":bench-common"))
    implementation(libs.hibernate.core)
    // The table classes that jOOQ generates from the schema.
    implementation(project(":bench-jooq"))
    implementation(libs.jooq)
    implementation(libs.jimmer.sql.kotlin)
    ksp(libs.jimmer.ksp)
    runtimeOnly(libs.jackson.databind)
    runtimeOnly(libs.pgjdbc)
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    providers.systemProperty("bench.jdbc.url").orNull?.let { systemProperty("bench.jdbc.url", it) }
}
