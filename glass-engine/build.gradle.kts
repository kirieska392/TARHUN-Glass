plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "tech.tarhun.glass.engine"
    compileSdk = 36
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        minSdk = 31
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api("androidx.datastore:datastore-preferences:1.1.7")
    testImplementation("junit:junit:4.13.2")
}

abstract class GenerateWidgetFonts : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val catalog: RegularFileProperty

    @get:OutputDirectory
    abstract val resources: DirectoryProperty

    @TaskAction
    fun generate() {
        val root = resources.get().asFile
        root.deleteRecursively()
        val layouts = root.resolve("layout").apply { mkdirs() }
        val fonts = root.resolve("font").apply { mkdirs() }
        val namespace = "http://schemas.android.com/apk/res/android"
        fun layout(key: String, family: String, weight: Int, italic: Boolean) {
            val fontAttributes = """
                android:fontFamily="$family"
                android:textFontWeight="$weight"
                android:textStyle="${if (italic) "italic" else "normal"}"
                android:includeFontPadding="false"
                android:maxLines="1"
            """.trimIndent().prependIndent("    ")
            layouts.resolve("tarhun_clock_$key.xml").writeText(
                """<TextClock xmlns:android="$namespace"
                    |    android:id="@id/tarhun_live_clock"
                    |    android:layout_width="match_parent"
                    |    android:layout_height="wrap_content"
                    |$fontAttributes />
                """.trimMargin() + "\n",
            )
            layouts.resolve("tarhun_text_$key.xml").writeText(
                """<TextView xmlns:android="$namespace"
                    |    android:id="@id/tarhun_widget_text"
                    |    android:layout_width="match_parent"
                    |    android:layout_height="wrap_content"
                    |    android:layout_gravity="center_vertical"
                    |    android:ellipsize="end"
                    |$fontAttributes />
                """.trimMargin() + "\n",
            )
            layouts.resolve("tarhun_timer_$key.xml").writeText(
                """<Chronometer xmlns:android="$namespace"
                    |    android:id="@id/tarhun_live_timer"
                    |    android:layout_width="match_parent"
                    |    android:layout_height="wrap_content"
                    |    android:ellipsize="end"
                    |$fontAttributes />
                """.trimMargin() + "\n",
            )
        }

        for (weight in 100..900 step 100) {
            for (italic in listOf(false, true)) {
                layout("system_${weight}_${if (italic) "i" else "r"}", "sans-serif", weight, italic)
            }
        }
        for (line in catalog.get().asFile.readLines()) {
            val fields = line.split('\t')
            val resource = fields[2]
            val min = fields[3].toInt()
            val max = fields[4].toInt()
            val italic = fields[5].toBoolean()
            val slant = fields[6].toInt()
            for (weight in 100..900 step 100) {
                if (weight !in min..max) continue
                for (isItalic in if (slant == 0) listOf(italic) else listOf(false, true)) {
                    val key = "${fields[0]}_${weight}_${if (isItalic) "i" else "r"}"
                    val variation = if (min != max) {
                        " android:fontVariationSettings=\"'wght' $weight${if (isItalic && slant != 0) ", 'slnt' $slant" else ""}\""
                    } else ""
                    fonts.resolve("tarhun_clock_$key.xml").writeText(
                        """
                        <font-family xmlns:android="$namespace">
                            <font android:font="@font/$resource" android:fontWeight="$weight"
                                android:fontStyle="${if (isItalic) "italic" else "normal"}"$variation />
                        </font-family>
                        """.trimIndent() + "\n",
                    )
                    layout(key, "@font/tarhun_clock_$key", weight, isItalic)
                }
            }
        }
    }
}

val generateWidgetFonts = tasks.register<GenerateWidgetFonts>("generateWidgetFonts") {
    catalog.set(layout.projectDirectory.file("src/main/assets/tarhun_fonts/catalog.tsv"))
    resources.set(layout.buildDirectory.dir("generated/widgetFonts/res"))
}

androidComponents.onVariants { variant ->
    variant.sources.res?.addGeneratedSourceDirectory(generateWidgetFonts, GenerateWidgetFonts::resources)
}
