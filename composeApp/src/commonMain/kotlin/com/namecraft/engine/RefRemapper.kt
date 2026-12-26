package com.namecraft.engine

import com.namecraft.model.RenameMapping

/**
 * Follows a set of picked items through a rename or undo, including items whose parent folder was
 * renamed in the same batch, so a rescan covers exactly what the user picked and nothing else.
 */
object RefRemapper {
    /** Maps refs from before a batch to where they are after it. */
    fun forward(refs: List<String>, mappings: List<RenameMapping>): List<String> {
        val byOldRef = mappings.associateBy { it.oldRef }
        return refs.map { translate(it, byOldRef) }
    }

    /** Maps refs from after a batch to where they were before it. */
    fun backward(refs: List<String>, mappings: List<RenameMapping>): List<String> {
        val byOldRef = mappings.associateBy { it.oldRef }
        val originalOf = mappings.associate { translate(it.oldRef, byOldRef) to it.oldRef }
        return refs.map { restore(it, originalOf) }
    }

    private fun translate(ref: String, byOldRef: Map<String, RenameMapping>): String {
        val mapping = byOldRef[ref]
        if (mapping?.movedTo != null) return mapping.newRef
        if (isOpaque(ref)) return mapping?.newRef ?: ref
        val sep = lastSeparator(ref)
        if (sep <= 0) return ref
        val parent = translate(ref.substring(0, sep), byOldRef)
        return if (mapping != null) parent + ref[sep] + mapping.newName else parent + ref.substring(sep)
    }

    private fun restore(ref: String, originalOf: Map<String, String>): String {
        originalOf[ref]?.let { return it }
        if (isOpaque(ref)) return ref
        val sep = lastSeparator(ref)
        if (sep <= 0) return ref
        return restore(ref.substring(0, sep), originalOf) + ref.substring(sep)
    }

    private fun isOpaque(ref: String) = ref.startsWith("content://")
    private fun lastSeparator(ref: String) = maxOf(ref.lastIndexOf('/'), ref.lastIndexOf('\\'))
}
