import java.io.FileInputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Instant
import java.util.Properties

val baseVersion = providers.gradleProperty("hypertweak.version").get()

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp") version "2.3.13"
}

android {
    namespace = "com.takekazex.hypertweak"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    // The native payload is built by CMake and injected by LSPosed. Pin the NDK
    // so the hook trampolines come from a toolchain we have verified. r30 is the
    // first release whose platform list covers API 37; older NDKs clamp the
    // payload's minSdk 36 down to their newest platform (35).
    ndkVersion = "30.0.16248370"

    // Keys the launcher payload's persisted Dart target offsets. It changes with any native source
    // edit (structural finders are code, so spec data alone cannot tell), and not with Kotlin-only
    // commits, so those no longer force every launcher to rescan libapp.so after an update.
    val nativeSourceKey = providers.of(NativeSourceKey::class) {
        parameters.root.set(layout.projectDirectory.dir("src/main/cpp/NativeRules"))
    }

    defaultConfig {
        applicationId = "com.takekazex.hypertweak"
        // HyperOS 4 (Android 17) is the only maintained target. API 36 keeps the APK installable on
        // HyperOS 3, which is unmaintained and untested; Android 15 was never a supported target.
        minSdk = 36
        targetSdk = 37
        val explicitVersionCode = System.getenv("VERSION_CODE")?.toIntOrNull()
        val commitCount = providers.exec {
            commandLine("git", "rev-list", "--count", "HEAD")
        }.standardOutput.asText.map { it.trim().toIntOrNull() ?: 1 }.getOrElse(1)

        // The compare API needs the commit this build was made from: the versionCode identifies a
        // build for the update check, but only the SHA can tell GitHub which commits are missing
        // locally, which is what produces the per-distance changelog.
        val commitSha = providers.exec {
            commandLine("git", "rev-parse", "HEAD")
        }.standardOutput.asText.map { it.trim() }.getOrElse("")

        // Deliberately *not* a wall-clock instant. Configuration cache would freeze the first
        // build's value and every later build would report that stale time, which is a different
        // lie than showing nothing. A per-commit value is deterministic; CI or a reproducible
        // build can inject the real thing through BUILD_TIMESTAMP / SOURCE_DATE_EPOCH.
        val buildTimestamp = System.getenv("BUILD_TIMESTAMP")?.takeIf { it.isNotBlank() }
            ?: System.getenv("SOURCE_DATE_EPOCH")?.toLongOrNull()?.let { Instant.ofEpochSecond(it).toString() }
            ?: providers.exec {
                commandLine("git", "log", "-1", "--format=%cI")
            }.standardOutput.asText.map { it.trim() }.getOrElse("")

        versionCode = explicitVersionCode ?: commitCount

        val isStableRelease = project.hasProperty("stable") ||
                (System.getenv("BUILD_CHANNEL") == "stable") ||
                (System.getenv("GITHUB_REF_NAME")?.matches(Regex("""^v[0-9]+\.[0-9]+\.[0-9]+(?:-fix(?:[1-9][0-9]*)?)?$""")) == true)
        val isCI = System.getenv("GITHUB_ACTIONS") == "true"

        versionName = when {
            isStableRelease -> baseVersion
            isCI -> "$baseVersion-dev"
            else -> "$baseVersion-beta"
        }

        buildConfigField("String", "GIT_COMMIT_COUNT", "\"$commitCount\"")
        buildConfigField("String", "GIT_COMMIT_SHA", "\"$commitSha\"")
        buildConfigField("String", "BUILD_TIMESTAMP", "\"$buildTimestamp\"")
        buildConfigField("boolean", "IS_BETA", (!isStableRelease).toString())

        ndk {
            abiFilters.add("arm64-v8a")
        }

        externalNativeBuild {
            cmake {
                // `c++_static` keeps libc++ inside the payload: the launcher
                // process must not need an extra shared runtime from the APK.
                arguments.add("-DANDROID_STL=c++_static")
                arguments.add("-DHYPERTWEAK_NATIVE_VERSION=${explicitVersionCode ?: commitCount}")
                arguments.add("-DHYPERTWEAK_DART_CACHE_KEY=${nativeSourceKey.get()}")
                targets.add("hypertweak_native")
            }
        }
    }

    testOptions {
        // JVM unit tests touch android.util.Log via DebugLog (e.g. the resolver's
        // degraded-resolution warnings); return defaults instead of failing on stubs.
        unitTests.isReturnDefaultValues = true
    }

    signingConfigs {
        create("release") {
            val keystoreFile = file("release.keystore")
            if (keystoreFile.exists()) {
                val properties = Properties()
                val localPropertiesFile = rootProject.file("local.properties")
                if (localPropertiesFile.exists()) {
                    FileInputStream(localPropertiesFile).use { stream ->
                        properties.load(stream)
                    }
                }

                storeFile = keystoreFile
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                    ?: properties.getProperty("keystore.password")
                    ?: ""
                keyAlias = System.getenv("KEY_ALIAS")
                    ?: properties.getProperty("key.alias")
                    ?: ""
                keyPassword = System.getenv("KEY_PASSWORD")
                    ?: properties.getProperty("key.password")
                    ?: ""
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val keystoreFile = file("release.keystore")
            if (keystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                logger.warn("Release keystore missing; producing debug-signed fallback APK")
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }

    buildTypes.create("contractProbe") {
        initWith(buildTypes.getByName("release"))
        matchingFallbacks += "release"
        // Test-only reflection roots never enter the production release APK.
        proguardFile("src/test/android/aicr/proguard-probe.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_25
        targetCompatibility = JavaVersion.VERSION_25
    }

    buildFeatures {
        compose = true
        buildConfig = true
        // Consumes the LSPlt prefab module the native payload links against.
        prefab = true
    }

    externalNativeBuild {
        cmake {
            path = file("CMakeLists.txt")
            version = "4.4.5"
        }
    }

    bundle {
        language {
            enableSplit = false
        }
    }

    androidResources {
        // Match the app's supported translations; other locales fall back to English.
        localeFilters += listOf("en", "zh-rCN", "zh-rHK", "zh-rTW")
    }

    packaging {
        // The payload is memory-mapped and patched in place, so it must stay
        // uncompressed and page-aligned inside the APK.
        jniLibs.useLegacyPackaging = false
        resources {
            merges += "META-INF/xposed/*"
            // These four files are byte-identical to the retained annotation license.
            excludes += setOf(
                "META-INF/androidx/collection/collection-ktx/LICENSE.txt",
                "META-INF/androidx/collection/collection/LICENSE.txt",
                "META-INF/androidx/lifecycle/lifecycle-common/LICENSE.txt",
                "META-INF/org/jetbrains/androidx/lifecycle/lifecycle-common/LICENSE.txt"
            )
        }
    }

    lint {
        // HyperTweak is an Xposed module: private framework/vendor APIs and resource names are
        // the integration surface of its hooks, and DexKit queries intentionally select the first
        // descriptor that passes their runtime shape validation. These diagnostics are not
        // actionable replacements for the verified host signatures used by the module.
        disable += setOf(
            "PrivateApi",
            "DiscouragedPrivateApi",
            "DiscouragedApi",
            // The DexKit detector emits this diagnostic before source-level suppressions are
            // applied. Keep this explicit for the reviewed fallback resolvers; changing any of
            // those first-match queries still requires a target-Apk review.
            "NonUniqueDexKitData",
            // DexKit 2.3.0 can double-count the same source site across lint variants.
            // DexKitManager already creates and reuses one bridge per APK dispatch scope.
            "DuplicateCreateDexKit"
        )
    }
}

// Compiler warnings fail the build, locally and in CI, so they can't accumulate between cleanups.
// Native code already builds with -Werror (CMakeLists.txt). Suppress a warning at its site with a reason.
kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Werror")
}

// Mirror CI's Gradle gate so local release builds cannot skip lintDebug or unit tests.
// assembleRelease alone only triggers lintVitalRelease, which misses errors like StringFormatInvalid.
tasks.matching { it.name == "assembleRelease" }.configureEach {
    dependsOn("testDebugUnitTest", "lintDebug")
}

androidComponents {
    onVariants { variant ->
        val generated = layout.buildDirectory.dir("generated/ksp/${variant.name}")
        val kspTask = "ksp${variant.name.replaceFirstChar { it.uppercase() }}Kotlin"
        tasks.matching { it.name == kspTask }.configureEach {
            doLast("verifyAppFunctions") {
                val root = generated.get().asFile
                check(root.resolve("resources/assets/hypertweak_settings.xml").isFile &&
                    root.resolve("kotlin/com/takekazex/hypertweak/app/functions/SettingsFunctionService.kt").isFile) {
                    "KSP did not generate the HyperTweak AppFunctions service and metadata"
                }
            }
        }
        if (variant.buildType == "release") {
            // Compress DEX in directly distributed release APKs. ART may extract it
            // on install/load; native libraries stay stored and page-aligned above.
            variant.packaging.dex.useLegacyPackaging.set(true)
        }
        variant.outputs.forEach { output ->
            val mainOutput = output as? com.android.build.api.variant.impl.VariantOutputImpl
            val suffix = if (variant.name == "release" && !file("release.keystore").exists()) "-debug-signed" else ""
            // The versionCode is part of the file name because every CI build shares the same
            // versionName ("1.8.0-dev"), which made two different builds indistinguishable both in
            // a local download folder and in a share link. Hyphens only: this name ends up inside a
            // releases/download/<tag>/<name> URL, where parentheses and "+" need escaping.
            val versionName = variant.outputs.first().versionName.get()
            val versionCode = variant.outputs.first().versionCode.get()
            mainOutput?.outputFileName?.set("HyperTweak-v$versionName-$versionCode-${variant.name}$suffix.apk")
        }
    }
}

// R8's proto-to-binary conversion discards link-time encoding flags. Encode the
// resource archives in their owning task, before APK packaging/alignment/signing.
// This hook follows the pinned AGP OptimizeResourcesTask contract; recheck on upgrade.
val resourceEncoder = androidComponents.sdkComponents.sdkDirectory.get()
    .file("build-tools/${android.buildToolsVersion}/aapt2").asFile
tasks.withType<com.android.build.gradle.internal.tasks.OptimizeResourcesTask>().configureEach {
    if (name == "optimizeReleaseResources") {
        val encoderExecutable = resourceEncoder
        inputs.file(encoderExecutable).withPropertyName("resourceEncoder")
        inputs.property("compactResourceEncoding", listOf("--enable-sparse-encoding", "--enable-compact-entries"))
        doLast("encodeCompactResourceTable") {
            val owner = this as com.android.build.gradle.internal.tasks.OptimizeResourcesTask
            val archives = owner.optimizedProcessedRes.get().asFile.listFiles()
                .orEmpty().filter { it.extension == "ap_" }
            check(archives.isNotEmpty()) { "No optimized resource archives to encode" }
            archives.forEach { archive ->
                val encoded = owner.temporaryDir.resolve(archive.name)
                val process = ProcessBuilder(
                    encoderExecutable.absolutePath, "optimize", "--enable-sparse-encoding",
                    "--enable-compact-entries", "-o", encoded.absolutePath, archive.absolutePath
                ).redirectErrorStream(true).start()
                val diagnostics = process.inputStream.bufferedReader().use { it.readText() }
                check(process.waitFor() == 0) { "Resource encoding failed: $diagnostics" }
                Files.move(encoded.toPath(), archive.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}

tasks.register("printBaseVersion") {
    group = "help"
    description = "Prints the canonical application version used for release tags."
    val version = providers.gradleProperty("hypertweak.version")
    doLast {
        println(version.get())
    }
}

dependencies {
    implementation("androidx.appfunctions:appfunctions:1.0.0")
    ksp("androidx.appfunctions:appfunctions-compiler:1.0.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
    testImplementation("io.github.libxposed:api:102.0.0")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-compose:1.13.1")

    // Compose Runtime & UI
    implementation("androidx.compose.ui:ui:1.13.1")
    implementation("androidx.compose.ui:ui-graphics:1.13.1")
    implementation("androidx.compose.ui:ui-tooling-preview:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")

    // Miuix UI & Preferences
    implementation("top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc06")
    implementation("top.yukonga.miuix.kmp:miuix-preference:0.9.5-rc06")
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol:0.9.5-rc06")
    implementation("top.yukonga.miuix.kmp:miuix-blur:0.9.5-rc06")
    implementation("top.yukonga.miuix.kmp:miuix-nav:0.9.5-rc06")
    implementation("top.yukonga.miuix.kmp:miuix-material:0.9.5-rc06")
    implementation("top.yukonga.miuix.kmp:miuix-glass:0.9.5-rc06")
    implementation("androidx.navigationevent:navigationevent-compose:1.2.0")

    // libxposed
    compileOnly("io.github.libxposed:api:102.0.0")
    compileOnly(project(":hidden-api"))
    implementation("io.github.libxposed:service:102.0.0")

    // DexKit
    implementation("org.luckypray:dexkit:2.3.1")
    // Read operands/control flow at semantic camera call sites; DexKit exposes opcodes only.
    implementation("com.android.tools.smali:smali-dexlib2:3.0.10")

    // LSPlt backs the native payload's MADV_DONTNEED page guard. This is the
    // 16 KB page-size standalone rebuild; the AAR is vendored in app/libs so CI
    // and local builds link the exact same binary.
    implementation(files("libs/lsplt-standalone-2.1-16kb.aar"))
}

// Credits follow the same declarations that feed compilation; translations contain no versions.
val creditedLibraries = mapOf(
    "CREDIT_LIBXPOSED_VERSION" to "io.github.libxposed:api",
    "CREDIT_DEXKIT_VERSION" to "org.luckypray:dexkit",
    "CREDIT_DEXLIB2_VERSION" to "com.android.tools.smali:smali-dexlib2",
    "CREDIT_MIUIX_VERSION" to "top.yukonga.miuix.kmp:miuix-ui",
)
val declaredLibraries = listOf("implementation", "compileOnly")
    .flatMap { configurations.getByName(it).dependencies }
    .filterIsInstance<org.gradle.api.artifacts.ExternalModuleDependency>()
    .associateBy { "${it.group}:${it.name}" }
creditedLibraries.forEach { (field, coordinate) ->
    val version = requireNotNull(declaredLibraries[coordinate]?.version) {
        "Missing declared dependency version for credits: $coordinate"
    }
    android.defaultConfig.buildConfigField("String", field, "\"$version\"")
}
// No longer a dependency: hook/base/HookDsl.kt is ported from this EzHookTool release.
android.defaultConfig.buildConfigField("String", "CREDIT_EZHOOKTOOL_VERSION", "\"1.3.1\"")

abstract class NativeSourceKey : ValueSource<String, NativeSourceKey.Params> {
    interface Params : ValueSourceParameters {
        val root: DirectoryProperty
    }

    override fun obtain(): String {
        val root = parameters.root.get().asFile
        val digest = MessageDigest.getInstance("SHA-256")
        root.walkTopDown()
            .filter { it.isFile && it.extension in setOf("cpp", "h", "inc", "S", "map") }
            .map { it.relativeTo(root).invariantSeparatorsPath to it }
            .sortedBy { it.first }
            .forEach { (path, file) ->
                digest.update(path.toByteArray())
                digest.update(0)
                digest.update(file.readBytes())
                digest.update(0)
            }
        val hash = digest.digest()
        val key = (0 until 4).fold(0L) { value, index -> (value shl 8) or (hash[index].toLong() and 0xff) }
        return "${key}u"
    }
}
