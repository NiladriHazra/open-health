import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.InstrumentationParameters
import com.android.build.api.instrumentation.InstrumentationScope
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode
import java.io.ByteArrayOutputStream
import java.util.Properties
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// Secrets live in the git-ignored local.properties, never in source control.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun localProp(name: String, default: String = "") =
    localProps.getProperty(name, default).ifBlank { default }.replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "dev.watchtracker"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "dev.watchtracker"
        // AGP rewrites multiple manifest instrumentation entries to the same runner.
        testInstrumentationRunner = when {
            providers.gradleProperty("reviewScreens").isPresent -> "dev.watchtracker.ScreenReviewInstrumentation"
            providers.gradleProperty("renderWidgets").isPresent -> "dev.watchtracker.widget.WidgetRenderInstrumentation"
            else -> "dev.watchtracker.SourceCheckInstrumentation"
        }
        // Glasmio uses Android 12 rendering APIs.
        minSdk = 31
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"

        buildConfigField("String", "AI_GATEWAY_BASE_URL", "\"${localProp("AI_GATEWAY_BASE_URL", "https://ai-gateway.vercel.sh/v1")}\"")
        buildConfigField("String", "STRAVA_CLIENT_ID", "\"\"")
        buildConfigField("String", "STRAVA_CLIENT_SECRET", "\"\"")
        // OAuth "Web application" client ID from Google Cloud; empty hides Google sign-in.
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${localProp("GOOGLE_WEB_CLIENT_ID")}\"")
        // Your own Worker (see server/cloudflare). Unset, cloud features stay offline and the rest works.
        buildConfigField("String", "OPENWATCH_WORKER_URL", "\"${localProp("OPENWATCH_WORKER_URL", "https://openhealth-worker.invalid")}\"")
    }

    // Release key from local.properties (RELEASE_STORE_FILE etc.); without it, release falls back
    // to the debug key so a fresh checkout still builds an installable APK.
    val releaseStore = localProps.getProperty("RELEASE_STORE_FILE")?.let(::file)?.takeIf { it.exists() }
    signingConfigs {
        if (releaseStore != null) create("release") {
            storeFile = releaseStore
            storePassword = localProps.getProperty("RELEASE_STORE_PASSWORD")
            keyAlias = localProps.getProperty("RELEASE_KEY_ALIAS")
            keyPassword = localProps.getProperty("RELEASE_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            // Direct OAuth is for explicitly opted-in local development only.
            if (providers.gradleProperty("localStravaOAuth").orNull == "true") {
                buildConfigField("String", "STRAVA_CLIENT_ID", "\"${localProp("STRAVA_CLIENT_ID")}\"")
                buildConfigField("String", "STRAVA_CLIENT_SECRET", "\"${localProp("STRAVA_CLIENT_SECRET")}\"")
            }
        }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        // The build to put on a phone: signed like debug so it updates in place, but compiled ahead
        // of time. Android runs a debuggable app several times slower. Use `./gradlew installFast`.
        create("fast") {
            initWith(getByName("debug"))
            isDebuggable = false
            // R8 inlines Compose's many tiny calls; without it every frame costs far more.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            matchingFallbacks += listOf("release", "debug")
        }
    }
    // Review screens, only for timing them: `./gradlew assembleFast -P review`.
    if (providers.gradleProperty("review").isPresent) sourceSets.getByName("fast") {
        kotlin.srcDir("src/debug/java")
        manifest.srcFile("src/debug/AndroidManifest.xml")
    }

    lint {
        // False alarm: Google's sign-in library asks for an old Fragment, but the app resolves 1.5.7.
        // It is fatal for release builds, so it left only slow debug builds to install.
        disable += "InvalidFragmentVersionForActivityResult"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        // Only LiquidDroid's native scene view loads this 37 MB arm64 renderer. The Compose controls
        // never do, so leave it out and keep the app installable on every ABI.
        jniLibs.excludes += "**/libliquiddroid_glass.so"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)
    // Bundles its own tested build of Glasmio. See vendor/liquiddroid.
    implementation(liquiddroid.compose)
    val cameraX = "1.7.0"
    implementation("androidx.camera:camera-camera2:$cameraX")
    implementation("androidx.camera:camera-lifecycle:$cameraX")
    implementation("androidx.camera:camera-view:$cameraX")
    implementation(libs.androidx.health.connect)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.osmdroid.android)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.code.scanner)
    implementation(libs.play.services.wearable)
    implementation(libs.androidx.wear.remote.interactions)
    // Already in the app through other libraries; RemoteActivityHelper hands back its ListenableFuture.
    implementation(libs.guava)
    implementation(libs.kotlinx.coroutines.play.services)
    // Samsung Health Data SDK (direct reads: Energy Score, skin temperature, sleep score) and its runtime deps.
    // Samsung does not allow the file to be shared, so each developer downloads it. See README, "Build it".
    val samsungHealth = file("libs/samsung-health-data-api-1.1.0.aar")
    check(samsungHealth.exists()) {
        "Missing ${samsungHealth.path}. Download the Samsung Health Data SDK from " +
            "https://developer.samsung.com/health/data/overview.html and put its .aar there under that name."
    }
    implementation(files(samsungHealth))
    implementation(libs.gson)
    implementation(libs.kotlin.parcelize.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    // Android's org.json is a stub in local unit tests; use the real one there.
    testImplementation(libs.org.json)
}

