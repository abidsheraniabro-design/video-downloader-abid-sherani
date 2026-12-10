package com.abidsherani.videodownloader.ui

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.abidsherani.videodownloader.R
import com.abidsherani.videodownloader.clipboard.ForegroundClipboardMonitor
import com.abidsherani.videodownloader.ui.history.HistoryScreen
import com.abidsherani.videodownloader.ui.home.HomeScreen
import com.abidsherani.videodownloader.ui.onboarding.PermissionOnboardingCard
import com.abidsherani.videodownloader.ui.settings.SettingsScreen
import com.abidsherani.videodownloader.ui.splash.BrandedSplashScreen
import com.abidsherani.videodownloader.ui.theme.VideoDownloaderTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var clipboardMonitor: ForegroundClipboardMonitor
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        // Immediate handoff to Compose BrandedSplashScreen with identical @color/splash_bg -> zero flicker
        splashScreen.setOnExitAnimationListener { provider -> provider.remove() }

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        handleShareIntent(intent)

        lifecycleScope.launch {
            clipboardMonitor.detectedUrls.collect { parsed ->
                viewModel.handleIncomingUrl(parsed.canonicalUrl, preferOverlayBubble = true)
            }
        }

        setContent {
            val settings by viewModel.settings.collectAsState()
            val history by viewModel.downloadHistory.collectAsState()
            val inspectState by viewModel.inspectState.collectAsState()

            val localizedContext = rememberLocalizedContext(settings.languageCode)
            val layoutDir = if (settings.languageCode == "ur") LayoutDirection.Rtl else LayoutDirection.Ltr

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalLayoutDirection provides layoutDir
            ) {
                VideoDownloaderTheme(themeMode = settings.themeMode) {
                    var showCustomSplash by rememberSaveable { mutableStateOf(true) }

                    Box(modifier = Modifier.fillMaxSize()) {
                        if (!showCustomSplash) {
                            MainAppShell(
                                viewModel = viewModel,
                                settings = settings,
                                history = history,
                                inspectState = inspectState
                            )
                        }

                        AnimatedVisibility(
                            visible = showCustomSplash,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            BrandedSplashScreen(
                                onSplashFinished = { showCustomSplash = false }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        clipboardMonitor.startForegroundMonitoring()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            clipboardMonitor.inspectCurrentClipboard()
        }
    }

    override fun onPause() {
        clipboardMonitor.stopForegroundMonitoring()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                viewModel.handleIncomingUrl(sharedText, preferOverlayBubble = true)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainAppShell(
    viewModel: MainViewModel,
    settings: com.abidsherani.videodownloader.data.repository.UserSettings,
    history: List<com.abidsherani.videodownloader.data.local.DownloadEntity>,
    inspectState: HomeInspectState
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showOnboardingSheet by remember { mutableStateOf(false) }

    LaunchedEffect(settings.onboardingCompleted) {
        if (!settings.onboardingCompleted) {
            showOnboardingSheet = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.app_name)) })
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_home)) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_history)) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_settings)) }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> HomeScreen(
                    inspectState = inspectState,
                    onInspectUrl = { url -> viewModel.handleIncomingUrl(url, preferOverlayBubble = false) },
                    onDismissSheet = { viewModel.dismissSheetOrError() },
                    onStartDownload = { meta, opt -> viewModel.startDownload(meta, opt) }
                )
                1 -> HistoryScreen(
                    items = history,
                    onPause = viewModel::pauseDownload,
                    onResume = viewModel::resumeDownload,
                    onCancel = viewModel::cancelDownload,
                    onDelete = viewModel::deleteHistoryItem
                )
                2 -> SettingsScreen(
                    settings = settings,
                    onLanguageChange = viewModel::setLanguage,
                    onThemeChange = viewModel::setThemeMode,
                    onClearCache = viewModel::clearCache
                )
            }
        }
    }

    if (showOnboardingSheet) {
        ModalBottomSheet(
            onDismissRequest = {
                showOnboardingSheet = false
                viewModel.completeOnboarding()
            }
        ) {
            PermissionOnboardingCard(
                onContinue = {
                    showOnboardingSheet = false
                    viewModel.completeOnboarding()
                }
            )
        }
    }
}

@Composable
private fun rememberLocalizedContext(languageCode: String): Context {
    val base = LocalContext.current
    return remember(base, languageCode) {
        val locale = Locale(languageCode)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        base.createConfigurationContext(config)
    }
}
