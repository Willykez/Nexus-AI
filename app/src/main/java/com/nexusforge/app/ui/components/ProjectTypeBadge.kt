package com.nexusforge.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusforge.app.data.workspace.ProjectType
import com.nexusforge.app.ui.theme.AccentAmber
import com.nexusforge.app.ui.theme.AccentForge
import com.nexusforge.app.ui.theme.MonoFamily
import com.nexusforge.app.ui.theme.SuccessGreen

data class ProjectTypeVisual(
    val color: Color,
    val shortTag: String
)

fun projectTypeVisual(type: ProjectType): ProjectTypeVisual = when (type) {
    ProjectType.COMPOSE -> ProjectTypeVisual(color = Color(0xFF38BDF8), shortTag = "Compose")
    ProjectType.KOTLIN -> ProjectTypeVisual(color = Color(0xFFA855F7), shortTag = "Kotlin")
    ProjectType.ANDROID -> ProjectTypeVisual(color = SuccessGreen, shortTag = "Android")
    ProjectType.WEB -> ProjectTypeVisual(color = Color(0xFF10B981), shortTag = "Web")
    ProjectType.PYTHON -> ProjectTypeVisual(color = AccentAmber, shortTag = "Python")
    ProjectType.GENERAL -> ProjectTypeVisual(color = AccentForge, shortTag = "Project")
    ProjectType.EMPTY -> ProjectTypeVisual(color = Color(0xFF71717A), shortTag = "Empty")
}

/**
 * Distinct custom icon badge per project type (Compose layered prism, Kotlin ribbon, Web globe,
 * Python terminal, Android robot, or Sandbox/Attached folder).
 */
@Composable
fun ProjectTypeIconBadge(
    projectType: ProjectType,
    isAttachedFolder: Boolean = false,
    isActive: Boolean = false,
    containerSize: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val visual = projectTypeVisual(projectType)
    val tint = if (projectType == ProjectType.EMPTY && isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        visual.color
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = tint.copy(alpha = if (isActive) 0.18f else 0.13f),
        border = BorderStroke(
            width = 1.dp,
            color = tint.copy(alpha = if (isActive) 0.50f else 0.28f)
        ),
        modifier = modifier.size(containerSize)
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (projectType) {
                ProjectType.COMPOSE -> ComposeCubeGlyph(tint = tint, modifier = Modifier.size(22.dp))
                ProjectType.KOTLIN -> KotlinRibbonGlyph(tint = tint, modifier = Modifier.size(20.dp))
                ProjectType.WEB -> Icon(
                    imageVector = Icons.Default.Language,
                    contentDescription = "Web project",
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
                ProjectType.PYTHON -> Icon(
                    imageVector = Icons.Default.Terminal,
                    contentDescription = "Python project",
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
                ProjectType.ANDROID -> Icon(
                    imageVector = Icons.Default.Android,
                    contentDescription = "Android project",
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
                ProjectType.GENERAL -> Icon(
                    imageVector = Icons.Default.Code,
                    contentDescription = "Code project",
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
                ProjectType.EMPTY -> Icon(
                    imageVector = if (isAttachedFolder) Icons.Default.FolderOpen else Icons.Default.Folder,
                    contentDescription = "Project folder",
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
fun ProjectTypePill(
    projectType: ProjectType,
    modifier: Modifier = Modifier
) {
    if (projectType == ProjectType.EMPTY) return
    val visual = projectTypeVisual(projectType)
    Surface(
        color = visual.color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, visual.color.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = when (projectType) {
                    ProjectType.COMPOSE -> Icons.Default.Layers
                    ProjectType.WEB -> Icons.Default.Language
                    ProjectType.PYTHON -> Icons.Default.Terminal
                    ProjectType.ANDROID -> Icons.Default.Android
                    else -> Icons.Default.Code
                },
                contentDescription = null,
                tint = visual.color,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = visual.shortTag,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = MonoFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = visual.color
            )
        }
    }
}

/** Custom Jetpack Compose-inspired layered hexagon / prism glyph. */
@Composable
private fun ComposeCubeGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f

        val outer = Path().apply {
            moveTo(cx, h * 0.08f)
            lineTo(w * 0.88f, h * 0.30f)
            lineTo(w * 0.88f, h * 0.70f)
            lineTo(cx, h * 0.92f)
            lineTo(w * 0.12f, h * 0.70f)
            lineTo(w * 0.12f, h * 0.30f)
            close()
        }
        drawPath(
            path = outer,
            color = tint,
            style = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawLine(tint, Offset(cx, cy), Offset(cx, h * 0.92f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        drawLine(tint, Offset(cx, cy), Offset(w * 0.88f, h * 0.30f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        drawLine(tint, Offset(cx, cy), Offset(w * 0.12f, h * 0.30f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        drawCircle(color = tint, radius = w * 0.12f, center = Offset(cx, cy))
    }
}

/** Custom Kotlin-inspired notched K-ribbon glyph. */
@Composable
private fun KotlinRibbonGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val ribbon = Path().apply {
            moveTo(w * 0.12f, h * 0.12f)
            lineTo(w * 0.88f, h * 0.12f)
            lineTo(w * 0.50f, h * 0.50f)
            lineTo(w * 0.88f, h * 0.88f)
            lineTo(w * 0.12f, h * 0.88f)
            close()
        }
        drawPath(
            path = ribbon,
            color = tint.copy(alpha = 0.24f)
        )
        drawPath(
            path = ribbon,
            color = tint,
            style = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
