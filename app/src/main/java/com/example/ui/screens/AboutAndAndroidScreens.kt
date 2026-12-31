package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.network.BlainvilleWebClient
import com.example.data.network.GitHubUpdateCheckResult
import com.example.data.network.GitHubUpdateClient
import com.example.domain.UserPreferences
import com.example.ui.components.openExternalUrl
import com.example.ui.components.shareApplication

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    preferences: UserPreferences,
    isCheckingGithubUpdate: Boolean,
    githubUpdateResult: GitHubUpdateCheckResult?,
    onCheckForGitHubUpdate: () -> Unit,
    onToggleAutoUpdateChecks: (Boolean) -> Unit,
    onChangeGithubRepoSource: (String) -> Unit,
    onRestoreDefaultGithubRepo: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val shareMessage = stringResource(R.string.share_app_message)
    val officialLatestReleaseUrl = GitHubUpdateClient.buildLatestReleasePageUrl(
        GitHubUpdateClient.DEFAULT_REPO_SLUG,
    )
    val officialRepoUrl = GitHubUpdateClient.buildRepoPageUrl(
        GitHubUpdateClient.DEFAULT_REPO_SLUG,
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("À propos") },
                windowInsets = WindowInsets(0, 0, 0, 0),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("about_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Retour",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // Clean App Identity Header (installed version shown once)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(id = if (preview) R.drawable.ic_lieux else R.drawable.ic_stat_parking),
                                contentDescription = stringResource(if (preview) R.string.lieux_name else R.string.app_name),
                                tint = if (preview) androidx.compose.ui.graphics.Color.Unspecified else MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(34.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = stringResource(if (preview) R.string.lieux_name else R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )

                        Text(
                            text = "Développé par imBigo",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )

                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("about_version_text"),
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = if (preview) "Explore les lieux et les installations de Blainville et consulte le stationnement de nuit."
                                else "Alertes et suivi autonome du stationnement hivernal de nuit à Blainville (15\u00A0novembre au 21\u00A0mars).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                // Native Software Update Section
                if (preview) {
                    Text("Version d’essai indépendante. Les mises à jour de l’appli de stationnement restent séparées.")
                } else GitHubUpdateSection(
                    preferences = preferences,
                    isChecking = isCheckingGithubUpdate,
                    checkResult = githubUpdateResult,
                    onCheckForUpdate = onCheckForGitHubUpdate,
                    onToggleAutoChecks = onToggleAutoUpdateChecks,
                    onChangeRepoSource = onChangeGithubRepoSource,
                    onRestoreDefaultRepo = onRestoreDefaultGithubRepo,
                )

                // Share & GitHub Actions
                PixelSettingsCategory(title = "Communauté et code") {
                    PixelNavigationRow(
                        icon = Icons.Rounded.Share,
                        title = if (preview) "Partager l’appli de stationnement" else "Partager l'application",
                        summary = "Envoyer le lien de la dernière version",
                        onClick = {
                            shareApplication(
                                context = context,
                                message = shareMessage,
                                latestReleaseUrl = officialLatestReleaseUrl,
                            )
                        },
                        testTag = "about_share_app_button",
                    )
                    PixelRowDivider()
                    PixelNavigationRow(
                        icon = Icons.Rounded.Code,
                        title = "Code source sur GitHub",
                        summary = GitHubUpdateClient.DEFAULT_REPO_SLUG,
                        onClick = { openExternalUrl(context, officialRepoUrl) },
                        testTag = "about_github_repo_button",
                    )
                    PixelRowDivider()
                    PixelNavigationRow(
                        icon = Icons.Rounded.BugReport,
                        title = "Signaler un problème",
                        summary = "Ouvrir un billet sur GitHub",
                        onClick = {
                            openExternalUrl(context, GitHubUpdateClient.OFFICIAL_ISSUE_REPORT_URL)
                        },
                        testTag = "about_report_issue_button",
                    )
                }

                // Official Municipal Website Links
                PixelSettingsCategory(title = "Ville de Blainville") {
                    PixelNavigationRow(
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        title = "Site officiel de la Ville",
                        summary = "blainville.ca",
                        onClick = { openExternalUrl(context, BlainvilleWebClient.URL_OVERNIGHT_PARKING) },
                        testTag = "settings_official_site_button",
                    )
                    PixelRowDivider()
                    PixelNavigationRow(
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        title = stringResource(R.string.action_open_regulations),
                        summary = "Règlementation et rues exclues",
                        onClick = { openExternalUrl(context, BlainvilleWebClient.URL_MUNICIPAL_REGULATIONS) },
                        testTag = "settings_regulations_button",
                    )
                }

                // Concise Legal Disclaimer
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Policy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.disclaimer_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.disclaimer_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
