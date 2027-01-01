package com.example.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.example.BuildConfig
import com.example.data.network.GitHubUpdateClient
import java.io.IOException

private val releaseHeader = Regex("""(?i)^(?:Stationnement Blainville|Repères Blainville) v?[\d.]+\s*\(versionCode:\s*\d+\)$""")
private val heading = Regex("""^#{1,6}\s+""")
private val inlineStyle = Regex("""\*\*([^*]+)\*\*|`([^`]+)`|\[([^]]+)]\((https://[^\s)]+)\)""")

// Only filter the display copy. The updater still needs the original versionCode and APK metadata.
internal fun releaseNoteLines(raw: String): List<String> = raw.lineSequence()
    .map { it.trim() }
    .filterNot { line ->
        line.isBlank() || releaseHeader.matches(line) ||
            line.startsWith("Certificat de signature SHA-256") ||
            line.startsWith("Pour installer la mise à jour, ouvrez Paramètres → À propos") ||
            line.startsWith("Pour installer la mise à jour, ouvrez Réglages → À propos") ||
            line.startsWith("Vous avez la 2.1.1 ? Ouvrez le fichier") ||
            line.startsWith("Vous avez la 2.1 ou une version antérieure ?")
    }
    .map { if (it.startsWith("- ")) "• " + it.drop(2) else it }
    .toList()

@Composable
internal fun ReleaseNotesContent(version: String, notes: String?) {
    val assets = LocalContext.current.assets
    val lines = remember(version, notes, assets) {
        // A manual upgrade may have no cached release, or notes for a previous version.
        val bundled = if (version == BuildConfig.VERSION_NAME) {
            try {
                assets.open("releases/$version.txt").bufferedReader().use { it.readText() }
            } catch (_: IOException) {
                null
            }
        } else null
        releaseNoteLines(bundled ?: notes.orEmpty()).ifEmpty { listOf("Aucune nouveauté détaillée pour cette version.") }
    }

    Text(
        text = "Nouveautés · $version",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
    )

    val colors = MaterialTheme.colorScheme
    val linkStyle = TextLinkStyles(SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline))
    for (line in lines) {
        val title = heading.containsMatchIn(line)
        val source = line.replaceFirst(heading, "")
        val formatted = buildAnnotatedString {
            var index = 0
            for (match in inlineStyle.findAll(source)) {
                append(source.substring(index, match.range.first))
                val (bold, code, label, url) = match.destructured
                when {
                    bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold) }
                    code.isNotEmpty() -> append(code)
                    GitHubUpdateClient.isTrustedGitHubHttpsUrl(url) ->
                        withLink(LinkAnnotation.Url(url, linkStyle)) { append(label) }
                    else -> append(label)
                }
                index = match.range.last + 1
            }
            append(source.substring(index))
        }
        Text(
            text = formatted,
            style = if (title) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            color = if (title) colors.primary else colors.onSurface,
        )
    }
}
