import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.chaquo.python) apply false
}

/**
 * 取影响产物的文件的最新修改时间作为构建标识。
 * 用 ValueSource 声明输入，配置缓存会按内容哈希判断是否需要重算：
 * 无任何改动时标识稳定，版本名与 APK 名不变，R8 与打包才能复用缓存。
 */
abstract class SourceTimestampValueSource : ValueSource<Long, SourceTimestampValueSource.Params> {

    interface Params : ValueSourceParameters {
        val sourcePaths: ConfigurableFileCollection
    }

    override fun obtain(): Long {
        var newest = 0L
        parameters.sourcePaths.files.forEach { file ->
            val time = file.lastModified()
            if (time > newest) newest = time
        }
        return newest
    }
}

// 全项目统一构建标识：只在根项目配置阶段计算一次，
// 各模块通过 rootProject.extra["buildTime"] 共享
val sourceTimestamp = providers.of(SourceTimestampValueSource::class.java) {
    // 覆盖所有影响产物的文件：源码、资源、模块与根构建脚本、依赖版本、混淆规则、本地依赖；
    // 排除构建输出与 IDE 文件，避免无意义地换标识
    parameters.sourcePaths.from(
        rootProject.fileTree(rootProject.projectDir) {
            include(
                "app/src/**",
                "core/*/src/**",
                "feature/*/src/**",
                "engine/*/src/**",
                "app/build.gradle.kts",
                "core/*/build.gradle.kts",
                "feature/*/build.gradle.kts",
                "engine/*/build.gradle.kts",
                "build.gradle.kts",
                "settings.gradle.kts",
                "gradle.properties",
                "gradle/libs.versions.toml",
                "gradle/wrapper/gradle-wrapper.properties",
                "app/proguard-rules.pro",
                "*/proguard-rules.pro",
                "app/libs/**",
                "core/*/libs/**",
                "feature/*/libs/**",
                "engine/*/libs/**",
            )
        }
    )
}
// 匹配不到源码属配置错误：直接失败，避免退化到每次都变的当前时间而导致缓存全部失效
val buildTime = SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA)
    .apply { timeZone = TimeZone.getTimeZone("GMT+08:00") }
    .format(
        Date(
            sourceTimestamp.get().also {
                require(it > 0) { "未匹配到源码文件，无法确定构建标识" }
            }
        )
    )
extra["buildTime"] = buildTime

// engine:pyramid 定义了 abi flavor dimension（arm32/arm64），
// 所有未声明该 dimension 的 library 模块需统一声明 fallback，
// 最终 ABI 由 app 模块的 productFlavors 决定并覆盖此默认值
subprojects {
    plugins.withId("com.android.library") {
        extensions.configure<com.android.build.api.dsl.LibraryExtension>("android") {
            defaultConfig {
                missingDimensionStrategy("abi", "arm64")
            }
        }
    }
}

tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}
