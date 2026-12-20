package com.shiti.quiz

import android.os.Bundle
import android.content.ComponentCallbacks2
import android.content.Context
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModel
import com.shiti.quiz.document.DocumentRecognitionManager
import com.shiti.quiz.importer.parser.AndroidPdfTextSupport
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.data.AndroidQuizStorage
import com.shiti.quiz.application.GetStudyRecord
import com.shiti.quiz.ui.app.ShitiAppShell
import com.shiti.quiz.ui.components.clearMathRenderCaches
import com.shiti.quiz.ui.screens.ImportDraftState
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiQuizTheme
import com.shiti.quiz.util.LauncherIconSwitcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var startup: ShitiStartupState

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        AndroidPdfTextSupport.initialize(applicationContext)
        startup = ViewModelProvider(this)[ShitiStartupState::class.java]
        startup.start(applicationContext)
        val importDraft = ViewModelProvider(this)[ImportDraftState::class.java]
        setContent {
            val recordReader = remember(applicationContext) {
                GetStudyRecord(AndroidQuizStorage.open(applicationContext)::getStudyRecord)
            }
            val darkTheme = QuizRepository.darkThemeEnabled
            SideEffect {
                applyStatusBarTheme(darkTheme)
            }
            ShitiQuizTheme(darkTheme = darkTheme) {
                if (startup.isReady) {
                    ShitiStartupGate {
                        ShitiAppShell(importDraft, recordReader)
                    }
                } else {
                    ShitiStartupStatus(
                        failed = startup.hasFailed,
                        onRetry = { startup.start(applicationContext) }
                    )
                }
            }
        }
    }

    override fun onStop() {
        if (::startup.isInitialized && startup.isReady) {
            // Complete the writer barrier before returning: a stopped process may be killed
            // immediately and an application-owned coroutine cannot extend its lifetime.
            try {
                QuizRepository.flushPersistence()
            } catch (error: Exception) {
                Log.e("ShitiStartup", "Unable to flush local data", error)
            }
        }
        super.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        clearMathRenderCaches()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) clearMathRenderCaches()
    }

    private fun applyStatusBarTheme(darkTheme: Boolean) {
        window.statusBarColor = if (darkTheme) {
            Color(0xFF0E1728).toArgb()
        } else {
            Color(0xFFEEF3FC).toArgb()
        }
        window.navigationBarColor = if (darkTheme) {
            Color(0xFF131F33).toArgb()
        } else {
            Color(0xFFFCFDFF).toArgb()
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }
}

/** Retains a single startup attempt across configuration changes. */
class ShitiStartupState : ViewModel() {
    var isReady by mutableStateOf(false)
        private set
    var hasFailed by mutableStateOf(false)
        private set
    private var isLoading = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun start(context: Context) {
        if (isReady || isLoading) return
        val appContext = context.applicationContext
        isLoading = true
        hasFailed = false
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    // Publish restored Compose state together, after the migration has committed.
                    synchronized(QuizRepository) {
                        Snapshot.withMutableSnapshot { QuizRepository.init(appContext) }
                    }
                }
                // This manager resumes workflows on its Main scope after restoring its state.
                DocumentRecognitionManager.init(appContext)
                withContext(Dispatchers.IO) {
                    com.shiti.quiz.sync.webdav.WebDavAutoBackup.schedule(appContext)
                    LauncherIconSwitcher.applyShitiMode(appContext, QuizRepository.shitiModeEnabled)
                }
                isReady = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("ShitiStartup", "Unable to load local data", error)
                hasFailed = true
            } finally {
                isLoading = false
            }
        }
    }

    override fun onCleared() {
        scope.cancel()
        super.onCleared()
    }
}

@Composable
private fun ShitiStartupStatus(failed: Boolean, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("拾题", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(24.dp))
        if (failed) {
            Text(
                "暂时无法读取本地数据，请重试。",
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) { Text("重新加载") }
        } else {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text("正在加载题库…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ShitiStartupGate(
    content: @Composable () -> Unit
) {
    val shouldShowStartupSplash = remember { QuizRepository.shitiModeEnabled && QuizRepository.startupSplashEnabled }
    var showSplash by remember { mutableStateOf(shouldShowStartupSplash) }
    var splashProgress by remember { mutableFloatStateOf(if (shouldShowStartupSplash) 0f else 1f) }

    LaunchedEffect(shouldShowStartupSplash) {
        if (shouldShowStartupSplash) {
            splashProgress = 1f
            delay(ShitiMotion.SplashHoldMillis.toLong())
            showSplash = false
        } else {
            splashProgress = 1f
            showSplash = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        content()
        AnimatedVisibility(
            visible = showSplash,
            exit = fadeOut(animationSpec = tween(durationMillis = ShitiMotion.SplashFadeMillis))
        ) {
            ShitiSplashArtwork(progress = splashProgress)
        }
    }
}

@Composable
private fun ShitiSplashArtwork(progress: Float) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ShitiColors.BgApp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.splash_screen_study),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.FillWidth,
            alignment = Alignment.TopCenter
        )
        ShitiSplashNativeOverlay(progress = progress)
    }
}

@Composable
private fun ShitiSplashNativeOverlay(progress: Float) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val progressBarWidth = maxWidth * 0.54f
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(
                    top = maxHeight * 0.712f,
                    start = 34.dp,
                    end = 34.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "拾题",
                    color = Color(0xFF4F7CFF),
                    fontSize = 41.sp,
                    lineHeight = 47.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "让自律成为习惯，让成长看得见",
                color = Color(0xFF7C9ED6),
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            Spacer(Modifier.height(30.dp))
            ShitiSplashProgressBar(
                progress = progress,
                modifier = Modifier
                    .width(progressBarWidth)
                    .height(18.dp)
            )
            Spacer(Modifier.height(24.dp))
            Text(
                text = "正在加载中…",
                color = Color(0xFF7C9ED6),
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ShitiSplashProgressBar(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(999.dp)
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = ShitiMotion.SplashHoldMillis),
        label = "splashProgress"
    )

    Box(
        modifier = modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.46f))
            .border(1.dp, Color(0xFFC8D8F4).copy(alpha = 0.62f), shape)
    ) {
        if (animatedProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedProgress)
                    .clip(shape)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color(0xFFFF6EA7),
                                Color(0xFFFFA9CF)
                            )
                        )
                    )
            ) {
                Text(
                    text = "✦",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 10.dp)
                )
            }
        }
    }
}
