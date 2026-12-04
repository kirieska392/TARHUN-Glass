package tech.tarhun.glass.engine

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.abs

data class GlassTextStyle(
    val family: String = "system",
    val weight: Int = 400,
    val italic: Boolean = false,
    val size: Int = 100,
    val tracking: Int = 0,
) {
    fun normalized() = copy(
        family = family.takeIf { it.matches(FamilyId) } ?: "system",
        weight = weight.coerceIn(100, 900),
        size = size.coerceIn(75, 140),
        tracking = tracking.coerceIn(-50, 150),
    )

    companion object {
        private val FamilyId = Regex("[a-z0-9_]{1,80}")
    }
}

data class GlassTypography(
    val value: GlassTextStyle = GlassTextStyle(),
    val supporting: GlassTextStyle = GlassTextStyle(),
)

internal object TypographyCodec {
    fun encode(style: GlassTypography): String = listOf(style.value, style.supporting).joinToString(";") {
        val text = it.normalized()
        "${text.family},${text.weight},${text.italic},${text.size},${text.tracking}"
    }

    fun decode(value: String?): GlassTypography {
        val parts = value?.split(';').orEmpty()
        return GlassTypography(decodeRole(parts.getOrNull(0)), decodeRole(parts.getOrNull(1)))
    }

    private fun decodeRole(value: String?): GlassTextStyle {
        val parts = value?.split(',').orEmpty()
        return GlassTextStyle(
            parts.getOrNull(0) ?: "system", parts.getOrNull(1)?.toIntOrNull() ?: 400,
            parts.getOrNull(2)?.toBooleanStrictOrNull() ?: false, parts.getOrNull(3)?.toIntOrNull() ?: 100,
            parts.getOrNull(4)?.toIntOrNull() ?: 0,
        ).normalized()
    }
}

data class GlassFont(
    val id: String,
    val name: String,
    val uprightWeights: List<Int>,
    val italicWeights: List<Int>,
    val imported: Boolean = false,
) {
    fun weights(italic: Boolean) = (if (italic) italicWeights else uprightWeights)
    fun supports(choice: GlassTextStyle) = choice.weight in weights(choice.italic)
}

object GlassFonts {
    private data class Face(val family: String, val name: String, val resource: String,
        val min: Int, val max: Int, val italic: Boolean, val slant: Int,
        val cyrillic: Boolean, val kazakh: Boolean, val tenge: Boolean,
    ) {
        val weights get() = (100..900 step 100).filter { it in min..max }
        fun supports(italic: Boolean) = this.italic == italic || slant != 0
    }

    private val standardWeights = (100..900 step 100).toList()
    private val system = GlassFont("system", "System", standardWeights, standardWeights)
    @Volatile private var packagedFaces: List<Face>? = null
    private val typefaces = LruCache<Triple<String, Int, Boolean>, Typeface>(28)
    private const val MaxBytes = 12L * 1024 * 1024
    private const val MaxImports = 12

    private fun faces(context: Context): List<Face> = packagedFaces ?: synchronized(this) {
        packagedFaces ?: context.assets.open("tarhun_fonts/catalog.tsv").bufferedReader().useLines { lines ->
            lines.map {
                val values = it.split('\t')
                Face(values[0], values[1], values[2], values[3].toInt(), values[4].toInt(),
                    values[5].toBoolean(), values[6].toInt(),
                    values[7].toBoolean(), values[8].toBoolean(), values[9].toBoolean())
            }.toList().also { packagedFaces = it }
        }
    }

    fun catalog(context: Context): List<GlassFont> {
        val bundled = faces(context).groupBy(Face::family).map { (id, group) ->
            fun weights(italic: Boolean) = group.filter { it.supports(italic) }
                .flatMap(Face::weights).distinct().sorted()
            GlassFont(id, group.first().name, weights(false), weights(true))
        }
        val imported = directory(context).listFiles().orEmpty().filter { it.isFile && it.nameWithoutExtension.matches(ImportedId) }
            .filter { it.extension == "font" }
            .mapNotNull { file ->
                val font = runCatching { Font.Builder(file).build() }.getOrNull() ?: return@mapNotNull null
                val name = runCatching { File(file.parentFile, "${file.nameWithoutExtension}.name").readText() }
                    .getOrDefault("Локальный шрифт")
                val weight = font.style.weight.coerceIn(100, 900)
                val italic = font.style.slant == FontStyle.FONT_SLANT_ITALIC
                GlassFont(file.nameWithoutExtension, name, if (italic) emptyList() else listOf(weight),
                    if (italic) listOf(weight) else emptyList(), imported = true)
            }.sortedBy(GlassFont::name)
        return listOf(system) + bundled + imported
    }

