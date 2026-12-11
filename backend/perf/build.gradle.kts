plugins {
    java
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
}

tasks.bootJar { enabled = false }
tasks.resolveMainClassName { enabled = false }
tasks.jar { enabled = true }

dependencies {
    implementation(project(":libs:contracts"))
    implementation(project(":libs:common"))
    implementation("com.fasterxml.jackson.core:jackson-databind")
    implementation("org.apache.kafka:kafka-clients")

    testImplementation(libs.spring.boot.starter.test)
    testImplementation("org.apache.kafka:kafka-clients")
    testImplementation(libs.mysql.connector)
    testImplementation(project(":apps:spot-matching-engine"))
    testImplementation(libs.spring.boot.starter)
    testImplementation(libs.spring.kafka)
}

fun Test.benchmarkDefaults() {
    group = "performance"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform { includeTags("performance") }
    ignoreFailures = true
    testLogging {
        events("passed", "failed", "skipped", "standardOut")
        showStandardStreams = true
    }
    outputs.upToDateWhen { false }
    finalizedBy("perfReport")
}

tasks.register<Test>("perfStack") {
    benchmarkDefaults()
    description = "Chunk: the exchange end to end -- API, click to fill, settlement, sockets."
    filter {
        excludeTestsMatching("com.exchange.perf.engine.*")
        excludeTestsMatching("com.exchange.perf.BrokerLossBenchmark")
    }
}

tasks.register<Test>("perfEngine") {
    benchmarkDefaults()
    description = "Chunk: the matching engine alone -- throughput, stops, snapshots, recovery, memory."
    filter { includeTestsMatching("com.exchange.perf.engine.*") }
    mustRunAfter("perfStack")
    dependsOn("pauseStackConsumers")
    finalizedBy("resumeStackConsumers")
    maxHeapSize = "3g"
    setForkEvery(1L)
}

tasks.register<Test>("perfCluster") {
    benchmarkDefaults()
    description = "Chunk: a broker killed mid-stream (three-broker overlay, PERF_TOPOLOGY=cluster)."
    filter { includeTestsMatching("com.exchange.perf.BrokerLossBenchmark") }
    mustRunAfter("perfStack", "perfEngine")
}

val stackConsumers = listOf("spot-matching-engine", "spot-settlement", "market-data", "spot-copy")
val composeFull = listOf("docker", "compose", "-f", rootProject.projectDir.parentFile.resolve("docker-compose.yml").path, "--profile", "full")

tasks.register<Exec>("pauseStackConsumers") {
    description = "Stops the stack's engine and event consumers while the engine benchmarks run."
    commandLine(composeFull + "stop" + stackConsumers)
    mustRunAfter("perfStack")
}

tasks.register<Exec>("resumeStackConsumers") {
    description = "Starts them again."
    commandLine(composeFull + "start" + stackConsumers)
}

tasks.register<JavaExec>("perfClean") {
    group = "performance"
    description = "Cancels the engine benchmarks' resting orders on the running stack."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "com.exchange.perf.tools.ClearBenchmarkOrders"
}

tasks.register<JavaExec>("perfReport") {
    group = "performance"
    description = "Renders the performance report from the benchmarks' records."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "com.exchange.perf.report.ReportRenderer"
    args(rootProject.projectDir.parentFile.resolve("docs/reference/performance-report.md").path,
         project.projectDir.resolve("build/perf").path)
    mustRunAfter("perfStack", "perfEngine", "perfCluster")
}

fun benchmark(task: String, testClass: String, pausesStack: Boolean, what: String) {
    tasks.register<Test>(task) {
        group = "performance"
        description = what
        testClassesDirs = sourceSets["test"].output.classesDirs
        classpath = sourceSets["test"].runtimeClasspath
        useJUnitPlatform { includeTags("performance") }
        filter { includeTestsMatching("com.exchange.perf.$testClass") }
        maxHeapSize = "3g"
        testLogging {
            events("passed", "failed", "skipped", "standardOut")
            showStandardStreams = true
        }
        outputs.upToDateWhen { false }
        if (pausesStack) {
            dependsOn("pauseStackConsumers")
            finalizedBy("resumeStackConsumers")
        }
        finalizedBy("perfReport")
    }
}

benchmark("perfApi", "ApiLatencyBenchmark", false, "Signed order placement and depth reads over the public API.")
benchmark("perfOrderToFill", "OrderToFillBenchmark", false, "From a buy through web-bff to the socket saying FILLED.")
benchmark("perfSettlement", "SettlementBenchmark", false, "Fills a second into MySQL, and how far balances trail the book.")
benchmark("perfSockets", "SocketsBenchmark", false, "Market sockets one web-bff serves at once.")
benchmark("perfThroughput", "engine.ThroughputBenchmark", true, "Commands a second on one partition: the ceiling, a crossing mix, the spread.")
benchmark("perfStops", "engine.ConditionalOrderThroughputBenchmark", true, "What stop cascades cost the partition.")
benchmark("perfSnapshots", "engine.SnapshotOverheadBenchmark", true, "Throughput lost to snapshots at each snapshot-every.")
benchmark("perfRecovery", "engine.RecoveryBenchmark", true, "Seconds until a restarted engine answers.")
benchmark("perfMemory", "engine.MemoryFootprintBenchmark", false, "Heap per resting order and snapshot build time, by book depth.")

tasks.register("perf") {
    group = "performance"
    description = "Runs every performance benchmark against the running stack and writes docs/reference/performance-report.md."
    dependsOn("perfStack", "perfEngine", "perfCluster")
    finalizedBy("perfReport")
}
