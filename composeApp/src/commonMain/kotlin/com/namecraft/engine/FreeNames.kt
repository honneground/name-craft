package com.namecraft.engine

import com.namecraft.model.CopySuffixStyle
import com.namecraft.model.FileItem
import com.namecraft.model.joinName
import com.namecraft.model.splitName

/** Gives items whose new name is taken the next free numbered name, e.g. `photo_1.jpg`. */
object FreeNames {
    private const val MAX_NUMBER = 99_999

    fun resolve(
        items: List<FileItem>,
        newNames: List<String>,
        allKnownItems: List<FileItem>,
        occupiedNames: Map<String, Set<String>>,
        style: CopySuffixStyle,
        /** False for items that go to another folder, where even an unchanged name can be taken. */
        staysInPlace: (FileItem) -> Boolean = { true },
    ): List<String> {
        fun key(parentRef: String, name: String) = parentRef to name.lowercase()

        // Names that will still be there afterwards: everything that is not being renamed.
        val taken = HashSet<Pair<String, String>>()
        val batchIds = items.mapTo(HashSet()) { it.id }
        allKnownItems.forEach { if (it.id !in batchIds) taken += key(it.parentRef, it.name) }
        occupiedNames.forEach { (parent, names) -> names.forEach { taken += key(parent, it) } }

        val wanted = HashSet<Pair<String, String>>()
        items.forEachIndexed { i, item ->
            if (newNames[i] == item.name && staysInPlace(item)) taken += key(item.parentRef, item.name)
            else wanted += key(item.parentRef, newNames[i])
        }

        val nextNumber = HashMap<Pair<String, String>, Int>()
        return items.mapIndexed { i, item ->
            val name = newNames[i]
            val wish = key(item.parentRef, name)
            val (stem, extension) = splitName(name, item.isDirectory)
            // Validation explains names without a stem; numbering them would hide the mistake.
            if ((name == item.name && staysInPlace(item)) || stem.isEmpty() || taken.add(wish)) return@mapIndexed name

            for (n in (nextNumber[wish] ?: 1)..MAX_NUMBER) {
                val candidate = joinName(stem + style.format(n), extension)
                val candidateKey = key(item.parentRef, candidate)
                if (candidateKey !in wanted && taken.add(candidateKey)) {
                    nextNumber[wish] = n + 1
                    return@mapIndexed candidate
                }
            }
            name
        }
    }
}
