package app.stickerhub

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.rememberNavController
import app.stickerhub.data.settings.AppSettings
import app.stickerhub.ui.navigation.AppNavGraph
import app.stickerhub.ui.navigation.Routes
import app.stickerhub.ui.theme.StickerHubTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private var rootPermissionValid by mutableStateOf<Boolean?>(null)
    private var launchedStartupScan = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Sync continues to work even if notification permission is declined
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as StickerHubApp).container
        requestNotificationPermissionIfNeeded()

        setContent {
            val settings by container.settingsStore.settingsFlow.collectAsStateWithLifecycle(
                initialValue = AppSettings()
            )
            StickerHubTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor
            ) {
                val isValid = rootPermissionValid
                if (isValid == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    )
                } else {
                    val navController = rememberNavController()
                    val initialStartDest = androidx.compose.runtime.remember {
                        if (isValid) Routes.BROWSE_PATTERN else Routes.SETUP
                    }

                    // If permission is revoked while app is in background, return to Setup gracefully
                    LaunchedEffect(isValid) {
                        if (!isValid && navController.currentDestination?.route != Routes.SETUP) {
                            navController.navigate(Routes.SETUP) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    }

                    AppNavGraph(
                        container = container,
                        startDestination = initialStartDest,
                        navController = navController
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val container = (application as StickerHubApp).container
        lifecycleScope.launch {
            val valid = container.rootFolderStore.isCurrentRootValid()
            rootPermissionValid = valid
            if (valid && !launchedStartupScan) {
                launchedStartupScan = true
                // Background refresh on app startup; UI displays cached Room index immediately
                container.stickerRepository.rescan(isRootFolderChange = false)
                // If enabled in Settings, automatically sync subscribed repositories on app launch
                val settings = container.settingsStore.settingsFlow.first()
                if (settings.syncOnLaunch) {
                    container.syncScheduler.syncAll()
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
