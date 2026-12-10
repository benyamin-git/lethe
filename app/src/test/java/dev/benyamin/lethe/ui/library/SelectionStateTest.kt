package dev.benyamin.lethe.ui.library

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionStateTest {

    @Test
    fun addsEveryIdWhenTheSelectionDoesNotContainThem() {
        assertEquals(
            SelectionState(active = true, selectedIds = setOf("a", "b", "c")),
            SelectionState(active = true, selectedIds = setOf("a"))
                .toggleIds(setOf("b", "c")),
        )
    }

    @Test
    fun removesEveryIdWhenTheSelectionContainsAllOfThem() {
        assertEquals(
            SelectionState(active = true, selectedIds = setOf("a")),
            SelectionState(active = true, selectedIds = setOf("a", "b"))
                .toggleIds(setOf("b")),
        )
    }

    @Test
    fun partialOverlapAddsTheMissingIds() {
        assertEquals(
            SelectionState(active = true, selectedIds = setOf("a", "b")),
            SelectionState(active = true, selectedIds = setOf("a"))
                .toggleIds(setOf("a", "b")),
        )
    }

    @Test
    fun removingTheLastIdsLeavesSelectionMode() {
        assertEquals(
            SelectionState(),
            SelectionState(active = true, selectedIds = setOf("a"))
                .toggleIds(setOf("a")),
        )
    }

    @Test
    fun emptyIdsLeaveTheSelectionUntouched() {
        val state = SelectionState(active = true, selectedIds = setOf("a"))
        assertEquals(state, state.toggleIds(emptySet()))
    }
}
