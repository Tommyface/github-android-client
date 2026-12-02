plugins {
    id("gy.android.lib")
    alias(libs.plugins.ksp)
    // 写操作的错误信封（GitHubErrorEnvelope）需要 @Serializable 生成 serializer
    alias(libs.plugins.kotlin.serialization)
}

// P0 闪退二分开关：true = 剔除 ML Kit translate/language-id 依赖与实现，翻译降级为不可用（见 gradle.properties）。
// translate 源集（ML Kit 实现）仅在开关关闭时参与编译；开启时主源集的降级版 TranslateModule 生效。
val ghcDisableTranslate: Boolean =
    (project.findProperty("ghcDisableTranslate") as? String)?.toBooleanStrictOrNull() ?: false

android {
    sourceSets {
        // 二选一的 translateModule 注册：开关关闭 → src/translate（ML Kit 实现）；
        // 开关开启 → src/disabled（UnavailableTranslateEngine 降级实现）。同名同包，只编译其一。
        getByName("main") {
            if (ghcDisableTranslate) {
                kotlin.srcDir("src/disabled/kotlin")
            } else {
                kotlin.srcDir("src/translate/kotlin")
            }
        }
    }
}

dependencies {
    implementation(projects.core.domain)
    // GitHubApiClient 的公开签名包含 AuditSink / MutationRetryPolicy，
    // 用 api 暴露，避免消费方（如 feature:*:data）出现 "Cannot access class"。
    api(projects.core.mutation)
    implementation(projects.core.permission)
    implementation(libs.bundles.ktor.common)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.bundles.koin.common)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.datetime)
    implementation(libs.kotlinx.serialization.json)
    // 离线翻译：ML Kit on-device（模型下载后完全离线）+ Task await()
    // P0 闪退定位（天玑 9400 / 16KB 内存页内核）：language-id 17.0.4 的 liblanguage_id_l2c_jni.so
    // 仍为 4KB 对齐（readelf -lW 实测 0x1000），上不存在已修复版本，须整体剔除依赖。
    // ghcDisableTranslate=true 时不引入 mlkit 依赖、不编译 ML Kit 实现，引擎降级为 UnavailableTranslateEngine。
    if (!ghcDisableTranslate) {
        implementation(libs.mlkit.translate)
        implementation(libs.mlkit.language.id)
        // 已下载模型查询用 RemoteModelManager（com.google.mlkit:common，translate 的传递依赖已含）
        implementation(libs.kotlinx.coroutines.play.services)
    }
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.datastore.preferences)
    implementation(libs.security.crypto)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
}
