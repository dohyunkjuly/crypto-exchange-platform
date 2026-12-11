pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "backend"

include(
    ":libs:contracts",
    ":libs:common",
    ":libs:core",
    ":libs:persistence",

    ":libs:domain:user",
    ":libs:domain:wallet",
    ":libs:domain:fee",
    ":libs:domain:spot",
    ":libs:domain:admin",
    ":libs:domain:copy",
    ":libs:domain:marketdata",

    ":apps:spot-open-api",
    ":apps:web-bff",
    ":apps:admin-bff",
    ":apps:spot-matching-engine",
    ":apps:spot-settlement",
    ":apps:spot-copy",
    ":apps:market-data",

    ":perf"
)
