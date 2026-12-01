plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.wire)
}

android {
    namespace = "ai.antigem"
    compileSdk = 36

    defaultConfig { minSdk = 24 }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    sourceSets.getByName("main").assets.srcDir("src/abi/arm64/assets")
    lint { abortOnError = false }
}

// Antigem's generated BuildConfig is namespaced independently from AI-Duber.
android.defaultConfig {
    buildConfigField("String", "APPLICATION_ID", "\"com.aistudio.archerai.hudx9q\"")
    buildConfigField("String", "VERSION_NAME", "\"2.0.5\"")
    buildConfigField("int", "VERSION_CODE", "149")
    buildConfigField("String", "TARGET_ABI", "\"arm64\"")
    buildConfigField("String", "APK_SUFFIX", "\"\"")
    buildConfigField("String", "NETCAP_VERSION", "\"1.1.0\"")
    buildConfigField("String", "NETCAP_URL", "\"https://github.com/Santoshkurmi/antigem/releases/download/netcap-v1.1.0/netcap-1.1.0-android-arm64.xz\"")
    buildConfigField("String", "NETCAP_SHA256", "\"\"")
    buildConfigField("long", "NETCAP_SIZE", "0L")
    buildConfigField("boolean", "IS_BETA", "false")
    buildConfigField("boolean", "HAS_CHROOT", "false")
    buildConfigField("int", "BRIDGE_PORT", "1246")
    buildConfigField("int", "HUB_PORT", "1247")
    buildConfigField("int", "BROWSER_MCP_PORT", "8777")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.02.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation3:navigation3-ui:1.0.1")
    implementation("androidx.navigation3:navigation3-runtime:1.0.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-navigation3:2.10.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.glance:glance-material3:1.2.0")
    implementation("androidx.webkit:webkit:1.17.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-sse:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.telemetrydeck:kotlin-sdk:6.0.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-svg:2.7.0")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("io.noties.markwon:ext-latex:4.6.2")
    implementation("ru.noties:jlatexmath-android:0.2.0")
    implementation("com.github.mwiede:jsch:0.2.20")
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.18.1")
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("io.github.Rosemoe.sora-editor:editor:0.23.6")
    implementation("io.github.Rosemoe.sora-editor:language-textmate:0.23.6")
    implementation("io.github.Rosemoe.sora-editor:language-java:0.23.6")
    implementation("org.apache.commons:commons-compress:1.26.1")
    implementation("org.tukaani:xz:1.9")
    implementation("com.github.termux.termux-app:terminal-emulator:v0.118.1")
    implementation("com.google.guava:listenablefuture:1.0")
    implementation("com.squareup.wire:wire-runtime:7.0.4")
    implementation("com.squareup.wire:wire-grpc-client:7.0.4")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
}

wire {
    sourcePath { srcDir("src/main/proto") }
    kotlin {
        rpcRole = "client"
        rpcCallStyle = "suspending"
    }
}

// Build Antigem's two native Go agents for the Android arm64 runtime and package them in the same APK.
// The Go toolchain declared by each go.mod is downloaded by Go itself on first build.
fun hasExecutableOnPath(name: String): Boolean {
    val path = System.getenv("PATH") ?: return false
    return path.split(File.pathSeparator).any { dir ->
        dir.isNotBlank() && File(dir, name).let { it.isFile && it.canExecute() }
    }
}

val hasNativeToolchain = hasExecutableOnPath("go") && hasExecutableOnPath("xz")
val bridgeRaw = layout.buildDirectory.file("antigem-native/agy_ide_bridge")
val netcapRaw = layout.buildDirectory.file("antigem-native/netcap")
val nativeAssets = layout.buildDirectory.dir("generated/antigem-native-assets")

