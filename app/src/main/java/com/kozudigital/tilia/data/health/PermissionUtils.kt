package com.kozudigital.tilia.data.health

import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission

/**
 * Builds the full permission set for all supported metrics and wraps the
 * Health Connect permission ActivityResultContract.
 */
object PermissionUtils {

    /** Complete set of Health Connect READ permissions for every supported metric. */
    val ALL_READ_PERMISSIONS: Set<String> =
        HealthMetric.distinctRecordClasses()
            .map { HealthPermission.getReadPermission(it) }
            .toSet()

    /**
     * Returns the ActivityResultContract used to request Health Connect permissions.
     * Consumers wire this into `registerForActivityResult`.
     */
    fun requestPermissionsContract(): ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()

    /** True when every requested permission has been granted. */
    fun hasAll(granted: Set<String>): Boolean =
        granted.containsAll(ALL_READ_PERMISSIONS)

    /** Diff for UI — what is still missing. */
    fun missing(granted: Set<String>): Set<String> =
        ALL_READ_PERMISSIONS - granted
}
