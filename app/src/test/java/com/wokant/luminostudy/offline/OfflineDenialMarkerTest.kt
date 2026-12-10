package com.wokant.luminostudy.offline

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineDenialMarkerTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun fileDenialPersistsAcrossInstancesUntilExplicitlyCleared() {
        val directory = temporary.newFolder()
        val marker = FileOfflineDenialMarker(directory)
        assertFalse(marker.isPresent())
        marker.block()
        marker.block()

        val file = File(directory, "lumino-offline-denied-v1")
        assertEquals(0L, file.length())
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())))
        val reopened = FileOfflineDenialMarker(directory)
        assertTrue(reopened.isPresent())
        reopened.clear()
        assertFalse(FileOfflineDenialMarker(directory).isPresent())
    }

    @Test
    fun corruptMarkerDeniesAndCannotBeCleared() {
        val directory = temporary.newFolder()
        val marker = FileOfflineDenialMarker(directory)
        val file = File(directory, "lumino-offline-denied-v1")
        file.writeText("unexpected")
        assertTrue(marker.isPresent())
        assertThrows(IOException::class.java) { marker.clear() }
        assertTrue(marker.isPresent())
    }

    @Test
    fun unavailableDirectoryIsNotTreatedAsAnAbsentMarker() {
        val marker = FileOfflineDenialMarker(File(temporary.root, "unavailable"))
        assertThrows(IOException::class.java) { marker.isPresent() }
        assertThrows(IOException::class.java) { marker.block() }
        assertThrows(IOException::class.java) { marker.clear() }
    }
}
