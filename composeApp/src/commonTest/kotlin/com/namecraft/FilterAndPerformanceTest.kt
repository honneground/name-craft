package com.namecraft

import com.namecraft.engine.FilterEngine
import com.namecraft.engine.PreviewPipeline
import com.namecraft.model.CaseMode
import com.namecraft.model.FileItem
import com.namecraft.model.InsertPosition
import com.namecraft.model.RenameTarget
import com.namecraft.model.SimpleConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.measureTime

class FilterAndPerformanceTest {

    private val sample = listOf(
        FileItem("1", "IMG_001.jpg", "/r"),
        FileItem("2", "IMG_002.png", "/r"),
        FileItem("3", "notes.txt", "/r"),
        FileItem("4", ".hidden_file", "/r", isHidden = true),
        FileItem("5", "Vacation", "/r", isDirectory = true),
    )

    @Test
    fun filtersByHiddenTargetAndExtensionOrWildcard() {
        assertEquals(3, FilterEngine.filter(sample, false, RenameTarget.FILES_ONLY, "").size)
        assertEquals(4, FilterEngine.filter(sample, true, RenameTarget.FILES_ONLY, "").size)
        assertEquals(1, FilterEngine.filter(sample, false, RenameTarget.FOLDERS_ONLY, "").size)
        assertEquals(4, FilterEngine.filter(sample, false, RenameTarget.BOTH, "").size)
        assertEquals(2, FilterEngine.filter(sample, false, RenameTarget.FILES_ONLY, ".jpg, .png").size)
        assertEquals(1, FilterEngine.filter(sample, false, RenameTarget.FILES_ONLY, "IMG_*.jpg").size)
        assertEquals(1, FilterEngine.filter(sample, false, RenameTarget.FILES_ONLY, "note").size)
    }

    @Test
    fun tenThousandFilePreviewCompletesQuickly() {
        val largeList = List(10_000) { i ->
            FileItem(
                id = "/photos/IMG_${i.toString().padStart(5, '0')}.JPG",
                name = "IMG_${i.toString().padStart(5, '0')}.JPG",
                parentRef = "/photos",
                platformRef = "/photos/IMG_${i.toString().padStart(5, '0')}.JPG",
            )
        }
        val config = SimpleConfig(
            find = "IMG_",
            replace = "vacation_",
            caseMode = CaseMode.LOWER,
            numberingEnabled = true,
            numberStart = 1,
            numberPadding = 5,
            numberSeparator = "-",
            numberPosition = InsertPosition.SUFFIX,
        )
        val rules = config.toRules()
        var changed = 0
        val elapsed = measureTime {
            val out = PreviewPipeline.compute(
                allItems = largeList,
                rules = rules,
                includeHidden = false,
                target = RenameTarget.FILES_ONLY,
                filterQuery = "",
            )
            changed = out.summary.changedCount
        }
        assertEquals(10_000, changed)
        assertTrue(elapsed.inWholeMilliseconds < 5_000L, "Expected fast 10k preview, took $elapsed")
    }
}