    fun typeface(context: Context, raw: GlassTextStyle): Typeface {
        val choice = raw.normalized()
        val key = Triple(choice.family, choice.weight, choice.italic)
        typefaces.get(key)?.let { return it }
        if (choice.family == "system") return Typeface.create(Typeface.DEFAULT, choice.weight, choice.italic)

        val font = try {
            if (choice.family.matches(ImportedId)) {
                val file = File(directory(context), "${choice.family}.font")
                if (file.isFile) Font.Builder(file).build() else null
            } else {
                val group = faces(context).filter { it.family == choice.family }
                val matchingSlant = group.filter { it.supports(choice.italic) }.ifEmpty { group }
                val face = matchingSlant.minByOrNull { abs(choice.weight - choice.weight.coerceIn(it.min, it.max)) }
                if (face == null) null else buildFont(context, face, choice)
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: android.content.res.Resources.NotFoundException) {
            null
        }
        if (font == null) return Typeface.create(Typeface.DEFAULT, choice.weight, choice.italic)
        val fallback = faces(context).first { it.family == "notosans" && !it.italic }
        val builder = Typeface.CustomFallbackBuilder(FontFamily.Builder(font).build())
            .setStyle(font.style)
            .setSystemFallback("sans-serif")
        if (choice.family != "notosans") {
            builder.addCustomFallback(FontFamily.Builder(buildFont(context, fallback, choice.copy(italic = false))).build())
        }
        return builder.build().also { typefaces.put(key, it) }
    }

    private fun buildFont(context: Context, face: Face, choice: GlassTextStyle): Font {
        val resource = context.resources.getIdentifier(face.resource, "font", context.packageName)
        val weight = choice.weight.coerceIn(face.min, face.max)
        val italic = face.italic || (choice.italic && face.slant != 0)
        val builder = Font.Builder(context.resources, resource).setWeight(weight)
            .setSlant(if (italic) FontStyle.FONT_SLANT_ITALIC else FontStyle.FONT_SLANT_UPRIGHT)
        if (face.min != face.max) {
            builder.setFontVariationSettings("'wght' $weight" +
                if (italic && face.slant != 0) ", 'slnt' ${face.slant}" else "")
        }
        return builder.build()
    }

    internal fun textLayout(context: Context, choice: GlassTextStyle, text: String): Int {
        if (choice.family != "system") {
            val face = faces(context).firstOrNull {
                it.family == choice.family && it.supports(choice.italic) && choice.weight in it.weights
            } ?: return 0
            if ((!face.tenge && '₸' in text) ||
                (!face.cyrillic && text.any { it in 'А'..'я' || it == 'Ё' || it == 'ё' }) ||
                (!face.kazakh && text.any { it in "ӘҒҚҢӨҰҮҺІәғқңөұүһі" })) return 0
        }
        val slant = if (choice.italic) "i" else "r"
        return context.resources.getIdentifier(
            "tarhun_text_${choice.family}_${choice.weight}_$slant", "layout", context.packageName,
        )
    }

    fun clockLayout(context: Context, raw: GlassTextStyle): Int {
        return liveTextLayout(context, raw, "clock")
    }

    internal fun timerLayout(context: Context, raw: GlassTextStyle): Int =
        liveTextLayout(context, raw, "timer")

    private fun liveTextLayout(context: Context, raw: GlassTextStyle, type: String): Int {
        val choice = raw.normalized()
        val weight = standardWeights.minBy { abs(it - choice.weight) }
        val style = if (choice.italic) "i" else "r"
        val family = choice.family.takeUnless { it.matches(ImportedId) } ?: "system"
        val chosen = context.resources.getIdentifier("tarhun_${type}_${family}_${weight}_$style", "layout", context.packageName)
        return if (chosen != 0) chosen else
            context.resources.getIdentifier("tarhun_${type}_system_${weight}_$style", "layout", context.packageName)
    }

    @Synchronized
    @Throws(IOException::class, IllegalArgumentException::class)
    fun importFont(context: Context, uri: Uri): String {
        val folder = directory(context)
        if (!folder.exists() && !folder.mkdirs()) throw IOException("Font storage unavailable")
        val temporary = File.createTempFile("import-", ".tmp", folder)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Font file unavailable")
            stream.use { input ->
                temporary.outputStream().use { output ->
                    var total = 0L
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MaxBytes) { "Font exceeds 12 MiB" }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            }
            require(temporary.length() >= 12) { "Font header is incomplete" }
            val signature = DataInputStream(temporary.inputStream()).use { it.readInt() }
            require(signature == 0x00010000 || signature == 0x4F54544F) { "Expected a TTF or OTF font" }
            Font.Builder(temporary).build()
            val id = "user_" + digest.digest().joinToString("") { "%02x".format(it) }
            val destination = File(folder, "$id.font")
            if (destination.exists()) return id
            require(folder.listFiles().orEmpty().count { it.extension == "font" } < MaxImports) { "Font limit reached" }
            val displayName = if (uri.scheme == "content") {
                runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                }.getOrNull()
            } else {
                uri.lastPathSegment
            }
            val name = displayName?.substringBeforeLast('.')?.filterNot { it.isISOControl() }
                ?.take(80)?.takeIf { it.isNotBlank() } ?: "Локальный шрифт"
            File(folder, "$id.name").writeText(name)
            if (!temporary.renameTo(destination)) throw IOException("Unable to save font")
            return id
        } finally {
            temporary.delete()
        }
    }

    private fun directory(context: Context) = File(context.noBackupFilesDir, "glass_fonts")
    private val ImportedId = Regex("user_[0-9a-f]{64}")
}
