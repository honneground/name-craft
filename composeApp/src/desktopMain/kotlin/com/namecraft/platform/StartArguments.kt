package com.namecraft.platform

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.nio.charset.StandardCharsets.UTF_16LE

/**
 * What the program was started with. On Windows Java gets it in the code page of the system, where a
 * Chinese folder name on a German computer turns into question marks, so Windows itself is asked.
 */
internal fun startArguments(args: Array<String>): List<String> {
    val isOwnProgram = System.getProperty("jpackage.app-path") != null && System.getProperty("os.name").startsWith("Windows")
    if (args.isEmpty() || !isOwnProgram) return args.toList()
    // The program itself comes first, and maybe options of its launcher.
    return runCatching { windowsCommandLine().takeLast(args.size) }.getOrNull()?.takeIf { it.size == args.size } ?: args.toList()
}

internal fun windowsCommandLine(): List<String> = Arena.ofConfined().use { arena ->
    val linker = Linker.nativeLinker()
    val kernel = SymbolLookup.libraryLookup("Kernel32", arena)
    val shell = SymbolLookup.libraryLookup("Shell32", arena)
    val line = linker.downcallHandle(kernel.find("GetCommandLineW").orElseThrow(), FunctionDescriptor.of(ADDRESS))
        .invokeWithArguments() as MemorySegment
    val count = arena.allocate(JAVA_INT)
    val list = linker.downcallHandle(shell.find("CommandLineToArgvW").orElseThrow(), FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS))
        .invokeWithArguments(line, count) as MemorySegment
    check(list.address() != 0L) { "Windows cannot read the command line" }
    try {
        val size = count.get(JAVA_INT, 0)
        val texts = list.reinterpret(size * ADDRESS.byteSize())
        List(size) { texts.getAtIndex(ADDRESS, it.toLong()).reinterpret(MAX_BYTES).getString(0, UTF_16LE) }
    } finally {
        linker.downcallHandle(kernel.find("LocalFree").orElseThrow(), FunctionDescriptor.of(ADDRESS, ADDRESS)).invokeWithArguments(list)
    }
}

/** Windows allows no longer command line. */
private const val MAX_BYTES = 32_768L * 2
