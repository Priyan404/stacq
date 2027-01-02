plugins {
    alias(libs.plugins.jvm)
    application
}

// The very code the app reads papers with, so both understand them alike.
val shared by tasks.registering(Sync::class) {
    from("../app/src/main/kotlin") { include(listOf("Paper", "Pack", "Cover", "Questions", "Programmes", "Syllabus", "Names").map { "com/stacq/ptu/data/$it.kt" }) }
    into(layout.buildDirectory.dir("shared"))
}

kotlin {
    compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 }
    sourceSets.main { kotlin.srcDir(shared) }
}
java { targetCompatibility = JavaVersion.VERSION_17; sourceCompatibility = JavaVersion.VERSION_17 }

application { mainClass = "desk.MainKt" }

dependencies {
    implementation(libs.pdfbox)
    implementation(libs.json)
}

/** Puts everything "Bulk upload.bat" needs into one folder. */
tasks.register<Sync>("bulk") {
    from(tasks.jar)
    from(configurations.runtimeClasspath)
    into(rootProject.file("bulk"))
}

// The same project the app talks to.
tasks.processResources { from("../app/google-services.json") }

/** The app's lists of courses and subjects, for the admin site. */
tasks.register<JavaExec>("lists") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "desk.Lists"
    args(rootProject.file("admin/lists.json").path)
}