// Glasmio 0.1.7 creates its own Dialog. Its content modifier runs *after* the
// sheet layout has read the window size. Keep this guard at the outside of that
// one BoxWithConstraints until the library handles empty windows itself.
abstract class SheetWindowGuard : AsmClassVisitorFactory<InstrumentationParameters.None> {
    override fun isInstrumentable(classData: ClassData) =
        classData.className == "io.github.neoruaa.glasmio.ui.IosSheetsKt"

    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor =
        object : ClassNode(Opcodes.ASM9) {
            override fun visitEnd() {
                super.visitEnd()
                val owner = "androidx/compose/foundation/layout/"
                val hosts = methods.filter { method ->
                    method.instructions.any { it is MethodInsnNode &&
                        it.owner == owner + "BoxWithConstraintsKt" && it.name == "BoxWithConstraints" }
                }
                check(hosts.size == 1) { "Review Glasmio window handling after the dependency update" }
                val body = hosts.single().instructions
                val fill = body.filterIsInstance<MethodInsnNode>().single {
                    it.owner == owner + "SizeKt" && it.name == "fillMaxSize\$default"
                }
                // Modifier -> Modifier leaves stack heights and frame types unchanged.
                body.insert(fill, MethodInsnNode(
                    Opcodes.INVOKESTATIC, "dev/watchtracker/ui/components/SheetWindowKt", "guardSheetWindow",
                    "(Landroidx/compose/ui/Modifier;)Landroidx/compose/ui/Modifier;", false,
                ))
                accept(nextClassVisitor)
            }
        }
}

@CacheableTask
abstract class GlasmioAssets : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val merged: DirectoryProperty
    @get:OutputDirectory abstract val output: DirectoryProperty
    @get:Inject abstract val fileOps: FileSystemOperations

    @TaskAction fun filterAssets() {
        val path = "glasmio/sfcompose"
        fileOps.sync {
            from(merged) { exclude("$path/**") }
            into(output)
        }
        // The catalog's shapes come from Apple's CoreGlyphs, licensed for Apple platforms only.
        // An empty one makes Glasmio draw its Apache-2.0 Material icons instead.
        val empty = output.get().asFile.resolve(path)
        empty.mkdirs()
        empty.resolve("index.sfc").writeBytes(gzip("GSFC1\n"))
        empty.resolve("names.sfc").writeBytes(gzip(""))
    }

    private fun gzip(text: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        GZIPOutputStream(bytes).use { it.write(text.toByteArray()) }
        return bytes.toByteArray()
    }
}

androidComponents.onVariants { variant ->
    variant.instrumentation.transformClassesWith(SheetWindowGuard::class.java, InstrumentationScope.ALL) {}
    val trim = tasks.register<GlasmioAssets>("select${variant.name.replaceFirstChar { it.uppercase() }}GlasmioAssets")
    variant.artifacts.use(trim).wiredWithDirectories(GlasmioAssets::merged, GlasmioAssets::output)
        .toTransform(SingleArtifact.ASSETS)
}
