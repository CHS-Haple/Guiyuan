import org.gradle.api.artifacts.ExternalModuleDependency
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedDependencyResult

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val appVersionName = providers.gradleProperty("combinedStatus.versionName").get()
val appVersionCode = providers.gradleProperty("combinedStatus.versionCode").get().toInt()
val buildId = providers.gradleProperty("combinedStatus.buildId").get()
val miuixVersion = providers.gradleProperty("miuix.version").get()
val miuixRevision = providers.gradleProperty("miuix.revision").get()
val miuixSourceDir = providers.gradleProperty("gy.os4.miuixDir").orNull?.takeIf(String::isNotBlank)
val miuixSourceRevision = providers.gradleProperty("gy.os4.miuixRevision").orNull?.takeIf(String::isNotBlank)
require(miuixSourceRevision == null || (miuixSourceDir != null && Regex("[0-9a-f]{40}").matches(miuixSourceRevision))) {
    "MIUIX source revision must be a full lowercase commit SHA paired with a source directory"
}
// Keep the official coordinate for its exact source revision. A different local
// checkout must not be labeled as an official release or published snapshot.
val miuixDisplayVersion = when {
    miuixSourceDir == null || miuixSourceRevision == miuixRevision -> miuixVersion
    miuixSourceRevision != null -> "source (${miuixSourceRevision.take(8)})"
    else -> "source (revision unspecified)"
}
val miuixDisplayRevision =
    if (miuixSourceDir == null) miuixRevision
    else miuixSourceRevision ?: "unverified local source"
val libxposedVersion = "102.0.0"
val coreVersion = "1.20.0"
val activityComposeVersion = "1.13.1"
val navigationEventComposeVersion = "1.2.0"
val dataStorePreferencesVersion = "1.3.0"
val kotlinxSerializationCoreVersion = "1.13.0"
val junitVersion = "4.13.2"
val robolectricVersion = "4.18.1"
val gradleVersion = gradle.gradleVersion
val agpVersion = libs.versions.agp.get()
val kotlinPluginVersion = libs.versions.kotlin.get()
val booleanBuildConfigType = "boolean"
val stringBuildConfigType = "String"
val buildChannelFieldName = "BUILD_CHANNEL"
val deepDiagnosticsBuildField = "DEEP_DIAGNOSTICS"
val os4DebugSuffix = providers.gradleProperty("gy.os4.debugSuffix").orNull
val hapleSigningConfigName = "haple"
val hapleKeystorePath = providers.environmentVariable("HAPLE_KEYSTORE_PATH").orNull
val hapleKeystorePassword = providers.environmentVariable("HAPLE_KEYSTORE_PASSWORD").orNull
val hapleKeyAlias = providers.environmentVariable("HAPLE_KEY_ALIAS").orNull
val hapleSigningEnabled =
    !hapleKeystorePath.isNullOrBlank() &&
        !hapleKeystorePassword.isNullOrBlank() &&
        !hapleKeyAlias.isNullOrBlank() &&
        file(hapleKeystorePath).isFile

