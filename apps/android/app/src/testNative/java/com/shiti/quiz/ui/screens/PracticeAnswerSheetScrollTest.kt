@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, androidx.compose.ui.InternalComposeUiApi::class)

package com.shiti.quiz.ui.screens

import android.app.Application
import android.content.Context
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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.state.QuizBank
import com.shiti.quiz.state.QuizRepository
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class PracticeAnswerSheetScrollTest {
    @Test fun selectingTheCurrentQuestionReturnsToTheTopWithoutMotion() = verifyCurrentQuestionJump(false)

    @Test fun selectingTheCurrentQuestionReturnsToTheTopWithMotion() = verifyCurrentQuestionJump(true)

    private fun verifyCurrentQuestionJump(motion: Boolean) = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val context = RuntimeEnvironment.getApplication()
        QuizRepository.resetForTesting()
        assertTrue(context.getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE).edit().clear().commit())
        QuizRepository.init(context)
        QuizRepository.setCardAnimationEnabled(context, motion)
        QuizRepository.setPracticeNextRequiresResult(context, false)
        val questions = (1..2).map { index -> Question(
            id = "scroll-$index", type = QuestionType.SINGLE,
            question = (1..50).joinToString("\n") { "第 $index 题的长题干第 $it 行" },
            options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A")
        ) }
        QuizRepository.banks.add(QuizBank("scroll-bank", "回顶回归", questions))
        QuizRepository.activeBankId = "scroll-bank"
        assertTrue(QuizRepository.startSequentialPracticeSession(2, setOf(QuestionType.SINGLE)))
        val sessionKey = QuizRepository.currentPracticeSessionKey()
        val controller = Robolectric.buildActivity(PracticeScrollTestActivity::class.java).setup().visible()
        val activity = controller.get()
        var frame = 0L
        fun nodes(dialogs: Boolean = false): List<SemanticsNode> {
            val result = mutableListOf<SemanticsNode>()
            fun collect(node: SemanticsNode) { result += node; node.children.forEach(::collect) }
            fun visit(view: View) {
                if (view is ViewRootForTest) collect(view.semanticsOwner.unmergedRootSemanticsNode)
                if (view is ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
            }
            if (dialogs) ShadowDialog.getShownDialogs().filter { it.isShowing }.forEach { visit(it.window!!.decorView) }
            else visit(activity.window.decorView)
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
        fun scrollNode(): SemanticsNode? = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.maxValue?.invoke()?.let { max -> max > 0f } == true
        }
        fun scrollOffset(): Float = checkNotNull(scrollNode()).config[SemanticsProperties.VerticalScrollAxisRange].value()
        fun clickAction(label: String, dialog: Boolean): (() -> Boolean)? {
            for (candidate in nodes(dialog)) {
                val matches = candidate.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
                    candidate.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
                if (!matches) continue
                var node: SemanticsNode? = candidate
                while (node != null) {
                    node.config.getOrNull(SemanticsActions.OnClick)?.action?.let { return it }
                    node = node.parent
                }
            }
            return null
        }
        try {
            awaitUi("真实练习页必须完成长题干布局") { scrollNode() != null && clickAction("打开答题卡", false) != null }
            assertTrue(checkNotNull(scrollNode()).config[SemanticsActions.ScrollBy].action!!.invoke(0f, 20_000f))
            awaitUi("回归必须先真实滚动到题目下方") { scrollOffset() > 200f }
            assertTrue(clickAction("打开答题卡", false)!!.invoke())
            awaitUi("真实答题卡必须显示当前题的题号") { clickAction("1", true) != null }
            assertTrue(clickAction("1", true)!!.invoke())
            awaitUi("点选当前题必须回到题顶，不能仅关闭答题卡") { scrollOffset() == 0f }
            assertEquals(0, QuizRepository.practiceIndex)
            assertEquals(sessionKey, QuizRepository.currentPracticeSessionKey())
        } finally {
            try { controller.pause().stop().destroy(); shadowOf(Looper.getMainLooper()).idle() }
            finally { QuizRepository.resetForTesting(); Dispatchers.resetMain() }
        }
    }
}

class PracticeScrollTestActivity : ComponentActivity() {
    private val frameClock = BroadcastFrameClock()
    private val compositionScope = CoroutineScope(SupervisorJob() +
        Handler(Looper.getMainLooper()).asCoroutineDispatcher("Practice scroll test UI") + frameClock)
    private val recomposer = Recomposer(compositionScope.coroutineContext)

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(android.R.style.Theme_Material_Light_NoActionBar)
        super.onCreate(savedInstanceState)
        compositionScope.launch { recomposer.runRecomposeAndApplyChanges() }
        setContent(parent = recomposer) { MaterialTheme { PracticeScreen() } }
    }

    fun sendFrame(nanos: Long) { frameClock.sendFrame(nanos) }

    override fun onDestroy() {
        super.onDestroy()
        recomposer.cancel()
        compositionScope.cancel()
    }
}
