import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

allprojects {
    repositories {
        google()
        mavenCentral()
    }
}

val newBuildDir: Directory =
    rootProject.layout.buildDirectory
        .dir("../../build")
        .get()
rootProject.layout.buildDirectory.value(newBuildDir)

subprojects {
    val newSubprojectBuildDir: Directory = newBuildDir.dir(project.name)
    project.layout.buildDirectory.value(newSubprojectBuildDir)

    // AGP can raise a plugin's Java target while Kotlin still targets 1.8.
    tasks.withType<KotlinCompile>().configureEach {
        val javaTask = tasks.named<JavaCompile>(name.replace("Kotlin", "JavaWithJavac"))
        compilerOptions.jvmTarget.set(JvmTarget.fromTarget(javaTask.get().targetCompatibility))
    }
}
subprojects {
    project.evaluationDependsOn(":app")
}

tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}
