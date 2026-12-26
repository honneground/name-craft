package com.namecraft.platform

import java.awt.Color
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT

/** Windows draws the title bar. In the colors of the app the two look like one piece. */
object WindowsTitleBar {
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20
    private const val DWMWA_CAPTION_COLOR = 35
    private const val DWMWA_TEXT_COLOR = 36

    fun setColors(windowHandle: Long, dark: Boolean, background: Color, text: Color) {
        if (windowHandle == 0L || !System.getProperty("os.name").orEmpty().startsWith("Windows")) return
        // Purely cosmetic: older systems and runtimes simply keep the standard title bar.
        runCatching {
            Arena.ofConfined().use { arena ->
                val function = SymbolLookup.libraryLookup("dwmapi", arena).find("DwmSetWindowAttribute").orElseThrow()
                val call = Linker.nativeLinker().downcallHandle(
                    function,
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT),
                )
                val value = arena.allocate(JAVA_INT)
                fun set(attribute: Int, content: Int) {
                    value.set(JAVA_INT, 0L, content)
                    call.invokeWithArguments(MemorySegment.ofAddress(windowHandle), attribute, value, JAVA_INT.byteSize().toInt())
                }
                set(DWMWA_USE_IMMERSIVE_DARK_MODE, if (dark) 1 else 0)
                // Windows 10 does not know these two and ignores them.
                set(DWMWA_CAPTION_COLOR, background.forWindows())
                set(DWMWA_TEXT_COLOR, text.forWindows())
            }
        }
    }

    private fun Color.forWindows() = (blue shl 16) or (green shl 8) or red
}