if (hasNativeToolchain) {
    val bridgeOutFile = bridgeRaw.get().asFile
    // pkg/buildinfo embeds version.json (//go:embed), so copy the app's version file next to it before `go build`.
    val syncBridgeVersion = tasks.register<Copy>("syncAntigemBridgeVersion") {
        from(layout.projectDirectory.file("version.json"))
        into(rootProject.file("agy_ide_bridge/pkg/buildinfo"))
    }
    val buildBridge = tasks.register<Exec>("buildAntigemBridge") {
        dependsOn(syncBridgeVersion)
        workingDir(rootProject.file("agy_ide_bridge"))
        environment("GOOS", "android")
        environment("GOARCH", "arm64")
        environment("CGO_ENABLED", "0")
        outputs.file(bridgeRaw)
        doFirst { bridgeOutFile.parentFile.mkdirs() }
        commandLine("go", "build", "-ldflags=-s -w", "-o", bridgeOutFile.absolutePath, "main.go")
    }

    val netcapOutFile = netcapRaw.get().asFile
    val buildNetcap = tasks.register<Exec>("buildAntigemNetcap") {
        workingDir(rootProject.file("netcap"))
        environment("GOOS", "android")
        environment("GOARCH", "arm64")
        environment("CGO_ENABLED", "0")
        outputs.file(netcapRaw)
        doFirst { netcapOutFile.parentFile.mkdirs() }
        commandLine("go", "build", "-trimpath", "-buildvcs=false", "-ldflags=-s -w -X antigem/netcap/cli.Version=1.1.0-integrated", "-o", netcapOutFile.absolutePath, "./cmd/netcap")
    }

    val outBinDir = nativeAssets.get().dir("bin").asFile
    val packageAntigemNativeAgents = tasks.register<Exec>("packageAntigemNativeAgents") {
        dependsOn(buildBridge, buildNetcap)
        outputs.dir(nativeAssets)
        doFirst { outBinDir.mkdirs() }
        commandLine(
            "sh", "-c",
            "xz -6 -T1 -c \"\$1\" > \"\$2\" && xz -6 -T1 -c \"\$3\" > \"\$4\"",
            "sh",
            bridgeOutFile.absolutePath, outBinDir.resolve("agy_ide_bridge.xz").absolutePath,
            netcapOutFile.absolutePath, outBinDir.resolve("netcap.xz").absolutePath
        )
    }

    android.sourceSets.getByName("main").assets.srcDir(nativeAssets.get().asFile)
    tasks.named("preBuild").configure { dependsOn(packageAntigemNativeAgents) }
} else {
    val outDir = nativeAssets.get().asFile
    val prepareEmptyNativeAssets = tasks.register("packageAntigemNativeAgents") {
        outputs.dir(nativeAssets)
        doLast {
            outDir.mkdirs()
            logger.lifecycle("Skipping native Go agent build: 'go' or 'xz' not found on PATH.")
        }
    }
    android.sourceSets.getByName("main").assets.srcDir(nativeAssets.get().asFile)
    tasks.named("preBuild").configure { dependsOn(prepareEmptyNativeAssets) }
}

// Antigem's extension catalog and MCP documentation remain bundled with the integrated app.
val bundledExtensionsDir = layout.buildDirectory.dir("generated/antigem-extension-assets")
val bundledExtensions = tasks.register<Sync>("bundleAntigemExtensions") {
    from(rootProject.file("extensions")) { exclude("**/test/**", "**/node_modules/**", "**/.storage/**", "**/.antigem-state/**") }
    into(bundledExtensionsDir.map { it.dir("browser-extensions") })
}
val bundledExtensionDocsDir = layout.buildDirectory.dir("generated/antigem-extension-doc-assets")
val bundledExtensionDocs = tasks.register<Sync>("bundleAntigemExtensionDocs") {
    from(rootProject.file("extension_docs"))
    into(bundledExtensionDocsDir.map { it.dir("extension-docs") })
}
val bundledMiniAppDocsDir = layout.buildDirectory.dir("generated/antigem-miniapp-doc-assets")
val bundledMiniAppDocs = tasks.register<Sync>("bundleAntigemMiniAppDocs") {
    from(rootProject.file("mini_app_docs"))
    into(bundledMiniAppDocsDir.map { it.dir("mini-app-docs") })
}
android.sourceSets.getByName("main").assets.srcDir(bundledExtensionsDir.get().asFile)
android.sourceSets.getByName("main").assets.srcDir(bundledExtensionDocsDir.get().asFile)
android.sourceSets.getByName("main").assets.srcDir(bundledMiniAppDocsDir.get().asFile)
tasks.named("preBuild").configure {
    dependsOn(bundledExtensions, bundledExtensionDocs, bundledMiniAppDocs)
}

val bundledAntigemScriptsDir = layout.buildDirectory.dir("generated/antigem-script-assets")
val bundledAntigemScripts = tasks.register<Copy>("bundleAntigemRuntimeScripts") {
    listOf(
        "backup_bootstrap.sh" to "backup_bootstrap",
        "backup_chats.sh" to "backup_chats",
        "restore_chats.sh" to "restore_chats",
        "backup_projects.sh" to "backup_projects",
        "restore_projects.sh" to "restore_projects",
        "git_clone.sh" to "git_clone"
    ).forEach { (source, target) ->
        from(rootProject.file("antigem_scripts/$source")) { rename { target } }
    }
    into(bundledAntigemScriptsDir.map { it.dir("bin") })
}
android.sourceSets.getByName("main").assets.srcDir(bundledAntigemScriptsDir.get().asFile)
tasks.named("preBuild").configure { dependsOn(bundledAntigemScripts) }

configurations.configureEach {
    resolutionStrategy {
        force("com.squareup.okhttp3:okhttp:4.12.0")
        force("com.squareup.okhttp3:okhttp-android:4.12.0")
    }
}
