plugins {
    java
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
}

dependencies {
    implementation(project(":libs:core"))
    implementation(project(":libs:persistence"))
    implementation(project(":libs:domain:copy"))
    implementation(project(":libs:domain:spot"))
    implementation(project(":libs:domain:wallet"))
    implementation(project(":libs:domain:fee"))
    implementation(project(":libs:domain:user"))

    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.web)

    testImplementation(libs.spring.boot.starter.test)
}
