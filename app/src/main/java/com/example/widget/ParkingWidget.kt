package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.unit.ColorProvider
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.MainActivity
import com.example.R
import com.example.StationnementApplication
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import com.example.domain.ResolvedParkingState
import com.example.ui.theme.AuthorizedDark
import com.example.ui.theme.AuthorizedLight
import com.example.ui.theme.OffSeasonDark
import com.example.ui.theme.OffSeasonLight
import com.example.ui.theme.PartialDark
import com.example.ui.theme.PartialLight
import com.example.ui.theme.PendingDark
import com.example.ui.theme.PendingLight
import com.example.ui.theme.ProhibitedDark
import com.example.ui.theme.ProhibitedLight
import com.example.ui.theme.UnavailableDark
import com.example.ui.theme.UnavailableLight

class ParkingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ParkingWidget()
}

class RefreshParkingWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val app = context.applicationContext as? StationnementApplication ?: return
        val container = app.container
        // Reuse the existing mutex-guarded repository to avoid duplicate HTTP requests
        val outcome = container.parkingRepository.refreshFromOfficialSource(
            source = "WIDGET",
            forceNetwork = true,
        )
        if (outcome.confirmedForTargetNight && outcome.resolvedState.status.isConfirmedOfficial) {
            container.workScheduler.cancelRetriesAndFallback()
        }
        ParkingWidgetUpdater.updateAllWidgets(context)
    }
}

private data class WidgetColorSet(
    val container: ColorProvider,
    val onContainer: ColorProvider,
    val accent: ColorProvider,
    val badgeBg: ColorProvider,
    val onBadge: ColorProvider,
)

class ParkingWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, LARGE_SIZE),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as? StationnementApplication
        val now = BlainvilleTimeRules.nowBlainville()
        val state = app?.container?.parkingRepository?.resolveCurrentState(now)
            ?: fallbackState(now)
        val prefs = app?.container?.preferencesRepository?.getPreferences()
        val lastVerifiedMillis = state.verifiedAtEpochMillis ?: prefs?.lastSuccessfulFetchEpochMillis

        provideContent {
            val size = LocalSize.current
            val isLarge = size.width >= 220.dp

            GlanceTheme {
                if (isLarge) {
                    LargeParkingWidgetContent(
                        state = state,
                        lastVerifiedMillis = lastVerifiedMillis,
                    )
                } else {
                    CompactParkingWidgetContent(
                        state = state,
                        lastVerifiedMillis = lastVerifiedMillis,
                    )
                }
            }
        }
    }

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable,
    ) {
        val fallback = RemoteViews(context.packageName, android.R.layout.simple_list_item_1).apply {
            setTextViewText(android.R.id.text1, "Stationnement Blainville — Touchez pour ouvrir")
        }
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
    }

    private fun fallbackState(now: java.time.ZonedDateTime): ResolvedParkingState {
        val ctx = BlainvilleTimeRules.resolveNightContext(now)
        return ResolvedParkingState(
            targetDate = ctx.targetRestrictionDate,
            status = ParkingStatus.UNAVAILABLE,
            rawMunicipalText = null,
            phase = ctx.phase,
            nextSeasonStartDate = ctx.nextSeasonStartDate,
            previousEndedDate = ctx.previousEndedDate,
            expectedPublicationTime = ctx.expectedPublicationTime,
            verifiedAtEpochMillis = null,
            isFromCache = true,
        )
    }

    companion object {
        private val COMPACT_SIZE = DpSize(120.dp, 120.dp)
        private val LARGE_SIZE = DpSize(250.dp, 120.dp)
    }
}

