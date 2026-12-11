plugins {
    java
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
}

dependencies {
    implementation(project(":libs:core"))
    implementation(project(":libs:persistence"))
    implementation(project(":libs:domain:user"))
    implementation(project(":libs:domain:wallet"))
    implementation(project(":libs:domain:fee"))
    implementation(project(":libs:domain:spot"))
    implementation(project(":libs:domain:copy"))
    implementation(project(":libs:domain:marketdata"))

    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.websocket)
    implementation(libs.spring.boot.starter.mail)
    implementation(libs.spring.kafka)
    implementation(libs.spring.boot.starter.data.redis)
    implementation(project(":libs:contracts"))
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.springdoc.openapi)
    implementation(libs.spring.security.crypto)
    implementation(libs.spring.security.oauth2.jose)

    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)

    testImplementation(libs.spring.boot.starter.test)
}
