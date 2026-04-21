package com.paion.health.ui.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.paion.health.domain.model.DashboardData
import com.paion.health.domain.model.HeroAccent
import com.paion.health.domain.model.HeroMetric
import com.paion.health.ui.common.PaionDestination
import com.paion.health.ui.common.PaionLoadingIndicator
import com.paion.health.ui.common.PaionScaffold
import com.paion.health.ui.common.SkeletonCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onNavigate: (PaionDestination) -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val syncing by viewModel.syncing.collectAsState()

    PaionScaffold(
        currentRoute = PaionDestination.Dashboard.route,
        onNavigate = onNavigate,
        floatingActionButton = {
            SyncFab(syncing = syncing, onClick = viewModel::sync)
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
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(12.dp))
                Greeting()
                Spacer(Modifier.height(20.dp))

                when (val s = state) {
                    is DashboardUiState.Loading -> LoadingPlaceholders()
                    is DashboardUiState.Error -> ErrorBlock(s.message)
                    is DashboardUiState.Ready -> DashboardContent(s.data)
                }
                Spacer(Modifier.height(120.dp))
            }
        }
    }
}

@Composable
private fun Greeting() {
    Column {
        Text(
            text = "Today",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 2.sp,
        )
        Text(
            text = "How you're\ntracking.",
            style = MaterialTheme.typography.displayLarge,
            fontWeight = FontWeight.Black,
            fontSize = 44.sp,
            lineHeight = 46.sp,
        )
    }
}

@Composable
private fun DashboardContent(data: DashboardData) {
    HeroCard(hero = data.hero)
    Spacer(Modifier.height(16.dp))
    Text(
        text = "Signals",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(vertical = 8.dp),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        data.cards.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                pair.forEach { snap ->
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn(animationSpec = tween(350)) +
                            slideInVertically(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                                initialOffsetY = { it / 4 },
                            ),
                        exit = fadeOut(),
                        modifier = Modifier.weight(1f),
                    ) {
                        MetricCard(snapshot = snap)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HeroCard(hero: HeroMetric) {
    val accent = when (hero.accent) {
        HeroAccent.Primary -> MaterialTheme.colorScheme.primary
        HeroAccent.Secondary -> MaterialTheme.colorScheme.secondary
        HeroAccent.Tertiary -> MaterialTheme.colorScheme.tertiary
    }
    val progress by animateFloatAsState(
        targetValue = hero.progress.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "hero-progress",
    )

    Surface(
        shape = RoundedCornerShape(36.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier
            .fillMaxWidth()
            .drawWithCache {
                val brush = Brush.linearGradient(
                    listOf(
                        accent.copy(alpha = 0.22f),
                        accent.copy(alpha = 0.04f),
                    )
                )
                onDrawBehind { drawRect(brush) }
            },
    ) {
        Row(
            modifier = Modifier.padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = hero.label.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 2.sp,
                    color = accent,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = hero.valueText,
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Black,
                    fontSize = 72.sp,
                    lineHeight = 74.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = hero.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ProgressRing(
                progress = progress,
                color = accent,
                modifier = Modifier.size(96.dp),
            )
        }
    }
}

@Composable
private fun ProgressRing(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val track = MaterialTheme.colorScheme.surfaceContainerLow
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 10f)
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
            text = "${(progress * 100).toInt()}",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black,
            color = color,
        )
    }
}

@Composable
private fun SyncFab(syncing: Boolean, onClick: () -> Unit) {
    FloatingActionButton(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    ) {
        if (syncing) {
            PaionLoadingIndicator(
                size = 26.dp,
                color = MaterialTheme.colorScheme.onPrimary,
                trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.25f),
                strokeWidth = 3.dp,
            )
        } else {
            Icon(Icons.Rounded.Refresh, contentDescription = "Sync")
        }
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
