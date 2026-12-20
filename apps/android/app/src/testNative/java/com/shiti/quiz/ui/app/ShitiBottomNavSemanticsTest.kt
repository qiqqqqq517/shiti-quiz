package com.shiti.quiz.ui.app

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class ShitiBottomNavSemanticsTest {
    @Test fun selectedTabExposesTabRoleAndSelectedState() = verify(selected = true)

    @Test fun unselectedTabExposesUnselectedState() = verify(selected = false)

    private fun verify(selected: Boolean) = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        requestSelected = selected
        val controller = Robolectric.buildActivity(BottomNavSemanticsTestActivity::class.java).setup().visible()
        val activity = controller.get()
        var frame = 0L
        fun nodes(): List<SemanticsNode> {
            val result = mutableListOf<SemanticsNode>()
            fun collect(node: SemanticsNode) { result += node; node.children.forEach(::collect) }
            fun visit(view: View) {
                if (view is ViewRootForTest) collect(view.semanticsOwner.unmergedRootSemanticsNode)
                if (view is ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
            }
            visit(activity.window.decorView)
            return result
        }
        suspend fun awaitUi(message: String, condition: () -> Boolean) {
            val looper = shadowOf(Looper.getMainLooper())
            val matched = withTimeoutOrNull(5_000) {
                while (!condition()) {
                    looper.idle()
                    frame += 16_000_000L
                    activity.sendFrame(frame)
                    looper.idleFor(16, TimeUnit.MILLISECONDS)
                    delay(1)
                }
                true
            } ?: false
            assertTrue(message, matched)
        }
        try {
            awaitUi("底部标签栏必须完成布局") {
                nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "刷题" } == true }
            }
            val label = nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "刷题" } == true }
            var node: SemanticsNode? = label
            while (node != null && node.config.getOrNull(SemanticsProperties.Role) == null) node = node.parent
            assertNotNull(node)
            assertEquals(Role.Tab, node!!.config[SemanticsProperties.Role])
            assertEquals(selected, node.config[SemanticsProperties.Selected])
        } finally {
            try {
                controller.pause().stop().destroy()
                shadowOf(Looper.getMainLooper()).idle()
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    companion object {
        var requestSelected: Boolean = true
    }
}

class BottomNavSemanticsTestActivity : ComponentActivity() {
    private val frameClock = BroadcastFrameClock()
    private val compositionScope = CoroutineScope(SupervisorJob() +
        Handler(Looper.getMainLooper()).asCoroutineDispatcher("Bottom nav semantics test UI") + frameClock)
    private val recomposer = Recomposer(compositionScope.coroutineContext)

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(android.R.style.Theme_Material_Light_NoActionBar)
        super.onCreate(savedInstanceState)
        compositionScope.launch { recomposer.runRecomposeAndApplyChanges() }
        setContent(parent = recomposer) {
            MaterialTheme {
                ShitiBottomNavItem(tab = MainTab.Home, selected = ShitiBottomNavSemanticsTest.requestSelected, onClick = {})
            }
        }
    }

    fun sendFrame(nanos: Long) { frameClock.sendFrame(nanos) }

    override fun onDestroy() {
        super.onDestroy()
        recomposer.cancel()
        compositionScope.cancel()
    }
}