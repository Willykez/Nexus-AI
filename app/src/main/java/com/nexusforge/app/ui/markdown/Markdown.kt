package com.nexusforge.app.ui.markdown

import android.content.Context
import android.content.Intent
import android.net.Uri

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll

import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.OpenInFull

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import com.nexusforge.app.ui.theme.MonoFamily
import com.nexusforge.app.ui.theme.SuccessGreen

import kotlinx.coroutines.delay

/**
 * Lightweight Markdown renderer for AI/chat responses.
 *
 * Supported:
 * - # through #### headings
 * - **bold**
 * - *italic*
 * - ~~strikethrough~~
 * - `inline code`
 * - [links](url)
 * - unordered lists
 * - ordered lists
 * - blockquotes
 * - fenced code blocks
 * - streaming/incomplete code blocks
 *
 * This is intentionally dependency-free so it works with the existing Compose setup.
 */

/* -------------------------------------------------------------------------- */
/* Markdown model                                                             */
/* -------------------------------------------------------------------------- */

private sealed class MdBlock {

    data class Text(
        val content: String
    ) : MdBlock()

    data class Code(
        val language: String?,
        val code: String,
        val isOpen: Boolean
    ) : MdBlock()
}

/* -------------------------------------------------------------------------- */
/* Markdown patterns                                                          */
/* -------------------------------------------------------------------------- */

private val FENCE_LINE =
    Regex("^\\s*`{3,}\\s*([^\\s`]*)\\s*$")

private val HEADER_LINE =
    Regex("^\\s*(#{1,6})\\s+(.+?)\\s*$")

private val BULLET_LINE =
    Regex("^\\s*[-*+]\\s+(.+)$")

private val NUMBERED_LINE =
    Regex("^\\s*(\\d+)[.)]\\s+(.+)$")

private val QUOTE_LINE =
    Regex("^\\s*>\\s?(.*)$")

private val HORIZONTAL_RULE =
    Regex("^\\s*([-*_])(?:\\s*\\1){2,}\\s*$")

/*
 * Inline Markdown parser.
 *
 * Order matters:
 * 1. links
 * 2. code
 * 3. bold
 * 4. strikethrough
 * 5. italic
 */
private val INLINE_TOKEN = Regex(
    """(\[[^\]]+]\([^)]+\))|(`+[^`]+`+)|(\*\*.+?\*\*)|(~~.+?~~)|(\*[^*\n]+\*)|(_[^_\n]+_)"""
)

/* -------------------------------------------------------------------------- */
/* Markdown block parser                                                      */
/* -------------------------------------------------------------------------- */

/**
 * Converts the raw AI response into text/code blocks.
 *
 * Important streaming behavior:
 * If an opening fence has arrived but the closing fence has not arrived yet,
 * the remaining content becomes an open Code block instead of leaking the
 * backticks into the normal text renderer.
 */
private fun splitMarkdownBlocks(raw: String): List<MdBlock> {
    if (raw.isEmpty()) return emptyList()

    val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n")

    val blocks = mutableListOf<MdBlock>()
    val textBuffer = StringBuilder()

    fun flushText() {
        if (textBuffer.isNotEmpty()) {
            blocks += MdBlock.Text(
                content = textBuffer.toString().trimEnd('\n')
            )
            textBuffer.clear()
        }
    }

    var index = 0

    while (index < lines.size) {
        val fenceMatch = FENCE_LINE.matchEntire(lines[index])

        if (fenceMatch == null) {
            textBuffer.append(lines[index])

            if (index < lines.lastIndex) {
                textBuffer.append('\n')
            }

            index++
            continue
        }

        /* Opening fence */
        flushText()

        val language = fenceMatch
            .groupValues
            .getOrNull(1)
            ?.trim()
            ?.ifBlank { null }

        val codeLines = mutableListOf<String>()

        var cursor = index + 1
        var closed = false

        while (cursor < lines.size) {
            if (FENCE_LINE.matches(lines[cursor])) {
                closed = true
                break
            }

            codeLines += lines[cursor]
            cursor++
        }

        blocks += MdBlock.Code(
            language = language,
            code = codeLines.joinToString("\n").trimEnd(),
            isOpen = !closed
        )

        index = if (closed) {
            cursor + 1
        } else {
            lines.size
        }
    }

    flushText()

    return blocks
}

