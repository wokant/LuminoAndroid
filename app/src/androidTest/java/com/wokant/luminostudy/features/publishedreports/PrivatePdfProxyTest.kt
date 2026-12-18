package com.wokant.luminostudy.features.publishedreports

import android.graphics.pdf.PdfDocument
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class PrivatePdfProxyTest {
    @Test fun proxySupportsSeekRenderAndRelease() {
        val document = PdfDocument()
        val page = document.startPage(PdfDocument.PageInfo.Builder(200, 300, 1).create())
        page.canvas.drawColor(android.graphics.Color.WHITE)
        document.finishPage(page)
        val output = ByteArrayOutputStream()
        document.writeTo(output)
        document.close()
        val bytes = output.toByteArray()
        val size = bytes.size
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        MemoryPdf.open(context, bytes) { descriptor ->
            val tail = ByteArray(4)
            assertEquals(4, android.system.Os.pread(descriptor.fileDescriptor, tail, 0, 4, (size - 4).toLong()))
            val header = ByteArray(5)
            assertEquals(5, android.system.Os.pread(descriptor.fileDescriptor, header, 0, 5, 0))
            assertEquals("%PDF-", String(header))
        }.use { pdf ->
            assertEquals(1, pdf.pages())
            val bitmap = pdf.render(0)
            assertTrue(bitmap.width > 0 && bitmap.height > 0)
            bitmap.recycle()
        }
        repeat(100) {
            if (bytes.all { it == 0.toByte() }) return
            Thread.sleep(50)
        }
        assertTrue("Proxy did not release its buffer", bytes.all { it == 0.toByte() })
    }

    @Test fun invalidPdfReleasesBuffer() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val failed = runCatching { MemoryPdf.open(context, bytes).close() }.isFailure
        assertTrue(failed)
        assertTrue(bytes.all { it == 0.toByte() })
    }
}
