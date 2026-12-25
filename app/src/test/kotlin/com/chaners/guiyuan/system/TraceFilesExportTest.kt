package com.chaners.guiyuan.system

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class TraceFilesExportTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun explicitExportReplacesLongerDestination() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val bytes = byteArrayOf(1, 2, 3, 4)
        val source = temporary.newFile("source").apply { writeBytes(bytes) }
        val destination = temporary.newFile("destination").apply { writeBytes(ByteArray(32) { 9 }) }
        val name = "Guiyuan-Trace-20261209-2076-20261209-120000-" +
            "12345678-abcd-4abc-8abc-123456789abc.perfetto-trace"
        val target = Uri.parse("content://media/export/1")
        val provider = TraceProvider(source, destination, target, name)
        provider.attachInfo(context, ProviderInfo().apply {
            authority = "media"
            exported = true
        })
        ShadowContentResolver.registerProviderInternal("media", provider)

        assertTrue(TraceFiles.export(context, name, bytes.size.toLong(), target))
        assertArrayEquals(bytes, destination.readBytes())
        assertArrayEquals(bytes, source.readBytes())
    }

    private class TraceProvider(
        private val source: File,
        private val destination: File,
        private val target: Uri,
        private val name: String,
    ) : ContentProvider() {
        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor = if (uri == target) {
            MatrixCursor(arrayOf("_display_name")).apply { addRow(arrayOf("trace-export.perfetto-trace")) }
        } else {
            check(uri == MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY))
            MatrixCursor(arrayOf("_id", "_display_name", "date_added", "_size")).apply {
                addRow(arrayOf<Any>(1L, name, 2_000_000_000L, source.length()))
            }
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            if (uri == target) {
                // This provider implements plain write without truncation, as Android permits.
                ParcelFileDescriptor.open(destination, ParcelFileDescriptor.parseMode(if (mode == "w") "rw" else mode))
            } else {
                check(mode == "r")
                ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
            }

        override fun getType(uri: Uri) = "application/octet-stream"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    }
}
