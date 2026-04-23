package com.kozudigital.tilia

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.compose.rememberNavController
import com.kozudigital.tilia.ai.AiConfigRepository
import com.kozudigital.tilia.data.health.PermissionUtils
import com.kozudigital.tilia.ui.PaionNavHost
import com.kozudigital.tilia.ui.PaionRoutes
import com.kozudigital.tilia.ui.theme.PaionTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var aiConfigRepository: AiConfigRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        // Hold splash until we know whether onboarding has been completed, so
        // returning users don't see a single frame of the onboarding flow.
        val splash = installSplashScreen()
        var keepSplash = true
        splash.setKeepOnScreenCondition { keepSplash }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(0, 0),
            navigationBarStyle = SystemBarStyle.auto(0, 0)
        )
        super.onCreate(savedInstanceState)
        setContent {
            PaionRoot(
                aiConfigRepository = aiConfigRepository,
                onStartDestinationResolved = { keepSplash = false },
            )
        }
    }
}

@Composable
private fun PaionRoot(
    aiConfigRepository: AiConfigRepository,
    onStartDestinationResolved: () -> Unit,
) {
    PaionTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            // produceState resolves the persisted "onboarded" flag asynchronously.
            // While null, we render nothing and the splash screen stays up — so
            // returning users go straight to the dashboard without a flash of
            // the onboarding flow.
            val onboarded: Boolean? by produceState<Boolean?>(initialValue = null) {
                value = aiConfigRepository.isOnboarded()
                onStartDestinationResolved()
            }

            val resolved = onboarded
            if (resolved == null) {
                Box(modifier = Modifier.fillMaxSize())
                return@Surface
            }

            val navController = rememberNavController()
            // Wire the Health Connect permission launcher once at the root so every
            // screen can kick off the same flow without threading it manually.
            val permissionContract = remember { PermissionUtils.requestPermissionsContract() }
            val permissionLauncher = rememberLauncherForActivityResult(
                contract = permissionContract,
            ) { /* granted set — observed by HealthConnectManager on next sync */ }

            val startDestination = if (resolved) PaionRoutes.DASHBOARD else PaionRoutes.ONBOARDING

            PaionNavHost(
                navController = navController,
                startDestination = startDestination,
                onRequestHealthPermission = {
                    permissionLauncher.launch(PermissionUtils.ALL_READ_PERMISSIONS)
                },
                onRevokeHealthPermission = { /* Health Connect revoke is system-managed */ },
            )
        }
    }
}
