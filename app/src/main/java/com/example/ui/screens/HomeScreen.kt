package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.network.BlainvilleWebClient
import com.example.domain.BlainvilleTimeRules
import com.example.domain.NightPhase
import com.example.domain.ParkingStatus
import com.example.domain.ResolvedParkingState
import com.example.ui.components.openExternalUrl
import com.example.ui.components.parkingHeroIconFor
import com.example.ui.components.statusBadgeShortText
import com.example.ui.components.statusIconFor
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.statusPaletteFor
import com.example.ui.viewmodel.HomeUiState

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val scrollState = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.testTag("home_app_title"),
                    )
                    Text(
                        text = "Stationnement hivernal de nuit · Blainville",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                IconButton(
                    onClick = onRefresh,
                    enabled = !uiState.isRefreshing,
                    modifier = Modifier.testTag("header_refresh_button"),
                ) {
                    if (uiState.isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_refresh),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // Notification permission prompt banner (Android 13+ when not yet granted)
            AnimatedVisibility(visible = !hasNotificationPermission && uiState.preferences.notificationsEnabled) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Alertes quotidiennes dès 17 h 05",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = "Autorisez les notifications Android pour recevoir le statut chaque soir.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            FilledTonalButton(
                                onClick = onRequestNotificationPermission,
                                modifier = Modifier.testTag("grant_notifications_button"),
                            ) {
                                Text(stringResource(R.string.action_enable_notifications))
                            }
                        }
                    }
                }
            }

            // Central Status Card
            val resolved = uiState.resolvedState
            if (resolved != null) {
                AnimatedContent(
                    targetState = resolved,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "parking_status_card",
                ) { state ->
                    CentralStatusCard(
                        state = state,
                        isDark = isDark,
                        onOpenExcludedStreets = {
                            openExternalUrl(context, BlainvilleWebClient.URL_MUNICIPAL_REGULATIONS)
                        },
                    )
                }
            } else {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }

            // Error / Network notice banner if applicable
            val errorMsg = uiState.statusBannerMessage ?: uiState.resolvedState?.errorMessage
            AnimatedVisibility(visible = !errorMsg.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = errorMsg.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            // Verification & Schedule Telemetry Cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TelemetryInfoCard(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Verified,
                    label = "Dernière vérification",
                    value = uiState.preferences.lastSuccessfulFetchEpochMillis?.let {
                        BlainvilleTimeRules.formatEpochDateTimeFr(it)
                    } ?: "Aucune vérification réussie",
                )
                TelemetryInfoCard(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Schedule,
                    label = "Prochaine vérification",
                    value = if (!uiState.preferences.notificationsEnabled) {
                        "Notifications désactivées"
                    } else {
                        uiState.preferences.nextScheduledRunEpochMillis?.let {
                            BlainvilleTimeRules.formatEpochDateTimeFr(it)
                        } ?: "Planification en cours"
                    },
                )
            }

            // Primary Actions
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onRefresh,
                    enabled = !uiState.isRefreshing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("refresh_button"),
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                ) {
                    if (uiState.isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Vérification en cours…")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_refresh_now))
                    }
                }

                OutlinedButton(
                    onClick = { openExternalUrl(context, BlainvilleWebClient.URL_OVERNIGHT_PARKING) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("official_site_button"),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_open_official_site))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CentralStatusCard(
    state: ResolvedParkingState,
    isDark: Boolean,
    onOpenExcludedStreets: () -> Unit,
) {
    val palette = statusPaletteFor(state.status, isDark)
    val heroIcon = parkingHeroIconFor(state.status)
    val badgeIcon = statusIconFor(state.status)
    val nightRange = BlainvilleTimeRules.formatNightRangeFr(state.targetDate, includeYear = true)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("status_hero_card"),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = palette.container),
        border = BorderStroke(1.5.dp, palette.border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Top Icon + Status Badge Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(palette.badgeContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = heroIcon,
                        contentDescription = state.status.displayTitle,
                        tint = palette.onBadge,
                        modifier = Modifier.size(34.dp),
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = palette.badgeContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = badgeIcon,
                            contentDescription = null,
                            tint = palette.onBadge,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = statusBadgeShortText(state.status),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.onBadge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            // Bold Status Title + Applicable Night Range
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = state.status.displayTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.onContainer,
                    modifier = Modifier.testTag("status_title_text"),
                )
                if (state.status != ParkingStatus.OFF_SEASON) {
                    Text(
                        text = "Nuit $nightRange",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.onContainer.copy(alpha = 0.85f),
                    )
                }
            }

            // Permitted Street Side in VERY LARGE display typography
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = palette.onContainer.copy(alpha = if (isDark) 0.08f else 0.06f),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = when {
                            state.status.isAuthorized || state.status.isPartiallyAuthorized -> "CÔTÉ AUTORISÉ"
                            state.status.isProhibited -> "RÈGLE DE LA NUIT"
                            state.status == ParkingStatus.OFF_SEASON -> "PÉRIODE HIVERNALE"
                            else -> "STATUT DE PUBLICATION"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                        letterSpacing = 0.8.sp,
                    )
                    Text(
                        text = state.status.streetSideHeadline,
                        style = MaterialTheme.typography.displayMedium,
                        color = palette.onContainer,
                        modifier = Modifier.testTag("street_side_headline"),
                    )
                    if (state.status != ParkingStatus.OFF_SEASON) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "De minuit à 7 h 00 · Heure de Blainville",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = palette.onContainer.copy(alpha = 0.9f),
                            )
                        }
                    }
                }
            }

            // Post-window contextual notice (07:00 - 16:59)
            if (state.phase == NightPhase.POST_WINDOW_WAITING_PUBLICATION) {
                val endedLine = state.previousEndedDate?.let { ended ->
                    "La période du ${BlainvilleTimeRules.formatFullDateFr(ended)} s'est terminée à 7 h 00. "
                }.orEmpty()
                Text(
                    text = "${endedLine}La prochaine publication municipale est attendue à compter de 17 h 00.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onContainer.copy(alpha = 0.9f),
                )
            }

            // Off-Season illustration & next start date
            if (state.status == ParkingStatus.OFF_SEASON) {
                Image(
                    painter = painterResource(id = R.drawable.img_winter_street_art_1797954590077),
                    contentDescription = "Illustration d'une rue résidentielle hivernale",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(18.dp)),
                    contentScale = ContentScale.Crop,
                )
                state.nextSeasonStartDate?.let { nextStart ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.badgeContainer.copy(alpha = 0.14f),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                tint = palette.accent,
                            )
                            Column {
                                Text(
                                    text = "Prochaine saison hivernale",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accent,
                                )
                                Text(
                                    text = "Dès le ${BlainvilleTimeRules.formatFullDateFr(nextStart)} (reprise automatique)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.onContainer,
                                )
                            }
                        }
                    }
                }
            }

            // Prominent Partial Authorization Warning + Excluded Streets Map Button
            if (state.status.isPartiallyAuthorized) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = palette.badgeContainer.copy(alpha = if (isDark) 0.28f else 0.14f),
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Attention : certaines rues sont exclues",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.onContainer,
                                )
                                Text(
                                    text = "Le stationnement demeure interdit sur les rues visées par les restrictions municipales. Vérifiez la carte officielle avant de vous stationner.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.onContainer.copy(alpha = 0.9f),
                                )
                            }
                        }
                        Button(
                            onClick = onOpenExcludedStreets,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.badgeContainer,
                                contentColor = palette.onBadge,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("excluded_streets_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Map,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.action_view_excluded_streets))
                        }
                    }
                }
            }

            // Original verbatim municipal status text
            if (!state.rawMunicipalText.isNullOrBlank()) {
                HorizontalDivider(color = palette.border.copy(alpha = 0.6f))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Mention officielle de la Ville",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.onContainer.copy(alpha = 0.72f),
                    )
                    Text(
                        text = "« ${state.rawMunicipalText} »",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = palette.onContainer,
                        modifier = Modifier.testTag("raw_municipal_status_text"),
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryInfoCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
