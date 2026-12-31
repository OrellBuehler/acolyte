package ch.orellbuehler.acolyte.ui.cleanup

import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.cleanup.CleanupLineKind
import ch.orellbuehler.acolyte.feature.cleanup.CleanupRuleState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CleanupWordsTest {
    private fun string(name: String): Int = R.string::class.java.getField(name).getInt(null)

    @Test
    fun everyWhyKeyResolves() {
        for (key in listOf("finished_by", "last_watched", "added_unwatched", "asked_by")) {
            val res = cleanupWhyRes(key)
            assertNotNull(res, key)
            assertEquals(string("cleanup_why_$key"), res, key)
        }
        assertNull(cleanupWhyRes("something_new"))
    }

    @Test
    fun everySkipKeyResolves() {
        for (key in listOf(
            "keep",
            "protected",
            "downloading",
            "asked_not_available",
            "added_today",
            "hands_off",
            "file_kept",
            "shared_file",
            "other_folder",
        )) {
            val res = cleanupSkipRes(key)
            assertNotNull(res, key)
            assertEquals(string("cleanup_skip_$key"), res, key)
        }
        assertNull(cleanupSkipRes(""))
        assertNull(cleanupSkipRes("something_new"))
    }

    @Test
    fun everyLinePartHasWords() {
        for (kind in CleanupLineKind.entries) {
            assertEquals(string("cleanup_line_" + kind.name.lowercase()), cleanupLineRes(kind), kind.name)
        }
    }

    @Test
    fun everyStateHasWords() {
        for (state in CleanupRuleState.entries) {
            assertEquals(string("cleanup_state_" + state.wire), cleanupStateRes(state), state.name)
        }
    }
}
