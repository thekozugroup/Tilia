package com.kozudigital.tilia.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kozudigital.tilia.data.health.HealthMetric
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Non-sensitive UI preferences — haptic intensity, user-selected focus metric,
 * and anything else the dashboard/settings screens need persisted across
 * launches. Kept in its own DataStore (separate from the AI config store) so
 * schema evolution here can't corrupt or invalidate the encrypted API-key
 * adjacent prefs.
 */
@Singleton
class UserPrefsRepository @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val dataStore: DataStore<Preferences> = context.userPrefsDataStore

    /** 0..100. 0 = off. Default 35 (matches the Subzero reference implementation). */
    val hapticsIntensity: Flow<Int> = dataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { (it[Keys.HAPTICS_INTENSITY] ?: DEFAULT_HAPTICS).coerceIn(0, 100) }

    /** User-selected hero metric for the dashboard. Default STEPS. */
    val focusMetric: Flow<HealthMetric> = dataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs ->
            val raw = prefs[Keys.FOCUS_METRIC] ?: HealthMetric.STEPS.name
            runCatching { HealthMetric.valueOf(raw) }.getOrDefault(HealthMetric.STEPS)
        }

    suspend fun setHapticsIntensity(value: Int) {
        dataStore.edit { it[Keys.HAPTICS_INTENSITY] = value.coerceIn(0, 100) }
    }

    suspend fun setFocusMetric(metric: HealthMetric) {
        dataStore.edit { it[Keys.FOCUS_METRIC] = metric.name }
    }

    private object Keys {
        val HAPTICS_INTENSITY = intPreferencesKey("haptics_intensity")
        val FOCUS_METRIC = stringPreferencesKey("focus_metric")
    }

    companion object {
        const val DEFAULT_HAPTICS = 35
    }
}

/**
 * DataStore delegate. Kept at package level so the Hilt-injected repository is
 * the only touch-point for the rest of the codebase.
 */
private val Context.userPrefsDataStore: DataStore<Preferences>
        by preferencesDataStore(name = "user_prefs")
