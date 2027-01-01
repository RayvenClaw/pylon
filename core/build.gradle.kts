plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.serialization)
}

// Everything that is said to a Proxmox server, without anything of Android: tested on the desktop.
java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

dependencies {
    api(libs.serialization.json)
    api(libs.okhttp)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.okhttp.tls)
}

// with PYLON_LAB=1 the tests also run against the two nodes of scripts/lab
tasks.test {
    val lab = providers.environmentVariable("PYLON_LAB").orNull
    inputs.property("lab", lab ?: "")
    if (lab != null) outputs.upToDateWhen { false }
    testLogging { showStandardStreams = lab != null; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
