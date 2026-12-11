plugins {
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.spring.dependency.management) apply false
    alias(libs.plugins.protobuf) apply false
}

subprojects {
    group = "com.exchange"
    version = "0.1.0-SNAPSHOT"

    plugins.withType<JavaPlugin> {
        extensions.configure<JavaPluginExtension> {
            toolchain {
                languageVersion = JavaLanguageVersion.of(21)
            }
        }

        tasks.withType<Test>().configureEach {
            if (!name.startsWith("perf") && name != "seedMarketData") {
                useJUnitPlatform {
                    excludeTags("performance", "seed")
                }
            } else {
                useJUnitPlatform()
            }
        }
    }

    tasks.matching { it.name == "bootRun" }.configureEach {
        (this as JavaExec).workingDir = rootProject.projectDir
    }
}