/* -------------------------------------------------------------------------- */
/* Inline renderer                                                            */
/* -------------------------------------------------------------------------- */

/**
 * Pure Kotlin Markdown inline renderer.
 *
 * This function deliberately does NOT call MaterialTheme, remember(), or any
 * other @Composable API. That prevents the compiler errors that occurred in
 * the previous Markdown.kt.
 */
private fun renderInline(
    line: String,
    codeBackground: Color,
    linkColor: Color
): AnnotatedString {
    return buildAnnotatedString {
        var cursor = 0

        for (match in INLINE_TOKEN.findAll(line)) {

            if (match.range.first > cursor) {
                append(line.substring(cursor, match.range.first))
            }

            val token = match.value

            when {

                /* [label](url) */
                token.startsWith("[") -> {
                    val closingBracket = token.indexOf("](")

                    if (closingBracket > 0 && token.endsWith(")")) {
                        val label = token.substring(1, closingBracket)
                        withStyle(
                            SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                                fontWeight = FontWeight.Medium
                            )
                        ) {
                            append(label)
                        }
                    } else {
                        append(token)
                    }
                }

                /* `inline code` */
                token.startsWith("`") -> {
                    val content = token.trim('`')

                    withStyle(
                        SpanStyle(
                            fontFamily = MonoFamily,
                            background = codeBackground
                        )
                    ) {
                        append(" ")
                        append(content)
                        append(" ")
                    }
                }

                /* **bold** */
                token.startsWith("**") &&
                    token.endsWith("**") &&
                    token.length >= 4 -> {

                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Bold
                        )
                    ) {
                        append(
                            token.removePrefix("**")
                                .removeSuffix("**")
                        )
                    }
                }

                /* ~~strike~~ */
                token.startsWith("~~") &&
                    token.endsWith("~~") &&
                    token.length >= 4 -> {

                    withStyle(
                        SpanStyle(
                            textDecoration =
                                androidx.compose.ui.text.style.TextDecoration.LineThrough
                        )
                    ) {
                        append(
                            token.removePrefix("~~")
                                .removeSuffix("~~")
                        )
                    }
                }

                /* *italic* */
                token.startsWith("*") &&
                    token.endsWith("*") &&
                    token.length >= 3 -> {

                    withStyle(
                        SpanStyle(
                            fontStyle = FontStyle.Italic
                        )
                    ) {
                        append(
                            token.removePrefix("*")
                                .removeSuffix("*")
                        )
                    }
                }

                /* _italic_ */
                token.startsWith("_") &&
                    token.endsWith("_") &&
                    token.length >= 3 -> {

                    withStyle(
                        SpanStyle(
                            fontStyle = FontStyle.Italic
                        )
                    ) {
                        append(
                            token.removePrefix("_")
                                .removeSuffix("_")
                        )
                    }
                }

                else -> append(token)
            }

            cursor = match.range.last + 1
        }

        if (cursor < line.length) {
            append(line.substring(cursor))
        }
    }
}

/* -------------------------------------------------------------------------- */
/* Code block                                                                 */
/* -------------------------------------------------------------------------- */