@Composable
private fun CompactParkingWidgetContent(
    state: ResolvedParkingState,
    lastVerifiedMillis: Long?,
) {
    val colors = widgetColorsFor(state.status)
    val iconRes = widgetIconResFor(state.status)
    val compactDate = if (state.status == ParkingStatus.OFF_SEASON) {
        state.nextSeasonStartDate?.let { "15 nov. ${it.year}" } ?: "Hors saison"
    } else {
        BlainvilleTimeRules.formatCompactNightRangeFr(state.targetDate)
    }
    val verifiedShort = lastVerifiedMillis?.let {
        BlainvilleTimeRules.formatEpochTimeShortFr(it)
    } ?: "—"

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(24.dp)
            .background(colors.container)
            .clickable(actionStartActivity<MainActivity>())
            .padding(12.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        // Top row: status icon badge + refresh button
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .size(28.dp)
                    .cornerRadius(14.dp)
                    .background(colors.badgeBg),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(iconRes),
                    contentDescription = state.status.displayTitle,
                    colorFilter = ColorFilter.tint(colors.onBadge),
                    modifier = GlanceModifier.size(16.dp),
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Box(
                modifier = GlanceModifier
                    .size(32.dp)
                    .cornerRadius(16.dp)
                    .background(colors.badgeBg)
                    .clickable(actionRunCallback<RefreshParkingWidgetAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = "Actualiser le statut",
                    colorFilter = ColorFilter.tint(colors.onBadge),
                    modifier = GlanceModifier.size(16.dp),
                )
            }
        }

        Spacer(modifier = GlanceModifier.height(6.dp))

        // Main Street Side / Status Headline
        Text(
            text = state.status.compactSideLabel,
            style = TextStyle(
                color = colors.onContainer,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )

        Text(
            text = state.status.displayTitle,
            style = TextStyle(
                color = colors.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )

        Spacer(modifier = GlanceModifier.defaultWeight())

        // Date & Last Verification Footer
        Text(
            text = compactDate,
            style = TextStyle(
                color = colors.onContainer,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
        Text(
            text = "Vérif. $verifiedShort",
            style = TextStyle(
                color = colors.accent,
                fontSize = 10.sp,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun LargeParkingWidgetContent(
    state: ResolvedParkingState,
    lastVerifiedMillis: Long?,
) {
    val colors = widgetColorsFor(state.status)
    val iconRes = widgetIconResFor(state.status)
    val dateLine = if (state.status == ParkingStatus.OFF_SEASON) {
        state.nextSeasonStartDate?.let {
            "Reprise le ${BlainvilleTimeRules.formatFullDateFr(it)}"
        } ?: "Hors saison hivernale"
    } else {
        "Nuit ${BlainvilleTimeRules.formatNightRangeFr(state.targetDate)}"
    }
    val verifiedText = lastVerifiedMillis?.let {
        "Vérifié à ${BlainvilleTimeRules.formatEpochTimeShortFr(it)}"
    } ?: "Non vérifié"

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(24.dp)
            .background(colors.container)
            .clickable(actionStartActivity<MainActivity>())
            .padding(14.dp),
    ) {
        // Header row: status pill + app name + refresh button
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .size(34.dp)
                    .cornerRadius(17.dp)
                    .background(colors.badgeBg),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(iconRes),
                    contentDescription = state.status.displayTitle,
                    colorFilter = ColorFilter.tint(colors.onBadge),
                    modifier = GlanceModifier.size(20.dp),
                )
            }

            Spacer(modifier = GlanceModifier.width(10.dp))

            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = state.status.displayTitle,
                    style = TextStyle(
                        color = colors.onContainer,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = dateLine,
                    style = TextStyle(
                        color = colors.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }

            Spacer(modifier = GlanceModifier.width(8.dp))

            Box(
                modifier = GlanceModifier
                    .size(36.dp)
                    .cornerRadius(18.dp)
                    .background(colors.badgeBg)
                    .clickable(actionRunCallback<RefreshParkingWidgetAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = "Actualiser le stationnement",
                    colorFilter = ColorFilter.tint(colors.onBadge),
                    modifier = GlanceModifier.size(18.dp),
                )
            }
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        // Prominent Street Side Callout
        Text(
            text = state.status.streetSideHeadline,
            style = TextStyle(
                color = colors.onContainer,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )

        if (state.status.isPartiallyAuthorized) {
            Text(
                text = "Certaines rues sont exclues — consultez la carte",
                style = TextStyle(
                    color = colors.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // Footer row: hours + last verification timestamp
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = if (state.status == ParkingStatus.OFF_SEASON) {
                    "Stationnement Blainville"
                } else {
                    "Minuit à 7 h · Blainville"
                },
                style = TextStyle(
                    color = colors.onContainer,
                    fontSize = 11.sp,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = verifiedText,
                style = TextStyle(
                    color = colors.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
    }
}

private fun widgetColorsFor(status: ParkingStatus): WidgetColorSet {
    val (light, dark) = when (status) {
        ParkingStatus.AUTHORIZED_EVEN,
        ParkingStatus.AUTHORIZED_ODD,
        -> AuthorizedLight to AuthorizedDark

        ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
        ParkingStatus.PARTIALLY_AUTHORIZED_ODD,
        -> PartialLight to PartialDark

        ParkingStatus.PROHIBITED -> ProhibitedLight to ProhibitedDark
        ParkingStatus.PENDING_PUBLICATION -> PendingLight to PendingDark
        ParkingStatus.OFF_SEASON -> OffSeasonLight to OffSeasonDark
        ParkingStatus.UNAVAILABLE -> UnavailableLight to UnavailableDark
    }
    return WidgetColorSet(
        container = DayNightColorProvider(day = light.container, night = dark.container),
        onContainer = DayNightColorProvider(day = light.onContainer, night = dark.onContainer),
        accent = DayNightColorProvider(day = light.accent, night = dark.accent),
        badgeBg = DayNightColorProvider(day = light.badgeContainer, night = dark.badgeContainer),
        onBadge = DayNightColorProvider(day = light.onBadge, night = dark.onBadge),
    )
}

@DrawableRes
private fun widgetIconResFor(status: ParkingStatus): Int = when (status) {
    ParkingStatus.AUTHORIZED_EVEN,
    ParkingStatus.AUTHORIZED_ODD,
    -> R.drawable.ic_widget_check

    ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
    ParkingStatus.PARTIALLY_AUTHORIZED_ODD,
    -> R.drawable.ic_widget_warning

    ParkingStatus.PROHIBITED -> R.drawable.ic_widget_prohibited
    ParkingStatus.PENDING_PUBLICATION -> R.drawable.ic_widget_clock
    ParkingStatus.OFF_SEASON,
    ParkingStatus.UNAVAILABLE,
    -> R.drawable.ic_widget_info
}
