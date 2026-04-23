package com.kozudigital.tilia.ui.dashboard

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kozudigital.tilia.data.health.HealthMetric
import com.kozudigital.tilia.domain.model.DashboardData
import com.kozudigital.tilia.domain.model.MetricSnapshot
import com.kozudigital.tilia.ui.common.PaionDestination
import com.kozudigital.tilia.ui.common.PaionScaffold
import com.kozudigital.tilia.ui.common.PaionTopBar
import com.kozudigital.tilia.ui.common.SkeletonCard
import com.kozudigital.tilia.ui.theme.FitbitPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onNavigate: (PaionDestination) -> Unit,
    onOpenSettings: () -> Unit = {},
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val syncing by viewModel.syncing.collectAsState()

    PaionScaffold(
        currentRoute = PaionDestination.Dashboard.route,
        onNavigate = onNavigate,
        topBar = {
            val lastSync = (state as? DashboardUiState.Ready)?.data?.lastSyncedEpochMs
            val status = when {
                syncing -> "Syncing…"
                lastSync != null -> "Synced " + relativeTime(lastSync)
                else -> "Not synced"
            }
            PaionTopBar(
                title = "Today",
                onOpenSettings = onOpenSettings,
                statusText = status,
            )
        },
    ) { pad ->
        PullToRefreshBox(
            isRefreshing = syncing,
            onRefresh = viewModel::sync,
            modifier = Modifier
                .fillMaxSize()
                .padding(pad),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(4.dp))
                Greeting()
                Spacer(Modifier.height(24.dp))

                when (val s = state) {
                    is DashboardUiState.Loading -> LoadingPlaceholders()
                    is DashboardUiState.Error -> ErrorBlock(s.message)
                    is DashboardUiState.Ready ->
                        if (s.data.cards.isEmpty()) EmptyState(onSync = viewModel::sync)
                        else DashboardContent(s.data, s.focusMetric)
                }
                Spacer(Modifier.height(120.dp))
            }
        }
    }
}

@Composable
private fun Greeting() {
    // Sync status intentionally removed — the top-bar pill is the single
    // source of truth for sync state (avoids duplicate messaging).
    Column {
        Text(
            text = greetingLabel(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            letterSpacing = 2.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "How you're\ntracking.",
            style = MaterialTheme.typography.displayLarge,
            fontWeight = FontWeight.Black,
            fontSize = 42.sp,
            lineHeight = 44.sp,
        )
    }
}

private fun greetingLabel(): String {
    val h = java.time.LocalTime.now().hour
    return when (h) {
        in 5..11 -> "GOOD MORNING"
        in 12..17 -> "GOOD AFTERNOON"
        in 18..22 -> "GOOD EVENING"
        else -> "LATE NIGHT"
    }
}

private fun relativeTime(ms: Long): String {
    val now = System.currentTimeMillis()
    val diff = (now - ms) / 1000L
    return when {
        diff < 60 -> "just now"
        diff < 3600 -> "${diff / 60}m ago"
        diff < 86400 -> "${diff / 3600}h ago"
        else -> "${diff / 86400}d ago"
    }
}

@Composable
private fun EmptyState(onSync: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
        ) {
            Text(
                text = "No data yet",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                fontSize = 26.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Tap the refresh button to pull the last year from Health Connect. First sync takes 10–30s depending on how much history you have.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipBadge("20 metrics")
                ChipBadge("365 days")
                ChipBadge("On-device")
            }
        }
    }
}

@Composable
private fun ChipBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun DashboardContent(data: DashboardData, focusMetric: HealthMetric) {
    val focusCard = data.cards.firstOrNull { it.metric == focusMetric }
    HeroCard(
        focusMetric = focusMetric,
        snapshot = focusCard,
        fallbackHero = data.hero,
    )
    Spacer(Modifier.height(24.dp))
    Text(
        text = "SIGNALS",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        letterSpacing = 2.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        data.cards.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                pair.forEach { snap ->
                    MetricCard(
                        snapshot = snap,
                        modifier = Modifier
                            .weight(1f)
                            .height(MetricCardUniformHeight),
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * Hero tile — Fitbit-style. Shows whichever [focusMetric] the user picked in
 * Settings. Falls back to the repository-supplied [fallbackHero] when that
 * metric hasn't been synced yet so the card never reads blank after the user
 * switches focus.
 *
 * Layout: a single rounded card whose corners ARE respected even by the
 * gradient behind it. The old version stacked `.drawWithCache` on top of the
 * modifier chain, which drew the gradient as an unclipped rect and let it
 * bleed past the 36dp radius. Fix: clip BEFORE drawing the background.
 */
@Composable
private fun HeroCard(
    focusMetric: HealthMetric,
    snapshot: MetricSnapshot?,
    fallbackHero: com.kozudigital.tilia.domain.model.HeroMetric,
) {
    val accent = FitbitPalette.accentFor(focusMetric)
    val goal = FitbitPalette.defaultGoal(focusMetric)
    val current = snapshot?.currentValue
    val progressRaw = when {
        current == null || goal == null || goal <= 0.0 -> 0f
        else -> (current / goal).toFloat().coerceIn(0f, 1f)
    }
    val progress by animateFloatAsState(
        targetValue = progressRaw,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "hero-progress",
    )

    val label = FitbitPalette.friendlyLabel(focusMetric)
    val valueText = snapshot?.formatted
        ?: fallbackHero.valueText.takeIf { it != "—" }
        ?: "—"
    val unit = FitbitPalette.unitSuffix(focusMetric)
    val subtitle = snapshot?.vsAverage?.let { pct ->
        val sign = if (pct >= 0) "+" else ""
        "$sign${(pct * 100).toInt()}% vs 28d avg"
    } ?: if (valueText == "—") "Sync to see your $label" else "Latest reading"

    // No gradient — Fitbit cards are flat solids. The accent shows through the
    // ring / label / dot instead so the card reads clean against the page.
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 2.sp,
                        color = accent,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = valueText,
                            style = MaterialTheme.typography.displayLarge,
                            fontWeight = FontWeight.Black,
                            fontSize = 56.sp,
                            lineHeight = 58.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (unit.isNotEmpty() && valueText != "—") {
                            Spacer(Modifier.size(6.dp))
                            Text(
                                text = unit,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 10.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (goal != null) {
                    ProgressRing(
                        progress = progress,
                        color = accent,
                        modifier = Modifier.size(76.dp),
                    )
                } else {
                    // Goal-less metric (HR, BP, SpO₂) — render a quiet accent dot
                    // instead of an empty ring so the card still feels balanced.
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(accent),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgressRing(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val track = color.copy(alpha = 0.18f)
    val pct = (progress * 100).toInt()
    Box(
        modifier = modifier.semantics {
            contentDescription = "Progress: $pct percent of daily goal"
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 9f)
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke,
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                style = stroke,
            )
        }
        Text(
            text = "$pct%",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Black,
            fontSize = 16.sp,
            color = color,
        )
    }
}

@Composable
private fun LoadingPlaceholders() {
    SkeletonCard(height = 200.dp)
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SkeletonCard(modifier = Modifier.weight(1f))
        SkeletonCard(modifier = Modifier.weight(1f))
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SkeletonCard(modifier = Modifier.weight(1f))
        SkeletonCard(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ErrorBlock(message: String) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                text = "Couldn't load today",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