@Composable
private fun CodeBlock(
    language: String?,
    code: String,
    live: Boolean,
    onExpandCode: ((language: String?, code: String) -> Unit)? = null
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var copied by remember { mutableStateOf(false) }
    var manuallyExpanded by remember { mutableStateOf(true) }

    val expanded = live || manuallyExpanded

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "code_chevron"
    )

    val verticalScrollState = rememberScrollState()
    val horizontalScrollState = rememberScrollState()

    // Live "cloud" preview shows just the newest ~4-5 lines while streaming; completed blocks
    // stay compact inline (with Expand button for full-screen view).
    val codeMaxHeight = if (live) 104.dp else 260.dp
    val lineCount = remember(code) {
        if (code.isEmpty()) 0 else code.count { it == '\n' } + 1
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    LaunchedEffect(code, live) {
        if (live) {
            verticalScrollState.scrollTo(verticalScrollState.maxValue)
        }
    }

    val codeBg = MaterialTheme.colorScheme.background

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = codeBg,
        border = BorderStroke(
            1.dp,
            if (live) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outline
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column {
            /* Code header */
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (live) {
                    PulsingDot(color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "  Writing ${language?.ifBlank { null } ?: "code"}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (lineCount > 0) {
                        Surface(
                            color = codeBg.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = "$lineCount ln",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (onExpandCode != null && code.isNotBlank()) {
                        HeaderIconButton(
                            icon = Icons.Default.OpenInFull,
                            contentDescription = "Expand code",
                            tint = MaterialTheme.colorScheme.primary
                        ) {
                            onExpandCode(language, code)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Code,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = displayLanguage(language),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontFamily = MonoFamily,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (lineCount > 0) {
                            Text(
                                text = "· $lineCount ln",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = MonoFamily,
                                fontSize = 10.sp
                            )
                        }
                    }

                    if (onExpandCode != null) {
                        HeaderIconButton(
                            icon = Icons.Default.OpenInFull,
                            contentDescription = "Expand code",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("code_block_expand")
                        ) {
                            onExpandCode(language, code)
                        }
                    }

                    HeaderIconButton(
                        icon = Icons.Default.Download,
                        contentDescription = "Save code"
                    ) {
                        val uri = saveSnippetForSharing(
                            context = context,
                            language = language,
                            code = code
                        )
                        if (uri != null) {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Save code"))
                        }
                    }

                    HeaderIconButton(
                        icon = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = if (copied) "Copied" else "Copy code",
                        tint = if (copied) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("code_block_copy")
                    ) {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    }

                    HeaderIconButton(
                        icon = Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) "Collapse" else "Expand inline",
                        modifier = Modifier.rotate(chevronRotation)
                    ) {
                        manuallyExpanded = !manuallyExpanded
                    }
                }
            }

            /* Code content */
            if (expanded) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = codeMaxHeight)
                            .verticalScroll(verticalScrollState)
                            .horizontalScroll(horizontalScrollState)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        SelectionContainer {
                            Text(
                                text = code,
                                fontFamily = MonoFamily,
                                fontSize = 12.5.sp,
                                lineHeight = 18.5.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }

                    // Cloud-like top fade while actively streaming so only latest lines stand out
                    if (live) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(codeBg, codeBg.copy(alpha = 0f))
                                    )
                                )
                        )
                    }
                }
            }
        }
    }
}

/* -------------------------------------------------------------------------- */
/* Header icon button                                                         */
/* -------------------------------------------------------------------------- */

@Composable
private fun HeaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit
) {
    androidx.compose.material3.IconButton(
        onClick = onClick,
        modifier = Modifier.size(30.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = modifier.size(16.dp)
        )
    }
}

/* -------------------------------------------------------------------------- */
/* Language display                                                           */
/* -------------------------------------------------------------------------- */

private fun displayLanguage(
    language: String?
): String {
    val normalized = language
        ?.trim()
        ?.ifBlank { null }

    return normalized
        ?.replaceFirstChar {
            if (it.isLowerCase()) {
                it.titlecase()
            } else {
                it.toString()
            }
        }
        ?: "Text"
}

/* -------------------------------------------------------------------------- */
/* File extension                                                             */
/* -------------------------------------------------------------------------- */

private fun extensionFor(
    language: String?
): String {
    return when (
        language
            ?.lowercase()
            ?.trim()
    ) {

        "kotlin",
        "kt" -> "kt"

        "java" -> "java"

        "python",
        "py" -> "py"

        "javascript",
        "js" -> "js"

        "typescript",
        "ts" -> "ts"

        "tsx" -> "tsx"

        "jsx" -> "jsx"

        "html",
        "htm" -> "html"

        "css" -> "css"

        "scss" -> "scss"

        "json" -> "json"

        "xml" -> "xml"

        "bash",
        "sh",
        "shell" -> "sh"

        "sql" -> "sql"

        "yaml",
        "yml" -> "yaml"

        "markdown",
        "md" -> "md"

        "c" -> "c"

        "cpp",
        "c++" -> "cpp"

        "csharp",
        "cs" -> "cs"

        "go" -> "go"

        "rust",
        "rs" -> "rs"

        "swift" -> "swift"

        "dart" -> "dart"

        "php" -> "php"

        "ruby",
        "rb" -> "rb"

        "text",
        "txt" -> "txt"

        else -> "txt"
    }
}

/* -------------------------------------------------------------------------- */
/* Save snippet                                                               */
/* -------------------------------------------------------------------------- */

/**
 * Saves a temporary code snippet into cache and exposes it through the
 * existing FileProvider.
 *
 * This is intentionally a normal Kotlin function, not @Composable.
 */
