import com.android.build.gradle.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.library")
            pluginManager.apply("org.jetbrains.kotlin.android")
            pluginManager.apply("gy.quality")

            // Robolectric 的 android-all 运行时默认从 Maven Central 拉；CI 上共享 IP
            // 容易命中 429，导致 Room DAO 这类 Robolectric 测试整批假红。
            // 这里允许用环境变量换源（如公司镜像 / repo1），换源不必改构建脚本。
            System.getenv("ROBOLECTRIC_REPO_URL")
                ?.takeIf { it.isNotBlank() }
                ?.let { url ->
                    tasks.withType(Test::class.java).configureEach {
                        systemProperty("robolectric.dependency.repo.url", url)
                    }
                }

            // 统一 Kotlin/Java JVM target 为 17，避免 KSP 检测不一致
            extensions.configure(org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension::class.java) {
                compilerOptions {
                    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
                }
            }

            extensions.configure<LibraryExtension> {
                // 从项目路径推导 namespace，例如 :feature:repo:data -> com.gy.githubclient.feature.repo.data
                namespace = Config.namespacePrefix + target.path.replace(':', '.')
                compileSdk = Config.compileSdk
                defaultConfig {
                    minSdk = Config.minSdk
                    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                }
                compileOptions {
                    sourceCompatibility = org.gradle.api.JavaVersion.VERSION_17
                    targetCompatibility = org.gradle.api.JavaVersion.VERSION_17
                }
            }
        }
    }
}