@Suppress("UnstableApiUsage")
android {
    namespace = "com.chaners.guiyuan"
    buildToolsVersion = "37.0.0"

    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.chaners.guiyuan"
        minSdk = 36
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName

        buildConfigField(stringBuildConfigType, "BUILD_ID", "\"$buildId\"")
        buildConfigField(stringBuildConfigType, "MIUIX_VERSION", "\"$miuixDisplayVersion\"")
        buildConfigField(stringBuildConfigType, "MIUIX_REVISION", "\"$miuixDisplayRevision\"")
        buildConfigField(stringBuildConfigType, "LIBXPOSED_VERSION", "\"$libxposedVersion\"")
        buildConfigField(stringBuildConfigType, "ANDROIDX_CORE_VERSION", "\"$coreVersion\"")
        buildConfigField(stringBuildConfigType, "ACTIVITY_COMPOSE_VERSION", "\"$activityComposeVersion\"")
        buildConfigField(stringBuildConfigType, "NAVIGATION_EVENT_COMPOSE_VERSION", "\"$navigationEventComposeVersion\"")
        buildConfigField(stringBuildConfigType, "DATASTORE_PREFERENCES_VERSION", "\"$dataStorePreferencesVersion\"")
        buildConfigField(stringBuildConfigType, "KOTLINX_SERIALIZATION_CORE_VERSION", "\"$kotlinxSerializationCoreVersion\"")
        buildConfigField(stringBuildConfigType, "GRADLE_VERSION", "\"$gradleVersion\"")
        buildConfigField(stringBuildConfigType, "AGP_VERSION", "\"$agpVersion\"")
        buildConfigField(stringBuildConfigType, "KOTLIN_PLUGIN_VERSION", "\"$kotlinPluginVersion\"")
        buildConfigField(stringBuildConfigType, "JUNIT_VERSION", "\"$junitVersion\"")
        buildConfigField(stringBuildConfigType, "ROBOLECTRIC_VERSION", "\"$robolectricVersion\"")
        // Shared by debug, release and canary: avoid per-build-type overrides.
        buildConfigField(booleanBuildConfigType, "RUNTIME_DIAGNOSTICS", "true")
    }

    signingConfigs {
        if (hapleSigningEnabled) {
            create(hapleSigningConfigName) {
                storeFile = file(requireNotNull(hapleKeystorePath))
                storePassword = hapleKeystorePassword
                keyAlias = hapleKeyAlias
                keyPassword = hapleKeystorePassword

                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = false
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    buildTypes {
        debug {
            // Coverage is opt-in for JVM tests; distributable variants stay unchanged.
            enableUnitTestCoverage = providers.gradleProperty("gy.coverage").orNull == "true"
            if (os4DebugSuffix != null) {
                require(Regex("""\.[a-z][a-z0-9_]*""").matches(os4DebugSuffix)) {
                    "gy.os4.debugSuffix must be one simple lowercase application ID segment"
                }
                applicationIdSuffix = os4DebugSuffix
            }
            buildConfigField(stringBuildConfigType, buildChannelFieldName, "\"debug\"")
            buildConfigField(booleanBuildConfigType, "DEVELOPMENT_PROBES", "true")
            buildConfigField(booleanBuildConfigType, deepDiagnosticsBuildField, "true")
            if (hapleSigningEnabled) {
                signingConfig = signingConfigs.getByName(hapleSigningConfigName)
            }
        }
        release {
            buildConfigField(stringBuildConfigType, buildChannelFieldName, "\"release\"")
            buildConfigField(booleanBuildConfigType, "DEVELOPMENT_PROBES", "false")
            buildConfigField(booleanBuildConfigType, deepDiagnosticsBuildField, "false")
            isMinifyEnabled = true
            isShrinkResources = true
            if (hapleSigningEnabled) {
                signingConfig = signingConfigs.getByName(hapleSigningConfigName)
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        create("canary") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            isDebuggable = false
            // Keep routine diagnostics identical to Release; Canary validates candidate code, not extra probes.
            buildConfigField(stringBuildConfigType, buildChannelFieldName, "\"canary\"")
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.jvmArgs(
                    "--add-opens=java.base/java.lang=ALL-UNNAMED",
                    "--add-opens=java.base/java.util=ALL-UNNAMED",
                    "--add-opens=java.base/java.io=ALL-UNNAMED",
                    "--add-opens=java.base/java.net=ALL-UNNAMED",
                    "--add-opens=java.base/java.security=ALL-UNNAMED",
                    "--add-opens=java.base/java.text=ALL-UNNAMED",
                    "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
                )
                // Robolectric loads app classes in a sandbox without a code-source URL.
                // JaCoCo omits those executions unless this agent option is enabled.
                if (providers.gradleProperty("gy.coverage").orNull == "true") {
                    it.extensions.configure(
                        org.gradle.testing.jacoco.plugins.JacocoTaskExtension::class.java,
                    ) {
                        isIncludeNoLocationClasses = true
                        // JDK-generated serialization accessors cannot be instrumented safely.
                        excludes = listOf("jdk.internal.*")
                    }
                }
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources {
            // Modern Xposed metadata is loaded directly by the framework and must survive
            // optimized non-debug packaging even when dependency graphs change.
            merges += "META-INF/xposed/**"
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "DebugProbesKt.bin"
        }
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:$libxposedVersion")
    implementation("io.github.libxposed:service:$libxposedVersion")

    testImplementation("junit:junit:$junitVersion")
    testImplementation("org.robolectric:robolectric:$robolectricVersion")

    implementation("androidx.core:core:$coreVersion")
    implementation("androidx.activity:activity-compose:$activityComposeVersion")
    implementation("androidx.navigationevent:navigationevent-compose:$navigationEventComposeVersion")
    implementation("androidx.datastore:datastore-preferences:$dataStorePreferencesVersion")
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-preference-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-glass-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-nav-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-material-android:$miuixVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-core:$kotlinxSerializationCoreVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:$kotlinxSerializationCoreVersion")
}

// The About page reports the declared direct pins, not the entire transitive graph.
tasks.register("verifyDisplayedDependencyVersions") {
    doLast {
        val classpaths = mapOf(
            "implementation" to "releaseRuntimeClasspath",
            "compileOnly" to "releaseCompileClasspath",
            "testImplementation" to "debugUnitTestRuntimeClasspath",
        )
        classpaths.forEach { (declared, resolved) ->
            val selected = configurations.getByName(resolved).incoming.resolutionResult
                .rootComponent.get().dependencies.filterIsInstance<ResolvedDependencyResult>()
                .filterNot { it.isConstraint }
            configurations.getByName(declared).dependencies
                .filterIsInstance<ExternalModuleDependency>()
                .filter { !it.version.isNullOrBlank() }
                .forEach { dependency ->
                    val requested = selected.singleOrNull {
                        val module = it.requested as? ModuleComponentSelector
                        module != null && module.group == dependency.group && module.module == dependency.name
                    }
                    checkNotNull(requested) {
                        "Missing resolved catalog dependency: ${dependency.group}:${dependency.name} on $resolved"
                    }
                    val id = requested.selected.id
                    if (dependency.group == "top.yukonga.miuix.kmp" && miuixSourceDir != null) {
                        check(id is ProjectComponentIdentifier) { "Expected MIUIX source substitution: ${dependency.name}" }
                        println("Catalog: ${dependency.name} = source ${miuixDisplayRevision}")
                    } else {
                        check(id is ModuleComponentIdentifier && id.version == dependency.version) {
                            "Catalog pin ${dependency.group}:${dependency.name}:${dependency.version} != ${id.displayName}"
                        }
                        println("Catalog: ${id.displayName}")
                    }
                }
        }
    }
}
