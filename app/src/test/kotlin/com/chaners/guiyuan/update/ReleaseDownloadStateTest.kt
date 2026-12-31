package com.chaners.guiyuan.update

import android.app.Application
import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.chaners.guiyuan.BuildConfig
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowDownloadManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class, shadows = [ReleaseDownloadStateTest.DownloadShadow::class])
class ReleaseDownloadStateTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val manager get() = requireNotNull(context.getSystemService(DownloadManager::class.java))
    private val shadow get() = Shadow.extract<DownloadShadow>(manager)
    private val release = StableRelease(
        BuildConfig.VERSION_NAME,
        ReleaseBuild.parse(BuildConfig.BUILD_ID)!!.let { ReleaseBuild(it.date, it.sequence + 1) },
        "v${BuildConfig.VERSION_NAME}",
        "",
    ).let { it.copy(asset = ReleaseAsset(it.assetName, 3L, "a".repeat(64))) }

    @Before
    fun reset() {
        ShadowDownloadManager.reset()
        context.getSharedPreferences("guiyuan_release_download", Context.MODE_PRIVATE).edit().clear().commit()
        // Robolectric starts numbering at zero; use a positive ID matching the persisted contract.
        val unused = manager.enqueue(DownloadManager.Request(Uri.parse("https://example.com/unused")))
        manager.remove(unused)
    }

    private fun newState() = ReleaseDownloadState(context) { error("Unexpected asset failure") }

    private fun status(id: Long, status: Int) {
        Shadow.extract<ShadowDownloadManager.ShadowRequest>(shadow.getRequest(id)).setStatus(status)
    }

    @Test
    fun queryFailureRecoversSameCompletedTransferWithoutRemovingOrEnqueueing() = runBlocking {
        val state = newState()
        state.start(release)
        val id = requireNotNull(state.activeId)
        status(id, DownloadManager.STATUS_RUNNING)
        assertTrue(state.refresh())
        shadow.failQuery = true
        assertFalse(state.refresh())
        assertEquals(DownloadPhase.StatusUnknown, state.progress.phase)
        assertEquals(id, state.activeId)
        state.start(release)
        assertEquals(id, state.activeId)
        val other = release.copy(build = release.build.copy(sequence = release.build.sequence + 1), asset = null)
            .let { it.copy(asset = ReleaseAsset(it.assetName, 3L, "b".repeat(64))) }
        state.start(other)
        assertEquals(id, state.activeId)
        assertEquals(1, shadow.requestCount)
        val reopened = newState()
        assertEquals(id, reopened.activeId)
        status(id, DownloadManager.STATUS_SUCCESSFUL)
        shadow.completedFile = File(context.cacheDir, "public.apk").apply { writeText("abc") }
        shadow.failQuery = false
        state.retryStatus()
        assertEquals(1, state.observationRequest)
        assertFalse(state.refresh())
        // Deliberately invalid digest: the original completed file is verified, not replaced.
        assertEquals(DownloadPhase.VerificationFailed, state.progress.phase)
        assertEquals(listOf(id), shadow.openedIds)
        assertNotNull(shadow.getRequest(id))
        assertEquals(1, shadow.requestCount)
        assertTrue(shadow.completedFile!!.exists())
    }

    @Test
    fun cancellingStaleRunningStatusPreservesAlreadyCompletedTransfer() = runBlocking {
        val state = newState()
        state.start(release)
        val id = requireNotNull(state.activeId)
        status(id, DownloadManager.STATUS_RUNNING)
        assertTrue(state.refresh())
        status(id, DownloadManager.STATUS_SUCCESSFUL)
        shadow.completedFile = File(context.cacheDir, "public.apk").apply { writeText("abc") }
        state.cancel(id)
        assertEquals(DownloadPhase.VerificationFailed, state.progress.phase)
        assertEquals(id, state.activeId)
        assertEquals(listOf(id), shadow.openedIds)
        assertNotNull(shadow.getRequest(id))
        assertTrue(shadow.completedFile!!.exists())
    }

    @Test
    fun failedTransferCanRetryAndActualRunningTransferCanCancel() = runBlocking {
        val state = newState()
        state.start(release)
        val oldId = requireNotNull(state.activeId)
        status(oldId, DownloadManager.STATUS_FAILED)
        assertFalse(state.refresh())
        assertEquals(DownloadPhase.Failed, state.progress.phase)
        state.start(release)
        val id = requireNotNull(state.activeId)
        assertTrue(id != oldId)
        assertNull(shadow.getRequest(oldId))
        status(id, DownloadManager.STATUS_RUNNING)
        assertTrue(state.refresh())
        state.cancel(oldId)
        assertEquals(id, state.activeId)
        assertNotNull(shadow.getRequest(id))
        state.cancel(id)
        assertNull(state.activeId)
        assertNull(shadow.getRequest(id))
        assertEquals(DownloadPhase.Idle, state.progress.phase)
    }

    @Test
    fun failedCancellationQueryKeepsOwnershipAndCanResumeRunningTransfer() = runBlocking {
        val state = newState()
        state.start(release)
        val id = requireNotNull(state.activeId)
        status(id, DownloadManager.STATUS_RUNNING)
        assertTrue(state.refresh())
        shadow.failQuery = true
        state.cancel(id)
        assertEquals(DownloadPhase.StatusUnknown, state.progress.phase)
        assertEquals(id, state.activeId)
        assertNotNull(shadow.getRequest(id))
        shadow.failQuery = false
        state.retryStatus()
        assertTrue(state.refresh())
        assertEquals(DownloadPhase.Running, state.progress.phase)
        assertEquals(id, state.activeId)
        assertEquals(1, shadow.requestCount)
    }

    @Implements(DownloadManager::class)
    class DownloadShadow : ShadowDownloadManager() {
        @Volatile var failQuery = false
        var completedFile: File? = null
        val openedIds = mutableListOf<Long>()

        @Implementation
        override fun query(query: DownloadManager.Query): Cursor {
            if (failQuery) throw IllegalStateException("Download provider unavailable")
            return super.query(query)
        }

        @Implementation
        fun openDownloadedFile(id: Long): ParcelFileDescriptor {
            openedIds += id
            return ParcelFileDescriptor.open(requireNotNull(completedFile), ParcelFileDescriptor.MODE_READ_ONLY)
        }
    }
}
