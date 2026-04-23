package com.kozudigital.tilia.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOutBack
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kozudigital.tilia.ui.common.PaionLoadingIndicator
import kotlinx.coroutines.launch

private val Pages = listOf("welcome", "health", "key")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    onComplete: () -> Unit,
    onRequestHealthPermission: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val pagerState = rememberPagerState(pageCount = { Pages.size })
    val scope = rememberCoroutineScope()

    LaunchedEffect(state) {
        if (state is OnboardingUiState.Complete) onComplete()
    }

    // When the user returns to the Health Connect page (e.g. after the system
    // permission sheet closes) re-query the grant set so `Continue` unblocks.
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage == 1) viewModel.refreshHealthPermission()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.surfaceContainerLow,
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            when (page) {
                0 -> WelcomePage()
                1 -> HealthConnectPage(
                    granted = (state as? OnboardingUiState.Editing)?.hasHealthConnectPermission == true,
                    onGrant = {
                        onRequestHealthPermission()
                        // If perms were already granted system-side the launcher
                        // closes instantly without firing its callback — refresh
                        // proactively so we don't get stuck on the button.
                        viewModel.refreshHealthPermission()
                    },
                )
                2 -> ApiKeyPage(
                    state = state as? OnboardingUiState.Editing ?: return@HorizontalPager,
                    onKeyChange = viewModel::onApiKeyChange,
                    onModelSelect = viewModel::onModelSelect,
                    onRefreshModels = viewModel::loadModels,
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PageDots(
                total = Pages.size,
                selected = pagerState.currentPage,
            )
            Spacer(Modifier.weight(1f))

            val editing = state as? OnboardingUiState.Editing
            val isLast = pagerState.currentPage == Pages.lastIndex
            val canAdvance = when (pagerState.currentPage) {
                1 -> editing?.hasHealthConnectPermission == true
                2 -> editing?.apiKey?.isNotBlank() == true && editing.selectedModel.isNotBlank()
                else -> true
            }

            Button(
                onClick = {
                    if (isLast) viewModel.finish()
                    else scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                },
                enabled = canAdvance,
                shape = RoundedCornerShape(28.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.heightIn(min = 56.dp),
            ) {
                Text(
                    text = if (isLast) "Start tracking" else "Continue",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.ArrowForward, null)
            }
        }
    }
}

@Composable
private fun PageDots(total: Int, selected: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(total) { i ->
            val active = i == selected
            Box(
                modifier = Modifier
                    .height(8.dp)
                    .width(if (active) 28.dp else 8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        if (active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
            )
        }
    }
}

@Composable
private fun WelcomePage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 64.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start,
    ) {
        PulsingGlyph(icon = Icons.Rounded.Favorite, accent = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(40.dp))
        Text(
            text = "Your body,\nwith receipts.",
            style = MaterialTheme.typography.displayLarge,
            fontWeight = FontWeight.Black,
            fontSize = 56.sp,
            lineHeight = 58.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = "Paion turns Health Connect data into clear, honest answers. No goals. No streaks. Just what your numbers say.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 17.sp,
        )
    }
}

@Composable
private fun HealthConnectPage(granted: Boolean, onGrant: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 64.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        MorphShapeBadge(
            icon = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.HealthAndSafety,
            tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
        )
        Spacer(Modifier.height(40.dp))
        Text(
            text = "Connect your\nhealth data.",
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Black,
            lineHeight = 48.sp,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Paion reads from Health Connect — steps, sleep, HRV, heart rate, and 16 more. Nothing leaves your device unless you ask it to.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onGrant,
            shape = RoundedCornerShape(24.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (granted) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.primary,
            ),
        ) {
            Text(
                text = if (granted) "Permissions granted" else "Grant permissions",
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApiKeyPage(
    state: OnboardingUiState.Editing,
    onKeyChange: (String) -> Unit,
    onModelSelect: (String) -> Unit,
    onRefreshModels: () -> Unit,
) {
    var reveal by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 64.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        MorphShapeBadge(icon = Icons.Rounded.Key, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(40.dp))
        Text(
            text = "Bring your\nown model.",
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Black,
            lineHeight = 48.sp,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Paion uses your OpenRouter key. Stored encrypted on-device. Pick any supported model — Claude, GPT, Gemini, local.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(28.dp))

        OutlinedTextField(
            value = state.apiKey,
            onValueChange = onKeyChange,
            label = { Text("OpenRouter API key") },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = if (reveal) VisualTransformation.None
            else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { reveal = !reveal }) {
                    Icon(
                        imageVector = if (reveal) Icons.Rounded.VisibilityOff
                        else Icons.Rounded.Visibility,
                        contentDescription = if (reveal) "Hide" else "Show",
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))

        Box {
            OutlinedTextField(
                value = state.selectedModel.ifBlank { "Choose a model" },
                onValueChange = {},
                readOnly = true,
                label = { Text("Model") },
                shape = RoundedCornerShape(20.dp),
                trailingIcon = {
                    if (state.loadingModels) {
                        PaionLoadingIndicator(size = 22.dp, strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = { expanded = true }) {
                            Icon(Icons.Rounded.ArrowDropDown, null)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.heightIn(max = 320.dp),
            ) {
                if (state.models.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text("Refresh catalog") },
                        onClick = { expanded = false; onRefreshModels() },
                    )
                }
                state.models.forEach { m ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(m.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    m.id,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        onClick = {
                            onModelSelect(m.id)
                            expanded = false
                        },
                    )
                }
            }
        }

        if (state.errorMessage != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = state.errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun PulsingGlyph(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val scale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "scale",
    )
    Box(
        modifier = Modifier.size(128.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(
                color = accent.copy(alpha = 0.16f),
                radius = r * scale,
            )
            drawCircle(
                color = accent.copy(alpha = 0.28f),
                radius = r * (scale - 0.1f),
            )
        }
        Surface(
            modifier = Modifier.size(80.dp),
            shape = RoundedCornerShape(40.dp),
            color = accent,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondary,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
    }
}

@Composable
private fun MorphShapeBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
) {
    val transition = rememberInfiniteTransition(label = "morph")
    val morph by transition.animateFloat(
        initialValue = 32f,
        targetValue = 48f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse),
        label = "radius",
    )
    Surface(
        modifier = Modifier.size(96.dp),
        shape = RoundedCornerShape(topStart = morph.dp, topEnd = 40.dp, bottomEnd = morph.dp, bottomStart = 40.dp),
        color = tint,
        tonalElevation = 4.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(44.dp),
            )
        }
    }
}
