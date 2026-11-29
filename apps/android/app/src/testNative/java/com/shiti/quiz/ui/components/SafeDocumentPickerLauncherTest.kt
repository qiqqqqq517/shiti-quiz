package com.shiti.quiz.ui.components

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityOptionsCompat
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class SafeDocumentPickerLauncherTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before fun resetToasts() { ShadowToast.reset() }

    @Test fun availablePickerReceivesOriginalInputExactlyOnce() {
        val launcher = TestLauncher()
        val types = arrayOf("application/zip", "application/json", "text/*", "*/*")
        assertTrue(launcher.launchDocumentPicker(context, types))
        assertEquals(1, launcher.launches)
        assertSame(types, launcher.input)
        assertEquals(0, ShadowToast.shownToastCount())
    }

    @Test fun absentPickerIsReportedWithoutThrowingOrDispatchingCancellation() {
        val launcher = TestLauncher(ActivityNotFoundException("No document handler"))
        assertFalse(launcher.launchDocumentPicker(context, arrayOf("*/*")))
        assertEquals(1, launcher.launches)
        assertEquals("无法打开系统文件选择器，请启用系统文件应用后重试。", ShadowToast.getTextOfLatestToast())
    }

    @Test fun securityDenialIsReportedWithoutCrashing() {
        val launcher = TestLauncher(SecurityException("Document handler denied"))
        assertFalse(launcher.launchDocumentPicker(context, arrayOf("*/*")))
        assertEquals(1, launcher.launches)
        assertEquals("无法打开系统文件选择器，请检查系统文件应用的权限后重试。", ShadowToast.getTextOfLatestToast())
    }

    @Test fun programmingErrorsAreNotSilentlyTurnedIntoPickerUnavailability() {
        val failure = IllegalStateException("Launcher has not been registered")
        try {
            TestLauncher(failure).launchDocumentPicker(context, arrayOf("*/*"))
            throw AssertionError("Expected the original lifecycle error")
        } catch (actual: IllegalStateException) {
            assertSame(failure, actual)
        }
        assertEquals(0, ShadowToast.shownToastCount())
    }

    @Test fun cancellationIsNotSwallowed() {
        val failure = CancellationException("Cancelled")
        try {
            TestLauncher(failure).launchDocumentPicker(context, arrayOf("*/*"))
            throw AssertionError("Expected the original cancellation")
        } catch (actual: CancellationException) {
            assertSame(failure, actual)
        }
        assertEquals(0, ShadowToast.shownToastCount())
    }

    private class TestLauncher(private val failure: RuntimeException? = null) : ActivityResultLauncher<Array<String>>() {
        var launches = 0
        var input: Array<String>? = null
        override fun launch(input: Array<String>, options: ActivityOptionsCompat?) {
            launches++
            this.input = input
            failure?.let { throw it }
        }
        override fun unregister() = Unit
        override val contract: ActivityResultContract<Array<String>, *> = ActivityResultContracts.OpenDocument()
    }
}
