package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.network.BlainvilleWebClient
import com.example.domain.BlainvilleTimeRules
import com.example.domain.NightPhase
import com.example.domain.ParkingStatus
import com.example.domain.ResolvedParkingState
import com.example.notifications.NotificationSystemStatus
import com.example.ui.components.openExternalUrl
import com.example.ui.components.rememberAnimationsEnabled
import com.example.ui.components.statusIconFor
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.statusPaletteFor
import com.example.ui.viewmodel.HomeUiState
import com.example.ui.viewmodel.PastNight
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    notificationSystemStatus: NotificationSystemStatus,
    onAuthorizeNotifications: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    recentNights: List<PastNight> = emptyList(),
    parkingRequest: Int = 0,
    onOpenHistory: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val isDark = LocalIsDarkTheme.current
    val animationsEnabled = rememberAnimationsEnabled()
    val scrollState = rememberScrollState()

    var showDetailsSheet by remember { mutableStateOf(false) }
    var relativeClockTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(parkingRequest) {
        if (parkingRequest > 0) {
            showDetailsSheet = false
            scrollState.scrollTo(0)
        }
    }

    // Subtle haptic feedback when a manual refresh completes
    LaunchedEffect(uiState.manualRefreshCompletionCounter) {
        if (uiState.manualRefreshCompletionCounter > 0) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // Keep relative refresh timestamp fresh while screen stays visible
    val lastFetchEpoch = uiState.preferences.lastSuccessfulFetchEpochMillis
        ?: uiState.resolvedState?.verifiedAtEpochMillis
    LaunchedEffect(lastFetchEpoch) {
        if (lastFetchEpoch != null) {
            while (true) {
                delay(60_000L)
                relativeClockTick++
            }
        }
    }

    val spinDegrees = if (uiState.isRefreshing && animationsEnabled) {
        val infiniteTransition = rememberInfiniteTransition(label = "refresh_spin")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "refresh_rotation",
        )
        animated
    } else {
        0f
    }

    if (showDetailsSheet) {
        HomeDetailsBottomSheet(
            uiState = uiState,
            onDismiss = { showDetailsSheet = false },
            onOpenOfficialSite = {
                showDetailsSheet = false
                openExternalUrl(context, BlainvilleWebClient.URL_OVERNIGHT_PARKING)
            },
        )
    }

    val showBlockedNotifBanner = uiState.preferences.notificationsEnabled &&
        notificationSystemStatus.isBlockedByAndroid

    PullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = {
            if (!uiState.isRefreshing) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onRefresh()
            }
        },
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val minViewportHeight = maxHeight

            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(min = minViewportHeight)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
                    .padding(top = 12.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Minimal Header: App title + single refresh button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_app_title"),
                    )

                    IconButton(
                        onClick = {
                            if (!uiState.isRefreshing) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRefresh()
                            }
                        },
                        enabled = !uiState.isRefreshing,
                        modifier = Modifier.testTag("header_refresh_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_refresh),
                            tint = if (uiState.isRefreshing) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.rotate(spinDegrees),
                        )
                    }
                }

                // Subtle refresh progress bar (fixed 3.dp slot to avoid layout jumps)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = uiState.isRefreshing,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(200)),
                    ) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                                .testTag("home_refresh_progress"),
                        )
                    }
                }

                // Compact Android-blocked notifications banner (only when enabled in app AND blocked by OS)
                AnimatedVisibility(visible = showBlockedNotifBanner) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .testTag("notifications_blocked_banner"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Notifications bloquées par Android",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = onAuthorizeNotifications,
                                modifier = Modifier.testTag("grant_notifications_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.action_enable_notifications),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                // Dynamically distribute space with balanced vertical proportions across screen heights
                val cardVerticalPadding = when {
                    minViewportHeight >= 740.dp -> 36.dp
                    minViewportHeight >= 640.dp -> 26.dp
                    else -> 18.dp
                }
                Spacer(modifier = Modifier.weight(0.55f, fill = true))
                Spacer(modifier = Modifier.height(12.dp))

                // Visually dominant single status card with smooth 250ms state transitions (respecting reduced motion)
                val enterDuration = if (animationsEnabled) 250 else 0
                val exitDuration = if (animationsEnabled) 200 else 0
                AnimatedContent(
                    targetState = uiState.resolvedState,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(enterDuration, easing = FastOutSlowInEasing)) +
                            scaleIn(
                                initialScale = if (animationsEnabled) 0.985f else 1f,
                                animationSpec = tween(enterDuration, easing = FastOutSlowInEasing),
                            )) togetherWith fadeOut(
                            animationSpec = tween(exitDuration, easing = FastOutSlowInEasing),
                        )
                    },
                    label = "hero_status_transition",
                ) { resolved ->
                    if (resolved == null) {
                        HeroSkeletonCard(animationsEnabled = animationsEnabled)
                    } else {
                        HeroStatusCard(
                            state = resolved,
                            isDark = isDark,
                            isRefreshing = uiState.isRefreshing,
                            cardVerticalPadding = cardVerticalPadding,
                            onRetry = onRefresh,
                            onOpenExcludedStreets = {
                                openExternalUrl(context, BlainvilleWebClient.URL_MUNICIPAL_REGULATIONS)
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Subtle failure chip when cached status is still shown for tonight after a failed refresh
                AnimatedVisibility(
                    visible = uiState.lastRefreshFailed &&
                        uiState.resolvedState?.status?.isConfirmedOfficial == true,
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .padding(bottom = 8.dp)
                            .testTag("home_refresh_failed_notice"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (uiState.lastRefreshWasOffline) {
                                    Icons.Rounded.WifiOff
                                } else {
                                    Icons.Rounded.CloudOff
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (uiState.lastRefreshWasOffline) {
                                    "Connexion indisponible · Dernier statut confirmé"
                                } else {
                                    "Dernière actualisation impossible"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Simplified single-line relative verification timestamp + Details info icon
                val verificationText = remember(lastFetchEpoch, uiState.isRefreshing, relativeClockTick) {
                    if (lastFetchEpoch != null) {
                        BlainvilleTimeRules.formatRefreshTimestampFr(lastFetchEpoch)
                    } else if (uiState.isRefreshing) {
                        "Vérification en cours…"
                    } else {
                        "Non actualisé"
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = verificationText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("home_secondary_status_line"),
                    )
                    IconButton(
                        onClick = { showDetailsSheet = true },
                        modifier = Modifier.testTag("home_details_info_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = "Détails de vérification",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f),
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(0.85f, fill = true))
                Spacer(modifier = Modifier.height(12.dp))
                HistoryShortcut(recentNights, onOpenHistory)
                Spacer(modifier = Modifier.height(8.dp))

                // Subtle official website link with external link icon
                TextButton(
                    onClick = { openExternalUrl(context, BlainvilleWebClient.URL_OVERNIGHT_PARKING) },
                    modifier = Modifier.testTag("official_site_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_open_official_site),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroStatusCard(
    state: ResolvedParkingState,
    isDark: Boolean,
    isRefreshing: Boolean,
    cardVerticalPadding: Dp,
    onRetry: () -> Unit,
    onOpenExcludedStreets: () -> Unit,
) {
    val palette = statusPaletteFor(state.status, isDark)
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainer

    val backgroundBrush = Brush.verticalGradient(
        colors = listOf(
            palette.container.copy(alpha = if (isDark) 0.94f else 0.96f),
            if (isDark) {
                palette.container.copy(alpha = 0.52f)
            } else {
                surfaceColor
            },
        ),
    )

    val heroIcon = if (state.status == ParkingStatus.UNAVAILABLE && state.isConnectionFailure) {
        Icons.Rounded.WifiOff
    } else {
        statusIconFor(state.status)
    }

    val primaryHeadline = when (state.status) {
        ParkingStatus.AUTHORIZED_EVEN,
        ParkingStatus.AUTHORIZED_ODD,
        -> "Stationnement autorisé"

        ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
        ParkingStatus.PARTIALLY_AUTHORIZED_ODD,
        -> "Autorisé partiellement"

        ParkingStatus.PROHIBITED -> "Stationnement interdit"
        ParkingStatus.PENDING_PUBLICATION -> "En attente"
        ParkingStatus.OFF_SEASON -> "Hors saison"
        ParkingStatus.UNAVAILABLE -> if (state.isConnectionFailure) {
            "Connexion indisponible"
        } else {
            "Information indisponible"
        }
    }

    val nightLabel = "Nuit ${BlainvilleTimeRules.formatNightRangeFr(state.targetDate)}"

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = palette.container,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("status_hero_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(backgroundBrush)
                .padding(horizontal = 24.dp, vertical = cardVerticalPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Hero status icon
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .clip(CircleShape)
                    .background(palette.accent.copy(alpha = if (isDark) 0.20f else 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = heroIcon,
                    contentDescription = primaryHeadline,
                    tint = palette.accent,
                    modifier = Modifier.size(42.dp),
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Primary status headline — largest & boldest focal point
            Text(
                text = primaryHeadline,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 30.sp,
                    lineHeight = 36.sp,
                ),
                fontWeight = FontWeight.Bold,
                color = palette.onContainer,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("status_title_text"),
            )

            // Permitted street side or sub-headline — highly visible second focal point
            when (state.status) {
                ParkingStatus.AUTHORIZED_EVEN,
                ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
                -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Côté pair",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accent,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("street_side_headline"),
                    )
                }

                ParkingStatus.AUTHORIZED_ODD,
                ParkingStatus.PARTIALLY_AUTHORIZED_ODD,
                -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Côté impair",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accent,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("street_side_headline"),
                    )
                }

                ParkingStatus.PENDING_PUBLICATION -> {
                    val pendingSubtitle = if (state.phase == NightPhase.EVENING_PUBLISHED_WINDOW) {
                        "Publication municipale en attente"
                    } else {
                        "Résultat disponible dès 17\u00A0h"
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = pendingSubtitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accent,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("street_side_headline"),
                    )
                }

                ParkingStatus.OFF_SEASON -> {
                    val resumeLabel = state.nextSeasonStartDate?.let {
                        "Reprise le ${BlainvilleTimeRules.formatDayMonthFr(it)}"
                    } ?: "Reprise le 15\u00A0novembre"
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = resumeLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.onContainer.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("street_side_headline"),
                    )
                }

                ParkingStatus.PROHIBITED,
                ParkingStatus.UNAVAILABLE,
                -> Unit
            }

            // Applicable night & restriction hours (clear readable date, secondary hours)
            when (state.status) {
                ParkingStatus.AUTHORIZED_EVEN,
                ParkingStatus.AUTHORIZED_ODD,
                ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
                ParkingStatus.PARTIALLY_AUTHORIZED_ODD,
                ParkingStatus.PROHIBITED,
                -> {
                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = nightLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = palette.onContainer.copy(alpha = 0.92f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Minuit à 7\u00A0h",
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.onContainer.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                    )
                }

                ParkingStatus.PENDING_PUBLICATION -> {
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = nightLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = palette.onContainer.copy(alpha = 0.88f),
                        textAlign = TextAlign.Center,
                    )
                }

                ParkingStatus.OFF_SEASON,
                ParkingStatus.UNAVAILABLE,
                -> Unit
            }

            // Contextual single action button when needed
            if (state.status.isPartiallyAuthorized) {
                Spacer(modifier = Modifier.height(24.dp))
                FilledTonalButton(
                    onClick = onOpenExcludedStreets,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("excluded_streets_button"),
                ) {
                    Text(stringResource(R.string.action_view_excluded_streets))
                }
            } else if (state.status == ParkingStatus.UNAVAILABLE) {
                Spacer(modifier = Modifier.height(24.dp))
                FilledTonalButton(
                    onClick = onRetry,
                    enabled = !isRefreshing,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("retry_unavailable_button"),
                ) {
                    Text("Réessayer")
                }
            }
        }
    }
}

@Composable
private fun HeroSkeletonCard(animationsEnabled: Boolean = true) {
    val alpha = if (animationsEnabled) {
        val infiniteTransition = rememberInfiniteTransition(label = "skeleton_pulse")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.70f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "skeleton_alpha",
        )
        animated
    } else {
        0.5f
    }
    val placeholderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha * 0.14f)

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("status_hero_skeleton"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .clip(CircleShape)
                    .background(placeholderColor),
            )
            Spacer(modifier = Modifier.height(22.dp))
            Box(
                modifier = Modifier
                    .width(210.dp)
                    .height(32.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(placeholderColor),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .width(130.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(placeholderColor),
            )
            Spacer(modifier = Modifier.height(24.dp))
            Box(
                modifier = Modifier
                    .width(180.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(placeholderColor),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeDetailsBottomSheet(
    uiState: HomeUiState,
    onDismiss: () -> Unit,
    onOpenOfficialSite: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val state = uiState.resolvedState
    val prefs = uiState.preferences

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Détails de vérification",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            DetailLine(
                label = "Dernière vérification",
                value = (prefs.lastBackgroundRunEpochMillis
                    ?: prefs.lastSuccessfulFetchEpochMillis
                    ?: state?.verifiedAtEpochMillis)?.let {
                    BlainvilleTimeRules.formatEpochDateTimeFr(it)
                } ?: "Aucune vérification enregistrée",
            )

            DetailLine(
                label = "Prochaine vérification",
                value = prefs.nextScheduledRunEpochMillis?.let {
                    BlainvilleTimeRules.formatEpochDateTimeFr(it)
                } ?: if (prefs.notificationsEnabled) "Planification en cours" else "Désactivée",
            )

            DetailLine(
                label = "Dernière récupération réussie",
                value = prefs.lastSuccessfulFetchEpochMillis?.let {
                    BlainvilleTimeRules.formatEpochDateTimeFr(it)
                } ?: "Aucune récupération réussie",
            )

            DetailLine(
                label = "Source officielle",
                value = "Ville de Blainville (blainville.ca)",
            )

            val rawText = state?.rawMunicipalText
            if (!rawText.isNullOrBlank()) {
                DetailLine(
                    label = "Mention municipale officielle",
                    value = "« $rawText »",
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onOpenOfficialSite) {
                    Text(stringResource(R.string.action_open_official_site))
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
        }
    }
}

@Composable
private fun DetailLine(
    label: String,
    value: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
