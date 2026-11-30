package com.vyro.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vyro.app.ui.screens.AnalyzingScreen
import com.vyro.app.ui.screens.EditorScreen
import com.vyro.app.ui.screens.ExportScreen
import com.vyro.app.ui.screens.HomeScreen
import com.vyro.app.ui.screens.LiveClipperScreen
import com.vyro.app.ui.screens.ResultsScreen
import com.vyro.app.ui.screens.SettingsScreen
import com.vyro.app.ui.screens.Slice0Screen
import com.vyro.app.ui.screens.VyroScreen
import com.vyro.app.ui.theme.VyroBackground
import com.vyro.app.ui.theme.VyroPrimary
import com.vyro.app.ui.theme.VyroTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent { VyroTheme { VyroApp() } }
    }
}

@Composable
fun VyroApp() {
    var showSplash by remember { mutableStateOf(true) }
    var backStack by remember { mutableStateOf<List<VyroScreen>>(listOf(VyroScreen.Home)) }

    if (showSplash) {
        VyroSplash(onTimeout = { showSplash = false })
        return
    }

    fun navigate(screen: VyroScreen) { backStack = backStack + screen }
    fun goBack() { if (backStack.size > 1) backStack = backStack.dropLast(1) }

    Surface(modifier = Modifier.fillMaxSize(), color = VyroBackground) {
        when (val screen = backStack.last()) {
            is VyroScreen.Home -> HomeScreen(nav = ::navigate)
            is VyroScreen.Analyzing -> AnalyzingScreen(
                onComplete = { backStack = listOf(VyroScreen.Results) },
                onCancel = ::goBack,
            )
            is VyroScreen.Results -> ResultsScreen(
                onBack = ::goBack,
                onEdit = { index -> navigate(VyroScreen.Editor(index)) },
            )
            is VyroScreen.Editor -> EditorScreen(
                clipIndex = screen.clipIndex,
                onBack = ::goBack,
                onExport = { navigate(VyroScreen.Export) },
            )
            is VyroScreen.Live -> LiveClipperScreen(
                onBack = ::goBack,
                onEdit = { navigate(VyroScreen.Editor(0)) },
            )
            is VyroScreen.Export -> ExportScreen(onDone = ::goBack)
            is VyroScreen.Settings -> SettingsScreen(
                onBack = ::goBack,
                onOpenEngineTest = { navigate(VyroScreen.EngineTest) },
            )
            is VyroScreen.EngineTest -> Slice0Screen(onBack = ::goBack)
        }
    }
}

@Composable
fun VyroSplash(onTimeout: () -> Unit) {
    LaunchedEffect(Unit) { delay(1500); onTimeout() }
    Box(modifier = Modifier.fillMaxSize().background(VyroBackground), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("VYRO", color = VyroPrimary, fontSize = 48.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
            Text("Every Moment, Made Powerful.", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
        }
    }
}
