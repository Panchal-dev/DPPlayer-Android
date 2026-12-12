package org.dpplayer.android

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import org.dpplayer.android.core.data.logging.AppErrorLogger
import org.dpplayer.android.core.data.settings.SettingsRepository
import org.dpplayer.android.core.designsystem.DPPlayerTheme
import org.dpplayer.android.core.model.AppThemeMode
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.core.model.YouTubeStreamOption
import org.dpplayer.android.core.model.YouTubeVideoInfo
import org.dpplayer.android.feature.library.LibraryNavigator
import org.dpplayer.android.feature.library.LibraryViewModel
import org.dpplayer.android.feature.library.screens.FolderDetailScreen
import org.dpplayer.android.feature.library.screens.HomeLibraryScreen
import org.dpplayer.android.feature.library.screens.RecycleBinScreen
import org.dpplayer.android.feature.playlists.PlaylistsViewModel
import org.dpplayer.android.feature.playlists.screens.PlaylistsScreen
import org.dpplayer.android.feature.settings.PrivacyVaultViewModel
import org.dpplayer.android.feature.settings.SettingsNavigator
import org.dpplayer.android.feature.settings.SettingsSearchIndex
import org.dpplayer.android.feature.settings.SettingsViewModel
import org.dpplayer.android.feature.settings.screens.PrivacyVaultScreen
import org.dpplayer.android.feature.settings.screens.SettingsScreen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.compose.koinViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class MainChromeState(
    val themeMode: AppThemeMode = AppThemeMode.AMOLED_BLACK,
    val accentColorHex: String = "#FF9850",
    val privacyHideFromRecents: Boolean = true,
    val permissionsOnboardingDone: Boolean = false,
)

class MainActivity : AppCompatActivity() {

    private val settingsRepo: SettingsRepository by inject()

    private val hasPermissionState = mutableStateOf(false)
    private val hasNotifPermissionState = mutableStateOf(true)
    private val hasAllFilesState = mutableStateOf(false)
    private val onboardingDismissedSession = mutableStateOf(false)
    private var permissionDenials = 0
    private var pendingConsentCallback: (() -> Unit)? = null
    private var pendingExportJson: String? = null
    private var pendingExportLogs: String? = null
    private var pendingImportCallback: ((String) -> Unit)? = null
    private val pendingSettingsSection = mutableStateOf<String?>(null)

