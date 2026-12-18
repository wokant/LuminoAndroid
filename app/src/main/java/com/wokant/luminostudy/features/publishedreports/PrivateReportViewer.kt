package com.wokant.luminostudy.features.publishedreports

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.wokant.luminostudy.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

private tailrec fun viewerActivity(context: Context): ComponentActivity = when (context) {
    is ComponentActivity -> context
    is ContextWrapper -> viewerActivity(context.baseContext)
    else -> error("Private viewer requires an activity")
}

internal fun isPrivateImage(bytes: ByteArray): Boolean {
    val jpeg = bytes.size >= 3 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte()
    val png = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
    return jpeg || (bytes.size >= png.size && png.indices.all { bytes[it] == png[it] })
}

/** The kernel proxy owns the backing array until its release callback. */
internal class MemoryPdf private constructor(
    private val renderer: PdfRenderer,
    private val descriptor: ParcelFileDescriptor,
) : Closeable {
    private var closed = false
    @Synchronized fun pages(): Int = if (closed) 0 else renderer.pageCount


    @Synchronized fun render(index: Int): Bitmap {
        check(!closed && index in 0 until renderer.pageCount)
        return renderer.openPage(index).use { page ->
            val scale = minOf(2.0, 1600.0 / page.width.coerceAtLeast(1), 2200.0 / page.height.coerceAtLeast(1))
            val bitmap = createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            try { page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); bitmap }
            catch (error: Exception) { bitmap.recycle(); throw error }
        }
    }

    @Synchronized override fun close() {
        if (closed) return
        closed = true
        try { renderer.close() } finally { descriptor.close() }
    }

    companion object {
        fun open(context: Context, bytes: ByteArray, beforeRenderer: ((ParcelFileDescriptor) -> Unit)? = null): MemoryPdf {
            val thread = HandlerThread("private-pdf-proxy")
            val released = AtomicBoolean(false)
            fun release() {
                if (released.compareAndSet(false, true)) {
                    bytes.fill(0)
                    thread.quitSafely()
                }
            }
            thread.start()
            val callback = object : ProxyFileDescriptorCallback() {
                override fun onGetSize(): Long = if (released.get()) 0 else bytes.size.toLong()
                override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                    if (released.get()) throw ErrnoException("read", OsConstants.EBADF)
                    if (offset < 0 || size < 0 || size > data.size) throw ErrnoException("read", OsConstants.EINVAL)
                    if (offset >= bytes.size) return 0
                    val count = minOf(size.toLong(), bytes.size.toLong() - offset).toInt()
                    bytes.copyInto(data, 0, offset.toInt(), offset.toInt() + count)
                    return count
                }
                override fun onRelease() = release()
            }
            var fd: ParcelFileDescriptor? = null
            try {
                val storage = context.getSystemService(StorageManager::class.java)
                fd = storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, Handler(thread.looper))
                beforeRenderer?.invoke(fd)
                val renderer = PdfRenderer(fd)
                return MemoryPdf(renderer, fd)
            } catch (error: Exception) {
                try { fd?.close() } finally { release() }
                throw error
            }
        }
    }
}

@Composable
fun PrivateReportViewer(transport: PrivateBinaryTransport, school: String, segments: List<String>,
    pdf: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { viewerActivity(context) }
    var active by remember(activity) { mutableStateOf(activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var generation by remember(school, segments) { mutableIntStateOf(0) }
    var bitmap by remember(school, segments) { mutableStateOf<Bitmap?>(null) }
    var renderer by remember(school, segments) { mutableStateOf<MemoryPdf?>(null) }
    var page by remember(school, segments) { mutableIntStateOf(0) }
    var failed by remember(school, segments) { mutableStateOf(false) }

    DisposableEffect(activity) {
        val window = activity.window
        val wasSecure = window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> active = false
                Lifecycle.Event.ON_RESUME -> { active = true; generation++ }
                else -> Unit
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose {
            activity.lifecycle.removeObserver(observer)
            if (!wasSecure) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
    DisposableEffect(school, segments, active, generation) {
        onDispose {
            renderer?.close()
            renderer = null
            bitmap?.eraseColor(Color.TRANSPARENT)
            bitmap = null
        }
    }
    LaunchedEffect(school, segments, active, generation) {
        if (!active) return@LaunchedEffect
        failed = false
        var bytes: ByteArray? = null
        try {
            bytes = transport.load(school, segments, if (pdf) setOf("application/pdf") else setOf("image/jpeg", "image/png"))
            if (pdf) {
                if (bytes.size < 5 || !bytes.copyOfRange(0, 5).contentEquals("%PDF-".toByteArray())) error("Invalid PDF")
                val opened = MemoryPdf.open(context, bytes)
                bytes = null
                renderer = opened
                page = 0
            } else {
                check(isPrivateImage(bytes))
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                check(bounds.outWidth in 1..8192 && bounds.outHeight in 1..8192 &&
                    bounds.outWidth.toLong() * bounds.outHeight <= 16_000_000)
                bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("Invalid image")
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true }
        finally { bytes?.fill(0) }
    }
    val currentRenderer = renderer
    LaunchedEffect(currentRenderer, page, active) {
        if (active && currentRenderer != null) {
            try {
                val rendered = withContext(Dispatchers.Default) { currentRenderer.render(page) }
                bitmap?.eraseColor(Color.TRANSPARENT)
                bitmap = rendered
            }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { bitmap = null; failed = true }
        }
    }
    Column {
        Button(onClick = onBack) { Text(stringResource(R.string.published_reports_back)) }
        if (active) {
            when {
                failed -> Text(stringResource(R.string.published_reports_error))
                bitmap != null -> Image(bitmap!!.asImageBitmap(), contentDescription = stringResource(R.string.published_reports_documents), modifier = Modifier.fillMaxWidth())
                else -> CircularProgressIndicator()
            }
            if (!failed && currentRenderer != null) {
                Button(onClick = { page-- }, enabled = page > 0) { Text(stringResource(R.string.published_reports_previous)) }
                Button(onClick = { page++ }, enabled = page + 1 < currentRenderer.pages()) { Text(stringResource(R.string.published_reports_next)) }
            }
        }
    }
}
