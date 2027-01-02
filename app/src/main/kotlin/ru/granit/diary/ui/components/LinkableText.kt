package ru.granit.diary.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration

private val URL_REGEX = Regex("""https?://[^\s,)]+""")

/**
 * Текст с автоматически кликабельными ссылками (`http://` / `https://`).
 */
@Composable
fun LinkableText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = MaterialTheme.colorScheme.onSurface,
    linkColor: Color = MaterialTheme.colorScheme.primary,
) {
    val uriHandler = LocalUriHandler.current
    val hasLinks = URL_REGEX.containsMatchIn(text)
    if (!hasLinks) {
        Text(text = text, modifier = modifier, style = style, color = color)
        return
    }
    val annotated = buildAnnotatedString {
        append(text)
        URL_REGEX.findAll(text).forEach { match ->
            val cleanUrl = match.value.trimEnd('.', ',', ';', ':', '!', '?')
            if (cleanUrl.length <= 8) return@forEach
            val endIndex = match.range.first + cleanUrl.length
            addLink(
                url = LinkAnnotation.Url(
                    url = cleanUrl,
                    linkInteractionListener = {
                        try {
                            uriHandler.openUri(cleanUrl)
                        } catch (_: Exception) {
                        }
                    },
                ),
                start = match.range.first,
                end = endIndex,
            )
            addStyle(
                style = SpanStyle(
                    color = linkColor,
                    textDecoration = TextDecoration.Underline,
                ),
                start = match.range.first,
                end = endIndex,
            )
        }
    }
    Text(text = annotated, modifier = modifier, style = style, color = color)
}
