package com.kozudigital.tilia.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

/**
 * Bottom navigation destinations. Settings is intentionally NOT a tab — it
 * lives as a gear button in the Fitbit-style top bar ([PaionTopBar]).
 */
enum class PaionDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    Dashboard("dashboard", "Today", Icons.Rounded.ShowChart),
    Trends("trends", "Trends", Icons.Rounded.QueryStats),
    Insights("insights", "Insights", Icons.Rounded.AutoAwesome),
    Settings("settings", "Settings", Icons.Rounded.ShowChart), // destination route only (not in nav)
}

/** Three bar-visible destinations (Dashboard / Trends / Insights). */
private val BOTTOM_BAR_DESTINATIONS: List<PaionDestination> = listOf(
    PaionDestination.Dashboard,
    PaionDestination.Trends,
    PaionDestination.Insights,
)

@Composable
fun PaionScaffold(
    currentRoute: String?,
    onNavigate: (PaionDestination) -> Unit,
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable (PaddingValues) -> Unit,
) {
    // The bottom nav bar is rendered ONCE at [PaionNavHost] level, outside
    // the NavHost's animated content, so it stays still while destinations
    // slide underneath it. This scaffold therefore only owns the top bar
    // and content — each screen still reserves a tall trailing Spacer
    // (~120.dp) so its last item isn't permanently hidden under the pill.
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = topBar,
        floatingActionButton = floatingActionButton,
        content = content,
    )
}

/**
 * Public entry point used by [PaionNavHost] to render the floating pill
 * nav bar ABOVE the navigating content. Only visible on the three main
 * tabs — hidden on Onboarding / Settings / InsightDetail.
 */
@Composable
fun PaionBottomBarOverlay(
    currentRoute: String?,
    onNavigate: (PaionDestination) -> Unit,
) {
    val showBottomBar = BOTTOM_BAR_DESTINATIONS.any { currentRoute?.startsWith(it.route) == true }
    if (showBottomBar) {
        PaionBottomBar(currentRoute = currentRoute, onNavigate = onNavigate)
    }
}

/**
 * Floating pill-shaped bottom navigation — a 1:1 port of the Subzero tab bar.
 * Centered, rounded-30dp [Surface] with animated per-tab pill that expands to
 * reveal the label when selected.
 *
 * Also fires a short one-shot haptic on tab change, with intensity read from
 * [HapticsViewModel]. Setting the slider in Settings to 0 silences it.
 */
@Composable
private fun PaionBottomBar(
    currentRoute: String?,
    onNavigate: (PaionDestination) -> Unit,
    hapticsVm: HapticsViewModel = hiltViewModel(),
) {
    val systemBarsInsets = WindowInsets.systemBars.asPaddingValues()
    val cutoutInsets = WindowInsets.displayCutout.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    val context = LocalContext.current
    val hapticsIntensity by hapticsVm.intensity.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = cutoutInsets.calculateStartPadding(layoutDirection),
                end = cutoutInsets.calculateEndPadding(layoutDirection),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.padding(
                top = 10.dp,
                // Extra +22.dp on top of system bars so the pill clearly
                // clears the gesture-nav home indicator. Previously the
                // Insights pill sat flush against the indicator and read
                // as obstructed when selected.
                bottom = systemBarsInsets.calculateBottomPadding() + 22.dp,
            ),
        ) {
            Row(
                // animateContentSize forces the outer Surface to grow/shrink
                // in lock-step with the selected pill's label animation.
                // Without it, the selected pill's primary-coloured background
                // painted outside the Surface clip for a frame (the "ights"
                // overflow seen previously).
                modifier = Modifier
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .animateContentSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BOTTOM_BAR_DESTINATIONS.forEach { dest ->
                    val selected = currentRoute?.startsWith(dest.route) == true
                    NavPill(
                        destination = dest,
                        selected = selected,
                        onClick = {
                            if (!selected) {
                                triggerTabSwitchHaptic(context, hapticsIntensity)
                                onNavigate(dest)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun NavPill(
    destination: PaionDestination,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "tabContainerColor",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "tabContentColor",
    )

    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(containerColor)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = destination.icon,
                contentDescription = destination.label,
                tint = contentColor,
            )
            // Conditional render (not AnimatedVisibility) — the animated
            // enter/exit was causing the label to briefly measure at a size
            // the parent Surface hadn't accepted yet, bleeding the pill
            // background past the Surface clip as a phantom "ights" ghost.
            if (selected) {
                Text(
                    text = destination.label,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    color = contentColor,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}
