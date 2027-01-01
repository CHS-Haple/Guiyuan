pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        exclusiveContent {
            forRepository {
                maven {
                    name = "LibXposedMavenCentral"
                    url = uri("https://repo.maven.apache.org/maven2")
                }
            }
            filter {
                includeGroup("io.github.libxposed")
            }
        }
        exclusiveContent {
            forRepository {
                maven {
                    name = "MiuixGitHubPackages"
                    url = uri("https://maven.pkg.github.com/compose-miuix-ui/miuix")
                    credentials {
                        val miuixToken =
                            providers.environmentVariable("MIUIX_GITHUB_TOKEN").orNull?.takeIf { it.isNotBlank() }
                        val githubToken =
                            providers.environmentVariable("GITHUB_TOKEN").orNull?.takeIf { it.isNotBlank() }
                        username = when {
                            miuixToken != null ->
                                providers.environmentVariable("MIUIX_GITHUB_ACTOR").orNull?.takeIf { it.isNotBlank() }
                                    ?: providers.environmentVariable("GITHUB_ACTOR").orNull?.takeIf { it.isNotBlank() }
                            githubToken != null ->
                                providers.environmentVariable("GITHUB_ACTOR").orNull?.takeIf { it.isNotBlank() }
                                    ?: providers.environmentVariable("MIUIX_GITHUB_ACTOR").orNull?.takeIf { it.isNotBlank() }
                            else -> providers.gradleProperty("gpr.user").orNull?.takeIf { it.isNotBlank() }
                        }
                        password = miuixToken ?: githubToken
                            ?: providers.gradleProperty("gpr.key").orNull?.takeIf { it.isNotBlank() }
                    }
                }
            }
            filter {
                includeVersionByRegex("top\\.yukonga\\.miuix\\.kmp", "miuix-.*", ".*-SNAPSHOT")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "Guiyuan"
include(":app")

// Opt-in source-matched MIUIX graph; keep the existing gy.os4.* build-tool inputs.
// The default app still uses published MIUIX packages.
providers.gradleProperty("gy.os4.miuixDir").orNull?.takeIf(String::isNotBlank)?.let { source ->
    val miuix = file(source)
    // Native Glass is source-substituted at the same pinned revision; Guiyuan extensions
    // live in a separate package to avoid duplicate JVM classes.
    val requiredSourceModules = listOf(
        "miuix-core",
        "miuix-ui",
        "miuix-blur",
        "miuix-preference",
        "miuix-icons-symbol",
        "miuix-nav",
        "miuix-material",
        "miuix-squircle",
        "miuix-glass",
    )
    val missingSourceModules = requiredSourceModules.filterNot { module ->
        miuix.resolve("$module/build.gradle.kts").isFile
    }
    require(missingSourceModules.isEmpty()) {
        "gy.os4.miuixDir is missing MIUIX source modules: ${missingSourceModules.joinToString()}"
    }

    includeBuild(miuix) {
        dependencySubstitution {
            requiredSourceModules.forEach { name ->
                substitute(module("top.yukonga.miuix.kmp:$name-android")).using(project(":$name"))
            }
        }
    }
}
