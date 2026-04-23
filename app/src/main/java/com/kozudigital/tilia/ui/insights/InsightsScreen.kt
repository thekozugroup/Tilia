package com.kozudigital.tilia.ui.insights

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kozudigital.tilia.ui.common.PaionDestination
import com.kozudigital.tilia.ui.common.PaionLoadingIndicator
import com.kozudigital.tilia.ui.common.PaionScaffold
import com.kozudigital.tilia.ui.common.PaionTopBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(
    onNavigate: (PaionDestination) -> Unit,
    onOpenInsight: (String) -> Unit,
    onOpenSettings: () -> Unit = {},
    viewModel: InsightsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()

    PaionScaffold(
        currentRoute = PaionDestination.Insights.route,
        onNavigate = onNavigate,
        topBar = {
            PaionTopBar(title = "Insights", onOpenSettings = onOpenSettings)
        },
        floatingActionButton = {
            // Lift clear of the floating pill navbar overlay rendered by
            // PaionNavHost. Without this padding the FAB's trailing edge
            // ("Generate insights" label) was clipped/obstructed behind the
            // selected Insights pill. 110.dp = pill height + 22.dp gap.
            ExtendedFloatingActionButton(
                onClick = viewModel::generate,
                shape = RoundedCornerShape(28.dp),
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier.padding(bottom = 110.dp),
            ) {
                if (state.generating) {
                    PaionLoadingIndicator(
                        size = 20.dp,
                        color = MaterialTheme.colorScheme.onSecondary,
                        trackColor = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.25f),
                        strokeWidth = 2.5.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Thinking…", fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(Icons.Rounded.AutoAwesome, null)
                    Spacer(Modifier.width(10.dp))
                    Text("Generate insights", fontWeight = FontWeight.SemiBold)
                }
            }
        },
    ) { pad ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "What your\ndata says.",
                        style = MaterialTheme.typography.displayLarge,
                        fontWeight = FontWeight.Black,
                        fontSize = 48.sp,
                        lineHeight = 50.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                }

                if (state.insights.isEmpty() && !state.generating) {
                    item { EmptyBlock() }
                }

                items(state.insights, key = { it.id }) { insight ->
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            if (value != SwipeToDismissBoxValue.Settled) {
                                viewModel.dismiss(insight.id)
                                true
                            } else false
                        }
                    )
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn(tween(400)) +
                            slideInVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy)) {
                                it / 3
                            },
                        exit = fadeOut(),
                    ) {
                        SwipeToDismissBox(
                            state = dismissState,
                            backgroundContent = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(28.dp))
                                ) {
                                    Text(
                                        text = "Dismiss",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .padding(end = 24.dp),
                                    )
                                }
                            },
                            content = {
                                InsightCard(
                                    insight = insight,
                                    onClick = { onOpenInsight(insight.id) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            },
                        )
                    }
                }

                item { Spacer(Modifier.height(120.dp)) }
            }
        }
    }
}

@Composable
private fun EmptyBlock() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            Text(
                text = "No insights yet.",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Tap generate to analyze your last 14 days.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

