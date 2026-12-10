package com.wokant.luminostudy.offline

import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermissions

interface OfflineDenialMarker {
    fun isPresent(): Boolean
    fun block()
    fun clear()
}

/** An empty, deny-only file under the app's private noBackupFilesDir. */
internal class FileOfflineDenialMarker(directory: File) : OfflineDenialMarker {
    private val parent = directory.toPath()
    private val marker = parent.resolve("lumino-offline-denied-v1")

    override fun isPresent(): Boolean {
        requireDirectory()
        // Any object at this path is a denial, including a corrupt marker or a link.
        if (attributes(marker) != null) return true
        requireDirectory()
        return false
    }

    override fun block() {
        requireDirectory()
        try {
            Files.createFile(marker, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        } catch (_: FileAlreadyExistsException) {
            // A previous denial is never overwritten.
        }
        requireEmptyRegularMarker()
        FileChannel.open(marker, WRITE, NOFOLLOW_LINKS).use { it.force(true) }
        syncDirectory()
    }

    override fun clear() {
        if (!isPresent()) return
        requireEmptyRegularMarker()
        Files.delete(marker)
        syncDirectory()
    }

    private fun syncDirectory() {
        FileChannel.open(parent, READ, NOFOLLOW_LINKS).use { it.force(true) }
    }

    private fun requireDirectory() {
        if (attributes(parent)?.isDirectory != true) throw IOException("Offline denial storage is unavailable")
    }

    private fun requireEmptyRegularMarker() {
        val state = attributes(marker)
        if (state?.isRegularFile != true || state.size() != 0L) throw IOException("Offline denial marker is invalid")
    }

    private fun attributes(path: Path): BasicFileAttributes? = try {
        Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
    } catch (_: NoSuchFileException) {
        null
    }
}