    private val mediaPermissions: Array<String>
        get() = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPermissionStates()
        if (!hasPermissionState.value) permissionDenials++
    }

    private val consentLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            pendingConsentCallback?.invoke()
        }
        pendingConsentCallback = null
    }

    private val exportSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val payload = pendingExportJson
        pendingExportJson = null
        if (uri != null && payload != null) {
            runCatching {
                contentResolver.openOutputStream(uri)?.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                Toast.makeText(this, "Settings backup saved", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(this, "Could not save backup file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val exportLogsLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val payload = pendingExportLogs
        pendingExportLogs = null
        if (uri != null && payload != null) {
            runCatching {
                contentResolver.openOutputStream(uri)?.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                Toast.makeText(this, "Error & crash logs exported", Toast.LENGTH_SHORT).show()
            }.onFailure {
                AppErrorLogger.logError("MainActivity", "Failed exporting error logs", it)
                Toast.makeText(this, "Could not save log file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val importSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val cb = pendingImportCallback
        pendingImportCallback = null
        if (uri != null && cb != null) {
            runCatching {
                val content = contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) }
                if (!content.isNullOrBlank()) cb(content)
            }.onFailure {
                Toast.makeText(this, "Could not read backup file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        refreshPermissionStates()
        handleIncomingNavIntent(intent)

        val showIntro = savedInstanceState == null && !intent.hasExtra(EXTRA_SETTINGS_SECTION) &&
            !introShown
        if (showIntro) introShown = true
        setContent {
            // Isolate root recompositions to theme/onboarding fields ONLY (changing sliders/settings never recomposes NavHost!)
            val chromeFlow = remember(settingsRepo) {
                settingsRepo.settingsFlow
                    .map { s ->
                        MainChromeState(
                            themeMode = s.themeMode,
                            accentColorHex = s.accentColorHex,
                            privacyHideFromRecents = s.privacyHideFromRecents,
                            permissionsOnboardingDone = s.permissionsOnboardingDone,
                        )
                    }
                    .distinctUntilChanged()
            }
            val settingsLoaded by settingsRepo.isLoaded.collectAsStateWithLifecycle()
            val chrome by chromeFlow.collectAsStateWithLifecycle(initialValue = MainChromeState())
            val hasPerm by hasPermissionState
            val hasNotifPerm by hasNotifPermissionState
            val hasAllFiles by hasAllFilesState
            val dismissedSession by onboardingDismissedSession
            val deepLinkSection by pendingSettingsSection

            DPPlayerTheme(
                themeMode = chrome.themeMode,
                accentColorHex = chrome.accentColorHex,
            ) {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route

                LaunchedEffect(currentRoute, chrome.privacyHideFromRecents) {
                    if (currentRoute == ROUTE_PRIVACY && chrome.privacyHideFromRecents) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }

                // Settings from the player are usable even without library permission.
                val openingSettings = deepLinkSection != null || currentRoute == "settings/{section}"
                LaunchedEffect(deepLinkSection) {
                    val sec = deepLinkSection ?: return@LaunchedEffect
                    navController.navigate("settings/$sec") { launchSingleTop = true }
                    pendingSettingsSection.value = null
                }

                val libraryViewModel: LibraryViewModel = koinViewModel()

                val libraryNavigator = remember(navController) {
                    object : LibraryNavigator {
                        override fun onPlayLocalQueue(items: List<MediaItemModel>, startIndex: Int, folderId: String?, explicitResume: Boolean) {
                            launchPlayer(PendingPlaybackRequest.LocalQueue(items, startIndex, folderId, explicitResume))
                        }

                        override fun onPlayDirectUrl(url: String, title: String, isAudio: Boolean) {
                            val isNet = url.startsWith("http://", true) || url.startsWith("https://", true) || url.startsWith("rtsp://", true)
                            launchPlayer(PendingPlaybackRequest.DirectStream(Uri.parse(url), title, isAudio, isNet))
                        }

                        override fun onPlayYouTube(info: YouTubeVideoInfo, option: YouTubeStreamOption) {
                            launchPlayer(PendingPlaybackRequest.YouTubeStream(info, option))
                        }

                        override fun onOpenFolder(folderId: String) {
                            navController.navigate("folder/${Uri.encode(folderId)}")
                        }

                        override fun onOpenSettings() {
                            navController.navigate("settings/${SettingsSearchIndex.SEC_ROOT}")
                        }

                        override fun onOpenRecycleBin() {
                            navController.navigate(ROUTE_RECYCLE_BIN)
                        }

                        override fun onOpenPlaylists(openFavourites: Boolean) {
                            navController.navigate("playlists/$openFavourites")
                        }

                        override fun onOpenPrivacyVault() {
                            navController.navigate(ROUTE_PRIVACY)
                        }

                        override fun onShareItems(items: List<MediaItemModel>) {
                            shareMediaItems(items)
                        }

                        override fun onPlayExternalChooser(item: MediaItemModel) {
                            runCatching {
                                val viewIntent = Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(Uri.parse(item.uri), item.mimeType.ifBlank { if (item.isAudio) "audio/*" else "video/*" })
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                startActivity(Intent.createChooser(viewIntent, "Play using"))
                            }.onFailure {
                                Toast.makeText(this@MainActivity, "No external app available", Toast.LENGTH_SHORT).show()
                            }
                        }

                        override fun onRequestMediaStoreConsent(intentSender: IntentSender, onApproved: () -> Unit) {
                            pendingConsentCallback = onApproved
                            runCatching { consentLauncher.launch(IntentSenderRequest.Builder(intentSender).build()) }
                                .onFailure { AppErrorLogger.logError("MainActivity", "consentLauncher failed", it) }
                        }
                    }
                }

                val settingsNavigator = remember(navController) {
                    object : SettingsNavigator {
                        override fun onOpenPlaylists(openFavourites: Boolean) {
                            navController.navigate("playlists/$openFavourites")
                        }

                        override fun onOpenPrivacyVault() {
                            navController.navigate(ROUTE_PRIVACY)
                        }

                        override fun onOpenRecycleBin() {
                            navController.navigate(ROUTE_RECYCLE_BIN)
                        }

                        override fun onOpenSystemNotificationSettings() {
                            runCatching {
                                startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                                )
                            }
                        }

                        override fun onExportSettingsJson(jsonContent: String) {
                            pendingExportJson = jsonContent
                            exportSettingsLauncher.launch("dp_player_v3_settings.json")
                        }

                        override fun onRequestImportSettingsJson(onLoaded: (String) -> Unit) {
                            pendingImportCallback = onLoaded
                            importSettingsLauncher.launch(arrayOf("application/json", "*/*"))
                        }

                        override fun onPlayPrivateItems(items: List<MediaItemModel>, startIndex: Int) {
                            launchPlayer(PendingPlaybackRequest.LocalQueue(items, startIndex, folderId = null))
                        }

                        override fun onExportErrorLogs(reportText: String) {
                            pendingExportLogs = reportText
                            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                            exportLogsLauncher.launch("dp_player_error_logs_$stamp.txt")
                        }

                        override fun onOpenAllFilesAccessSettings() {
                            openAllFilesAccessSettings()
                        }

                        override fun hasAllFilesAccess(): Boolean =
                            Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()
                    }
                }

                val allPermsReady = hasPerm && hasNotifPerm && hasAllFiles
                LaunchedEffect(settingsLoaded, allPermsReady) {
                    if (settingsLoaded && allPermsReady && !chrome.permissionsOnboardingDone) {
                        settingsRepo.update { it.copy(permissionsOnboardingDone = true) }
                    }
                }
                val showOnboarding = settingsLoaded && !openingSettings && (!hasPerm || (!chrome.permissionsOnboardingDone && !dismissedSession && !allPermsReady))
                if (showOnboarding) {
                    FirstLaunchPermissionsScreen(
                        hasMediaAccess = hasPerm,
                        hasNotificationAccess = hasNotifPerm,
                        hasAllFilesAccess = hasAllFiles,
                        onRequestMediaAndNotifications = ::requestOrOpenAppSettings,
                        onRequestAllFilesAccess = ::openAllFilesAccessSettings,
                        onContinue = {
                            onboardingDismissedSession.value = true
                            lifecycleScope.launch {
                                settingsRepo.update { it.copy(permissionsOnboardingDone = true) }
                            }
                        },
                    )
                } else {
                    NavHost(navController = navController, startDestination = ROUTE_HOME) {
                        composable(ROUTE_HOME) {
                            HomeLibraryScreen(
                                viewModel = libraryViewModel,
                                navigator = libraryNavigator,
                                hasStoragePermission = hasPerm,
                                onRequestPermission = ::requestOrOpenAppSettings,
                            )
                        }

                        composable(
                            route = "folder/{folderId}",
                            arguments = listOf(navArgument("folderId") { type = NavType.StringType }),
                        ) { entry ->
                            val folderId = Uri.decode(entry.arguments?.getString("folderId").orEmpty())
                            FolderDetailScreen(
                                folderId = folderId,
                                viewModel = libraryViewModel,
                                navigator = libraryNavigator,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(ROUTE_RECYCLE_BIN) {
                            RecycleBinScreen(
                                viewModel = libraryViewModel,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = "settings/{section}",
                            arguments = listOf(navArgument("section") { type = NavType.StringType }),
                        ) { entry ->
                            val sec = entry.arguments?.getString("section") ?: SettingsSearchIndex.SEC_ROOT
                            val settingsVm: SettingsViewModel = koinViewModel()
                            SettingsScreen(
                                initialSection = sec,
                                viewModel = settingsVm,
                                navigator = settingsNavigator,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(ROUTE_PRIVACY) {
                            val vaultVm: PrivacyVaultViewModel = koinViewModel()
                            PrivacyVaultScreen(
                                viewModel = vaultVm,
                                onPlayItems = { items, idx ->
                                    launchPlayer(PendingPlaybackRequest.LocalQueue(items, idx, folderId = null))
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(
                            route = "playlists/{openFav}",
                            arguments = listOf(navArgument("openFav") { type = NavType.BoolType }),
                        ) { entry ->
                            val openFav = entry.arguments?.getBoolean("openFav") ?: false
                            val plVm: PlaylistsViewModel = koinViewModel()
                            PlaylistsScreen(
                                openFavouritesInitially = openFav,
                                viewModel = plVm,
                                onPlayQueue = { items, idx ->
                                    launchPlayer(PendingPlaybackRequest.LocalQueue(items, idx, folderId = null))
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
                if (showIntro && !openingSettings) {
                    LaunchIntro(libraryViewModel, settingsLoaded, hasPerm && !showOnboarding)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingNavIntent(intent)
    }

    // Keep a bound, idle session while browsing so the first tap can start preparing
    // immediately. The player activity holds its own connection during playback.
    private var libraryController: com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.MediaController>? = null
    private val warmSession = Runnable {
        if (libraryController == null && hasPermissionState.value && !isFinishing) {
            val token = androidx.media3.session.SessionToken(this, android.content.ComponentName(
                this, org.dpplayer.android.core.media.PlaybackService::class.java))
            libraryController = androidx.media3.session.MediaController.Builder(this, token).buildAsync()
        }
    }

    override fun onStop() {
        window.decorView.removeCallbacks(warmSession)
        libraryController?.let { androidx.media3.session.MediaController.releaseFuture(it) }
        libraryController = null
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStates()
        window.decorView.postOnAnimation(warmSession)
    }

    override fun onPause() {
        super.onPause()
        settingsRepo.flushPendingAsync()
    }

    private fun refreshPermissionStates() {
        hasPermissionState.value = checkMediaPermission()
        hasNotifPermissionState.value = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        hasAllFilesState.value = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()
    }

    private fun handleIncomingNavIntent(i: Intent?) {
        val section = i?.getStringExtra(EXTRA_SETTINGS_SECTION)
        if (!section.isNullOrBlank()) {
            pendingSettingsSection.value = section
        }
    }

    private fun launchPlayer(request: PendingPlaybackRequest) {
        PlaybackLaunchStore.put(request)
        startActivity(Intent(this, PlayerHostActivity::class.java))
    }

    private fun checkMediaPermission(): Boolean {
        fun granted(perm: String) = ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT >= 33) {
            if (granted(Manifest.permission.READ_MEDIA_VIDEO) || granted(Manifest.permission.READ_MEDIA_AUDIO)) return true
            return Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        }
        return granted(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun openAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:$packageName"),
                    )
                )
            }.onFailure {
                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            }
        } else {
            Toast.makeText(this, "Already granted on this Android version", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestOrOpenAppSettings() {
        if (permissionDenials >= 2) {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            )
        } else {
            permissionLauncher.launch(mediaPermissions)
        }
    }

    private fun shareMediaItems(items: List<MediaItemModel>) {
        if (items.isEmpty()) return
        runCatching {
            val intent = if (items.size == 1) {
                val item = items.first()
                Intent(Intent.ACTION_SEND)
                    .setType(if (item.isAudio) "audio/*" else "video/*")
                    .putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri))
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE)
                    .setType("*/*")
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(items.map { Uri.parse(it.uri) }))
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, "Share"))
        }.onFailure {
            Toast.makeText(this, "Could not share selected item(s)", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private var introShown = false
        const val ROUTE_HOME = "home"
        const val ROUTE_RECYCLE_BIN = "recycle_bin"
        const val ROUTE_PRIVACY = "privacy"
        const val EXTRA_SETTINGS_SECTION = "extra_settings_section"
    }
}
