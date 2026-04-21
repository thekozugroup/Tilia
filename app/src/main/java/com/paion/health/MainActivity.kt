package com.paion.health

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.compose.rememberNavController
import com.paion.health.data.health.PermissionUtils
import com.paion.health.ui.PaionNavHost
import com.paion.health.ui.theme.PaionTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(0, 0),
            navigationBarStyle = SystemBarStyle.auto(0, 0)
        )
        super.onCreate(savedInstanceState)
        setContent { PaionRoot() }
    }
}

@Composable
private fun PaionRoot() {
    PaionTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            val navController = rememberNavController()
            // Wire the Health Connect permission launcher once at the root so every
            // screen can kick off the same flow without threading it manually.
            val permissionContract = remember { PermissionUtils.requestPermissionsContract() }
            val permissionLauncher = rememberLauncherForActivityResult(
                contract = permissionContract,
            ) { /* granted set — observed by HealthConnectManager on next sync */ }

            PaionNavHost(
                navController = navController,
                onRequestHealthPermission = {
                    permissionLauncher.launch(PermissionUtils.ALL_READ_PERMISSIONS)
                },
                onRevokeHealthPermission = { /* Health Connect revoke is system-managed */ },
            )
        }
    }
}
