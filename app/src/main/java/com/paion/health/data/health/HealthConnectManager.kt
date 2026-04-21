package com.paion.health.data.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thin wrapper over [HealthConnectClient]. Handles availability, permissions,
 * and parallelized range-reads across metrics.
 */
@Singleton
class HealthConnectManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val providerPackageName = "com.google.android.apps.healthdata"

    sealed class Availability {
        object Installed : Availability()
        object NotInstalled : Availability()
        object ProviderUpdateRequired : Availability()
    }

    fun isAvailable(): Availability = when (HealthConnectClient.getSdkStatus(context, providerPackageName)) {
        HealthConnectClient.SDK_AVAILABLE -> Availability.Installed
        HealthConnectClient.SDK_UNAVAILABLE -> Availability.NotInstalled
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Availability.ProviderUpdateRequired
        else -> Availability.NotInstalled
    }

    fun playStoreRedirectIntent(): Intent = Intent(Intent.ACTION_VIEW).apply {
        setPackage("com.android.vending")
        data = Uri.parse("market://details?id=$providerPackageName&url=healthconnect%3A%2F%2Fonboarding")
        putExtra("overlay", true)
        putExtra("callerId", context.packageName)
    }

    fun client(): HealthConnectClient? = runCatching {
        HealthConnectClient.getOrCreate(context)
    }.getOrNull()

    suspend fun hasAllPermissions(): Boolean {
        val c = client() ?: return false
        val granted = c.permissionController.getGrantedPermissions()
        return PermissionUtils.hasAll(granted)
    }

    fun requestPermissionsContract() = PermissionUtils.requestPermissionsContract()

    /**
     * Reads the last 365 days of range stats for every requested metric in parallel.
     * Metrics whose reads fail are returned as empty lists (fail-open — UI handles gaps).
     */
    suspend fun readRangeStats(
        metrics: List<HealthMetric> = HealthMetric.all(),
        end: Instant = Instant.now(),
        start: Instant = end.minus(365, ChronoUnit.DAYS),
    ): Map<HealthMetric, List<TimeSeriesPoint>> = coroutineScope {
        val c = client() ?: return@coroutineScope emptyMap()
        val readers = HealthReaders(c)
        metrics.map { metric ->
            metric to async {
                runCatching { readers.read(metric, start, end) }.getOrDefault(emptyList())
            }
        }.associate { (m, d) -> m to d.await() }
    }
}
