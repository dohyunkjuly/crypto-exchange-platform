plugins {
    `java-library`
    alias(libs.plugins.spring.dependency.management)
}

dependencyManagement {
    imports {
        mavenBom("org.springframework.boot:spring-boot-dependencies:${libs.versions.springBoot.get()}")
    }
}

dependencies {
    api(project(":libs:common"))
    api(libs.spring.boot.starter.data.jpa)

    implementation(project(":libs:domain:wallet"))
    implementation(project(":libs:domain:fee"))
    implementation(project(":libs:domain:marketdata"))
    implementation("com.fasterxml.jackson.core:jackson-annotations")
    implementation(project(":libs:contracts"))
    implementation(libs.spring.kafka)

    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.spring.boot.starter.test)
}
