plugins {
    java
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
}

dependencies {
    implementation(project(":libs:contracts"))
    implementation(project(":libs:common"))

    implementation(libs.spring.boot.starter)
    implementation(libs.spring.kafka)

    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.web)

    implementation(libs.aws.s3)

    testImplementation(libs.spring.boot.starter.test)
}
