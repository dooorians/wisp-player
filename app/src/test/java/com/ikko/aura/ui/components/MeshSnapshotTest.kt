package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshSnapshotTest {
    @Test fun `the glass goes through a change of colours at every frame, as the background does`() {
        for (frame in 1L..45L) assertTrue(MeshSnapshot.due(nowMs = 5_000L + frame * 10, lastMs = 5_000L + (frame - 1) * 10, travelling = false))
    }

    @Test fun `while a page travels, a change of colours is taken up every tenth of a second at most`() {
        assertFalse(MeshSnapshot.due(nowMs = 5_050L, lastMs = 5_000L, travelling = true))
        assertTrue(MeshSnapshot.due(nowMs = 5_100L, lastMs = 5_000L, travelling = true))
    }

    @Test fun `the picture matches MESH_DOWN scale, as the background is drawn`() {
        assertEquals(1080 / MESH_DOWN, MeshSnapshot.sizeOf(1080))
        assertEquals(1240 / MESH_DOWN, MeshSnapshot.sizeOf(1240))
        assertEquals(1, MeshSnapshot.sizeOf(2))
    }
}
