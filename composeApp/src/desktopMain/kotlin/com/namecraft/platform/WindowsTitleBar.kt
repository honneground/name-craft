package com.namecraft.platform

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT

/** Windows draws the title bar and keeps it white above a dark app unless told otherwise. */
object WindowsTitleBar {
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20

    fun setDark(windowHandle: Long, dark: Boolean) {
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
                value.set(JAVA_INT, 0L, if (dark) 1 else 0)
                call.invokeWithArguments(
                    MemorySegment.ofAddress(windowHandle),
                    DWMWA_USE_IMMERSIVE_DARK_MODE,
                    value,
                    JAVA_INT.byteSize().toInt(),
                )
            }
        }
    }
}