private fun saveSnippetForSharing(
    context: Context,
    language: String?,
    code: String
): Uri? {
    return try {

        val directory =
            java.io.File(
                context.cacheDir,
                "snippets"
            ).apply {
                mkdirs()
            }

        val file =
            java.io.File(
                directory,
                "snippet_${System.currentTimeMillis()}.${
                    extensionFor(language)
                }"
            )

        file.writeText(code)

        androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

    } catch (_: Exception) {
        null
    }
}

/* -------------------------------------------------------------------------- */
/* Pulsing streaming indicator                                                */
/* -------------------------------------------------------------------------- */

@Composable
private fun PulsingDot(
    color: Color
) {
    val transition =
        rememberInfiniteTransition(
            label = "markdown_pulse"
        )

    val alpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(700),
                repeatMode = RepeatMode.Reverse
            ),
        label = "markdown_pulse_alpha"
    )

    Surface(
        color = color.copy(alpha = alpha),
        shape = CircleShape,
        modifier = Modifier.size(7.dp)
    ) {}
}

/* -------------------------------------------------------------------------- */
/* Markdown text                                                              */
/* -------------------------------------------------------------------------- */

@Composable
fun MarkdownText(
    raw: String,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    onExpandCode: ((language: String?, code: String) -> Unit)? = null
) {
    val blocks = remember(raw) {
        splitMarkdownBlocks(raw)
    }

    val codeBackground =
        MaterialTheme.colorScheme.onSurface.copy(
            alpha = 0.10f
        )
    val linkColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {

        for (block in blocks) {

            when (block) {

                is MdBlock.Code -> {

                    CodeBlock(
                        language = block.language,
                        code = block.code,
                        live = isStreaming && block.isOpen,
                        onExpandCode = onExpandCode
                    )
                }

                is MdBlock.Text -> {

                    MarkdownTextBlock(
                        content = block.content,
                        codeBackground = codeBackground,
                        linkColor = linkColor
                    )
                }
            }
        }
    }
}

/* -------------------------------------------------------------------------- */
/* Normal Markdown text block                                                 */
/* -------------------------------------------------------------------------- */

@Composable
private fun MarkdownTextBlock(
    content: String,
    codeBackground: Color,
    linkColor: Color
) {
    if (content.isBlank()) return

    SelectionContainer {

        Column {

            val lines = content
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .split("\n")

            var index = 0

            while (index < lines.size) {

                val rawLine = lines[index]

                if (rawLine.isBlank()) {
                    index++
                    continue
                }

                val header = HEADER_LINE.matchEntire(rawLine)
                val bullet = BULLET_LINE.matchEntire(rawLine)
                val numbered = NUMBERED_LINE.matchEntire(rawLine)
                val quote = QUOTE_LINE.matchEntire(rawLine)
                val horizontalRule = HORIZONTAL_RULE.matches(rawLine)

                when {
                    horizontalRule -> {
                        Surface(
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .height(1.dp)
                        ) {}
                    }

                    header != null -> {
                        val level = header.groupValues[1].length
                        val headingText = header.groupValues[2].trim()
                        val style = when (level) {
                            1 -> MaterialTheme.typography.headlineSmall
                            2 -> MaterialTheme.typography.titleLarge
                            3 -> MaterialTheme.typography.titleMedium
                            else -> MaterialTheme.typography.bodyLarge
                        }
                        Text(
                            text = renderInline(headingText, codeBackground, linkColor),
                            style = style,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(
                                top = if (level <= 2) 8.dp else 5.dp,
                                bottom = 2.dp
                            )
                        )
                    }

                    bullet != null -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, top = 2.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text(
                                text = renderInline(bullet.groupValues[1].trim(), codeBackground, linkColor),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    numbered != null -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, top = 2.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "${numbered.groupValues[1]}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text(
                                text = renderInline(numbered.groupValues[2].trim(), codeBackground, linkColor),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    quote != null -> {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 3.dp, bottom = 2.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(width = 3.dp, height = 32.dp)
                                ) {}
                                Text(
                                    text = renderInline(quote.groupValues[1], codeBackground, linkColor),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontStyle = FontStyle.Italic
                                )
                            }
                        }
                    }

                    else -> {
                        Text(
                            text = renderInline(rawLine, codeBackground, linkColor),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 2.dp, bottom = 1.dp)
                        )
                    }
                }

                index++
            }
        }
    }
}