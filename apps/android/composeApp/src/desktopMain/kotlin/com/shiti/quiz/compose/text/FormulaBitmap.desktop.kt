package com.shiti.quiz.compose.text

import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import org.scilab.forge.jlatexmath.TeXConstants
import org.scilab.forge.jlatexmath.TeXFormula
import java.awt.Color
import java.awt.Insets
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

private data class FormulaKey(val latex: String, val display: Boolean, val size: Float, val color: Int)
private val formulaCache = LinkedHashMap<FormulaKey, FormulaBitmap?>(32, 0.75f, true)
private val commandPattern = Regex("""\\([A-Za-z]+)""")
private val unsupportedCommands = setOf(
    "includegraphics", "input", "include", "write", "read", "openin", "openout",
    "newcommand", "renewcommand", "def", "gdef", "newenvironment", "renewenvironment",
    "definecolor", "DeclareMathOperator", "DeclareMathSizes"
)

private fun formulaInputSupported(latex: String): Boolean {
    if (latex.isBlank() || latex.length > 4096) return false
    var depth = 0
    latex.forEachIndexed { index, character ->
        if (index > 0 && latex[index - 1] == '\\') return@forEachIndexed
        if (character == '{' && ++depth > 64) return false
        if (character == '}' && --depth < 0) return false
    }
    if (depth != 0) return false
    val commands = commandPattern.findAll(latex).take(257).map { it.groupValues[1] }.toList()
    return commands.size <= 256 && commands.none { it in unsupportedCommands || it.startsWith("jlm") }
}

/** Pure Java rendering; disable commands that load external content or alter shared TeX macros. */
internal actual fun renderFormulaBitmap(latex: String, display: Boolean, fontSizePx: Float, argb: Int): FormulaBitmap? = synchronized(formulaCache) {
    if (!fontSizePx.isFinite() || fontSizePx !in 4f..192f || !formulaInputSupported(latex)) return@synchronized null
    val key = FormulaKey(latex, display, fontSizePx, argb)
    if (formulaCache.containsKey(key)) return@synchronized formulaCache[key]
    val result = try {
        val icon = TeXFormula(latex).createTeXIcon(if (display) TeXConstants.STYLE_DISPLAY else TeXConstants.STYLE_TEXT, fontSizePx)
        icon.setInsets(Insets(1, 1, 1, 1), true)
        icon.setForeground(Color(argb, true))
        val width = icon.iconWidth
        val height = icon.iconHeight
        if (width !in 1..4096 || height !in 1..2048 || width.toLong() * height > 2_000_000L) null
        else {
            val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            val graphics = image.createGraphics()
            try {
                graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                icon.paintIcon(null, graphics, 0, 0)
            } finally { graphics.dispose() }
            val bytes = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
            val bitmap = Image.makeFromEncoded(bytes).toComposeImageBitmap()
            FormulaBitmap(bitmap, width, height)
        }
    } catch (_: Exception) { null }
      catch (_: StackOverflowError) { null }
    formulaCache[key] = result
    var cachedPixels = formulaCache.values.filterNotNull().sumOf { it.widthPx.toLong() * it.heightPx }
    val entries = formulaCache.entries.iterator()
    while ((formulaCache.size > 64 || cachedPixels > 4_000_000L) && entries.hasNext()) {
        val entry = entries.next()
        cachedPixels -= entry.value?.let { it.widthPx.toLong() * it.heightPx } ?: 0L
        entries.remove()
    }
    result
}
