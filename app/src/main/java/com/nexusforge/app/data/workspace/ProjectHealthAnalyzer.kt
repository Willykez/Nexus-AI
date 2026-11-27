package com.nexusforge.app.data.workspace

import com.nexusforge.app.data.FileNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ProjectType(val label: String) {
    COMPOSE("Compose"),
    KOTLIN("Kotlin"),
    ANDROID("Android"),
    WEB("Web"),
    PYTHON("Python"),
    GENERAL("Project"),
    EMPTY("Empty")
}

data class LanguageBreakdown(
    val label: String,
    val fileCount: Int,
    val lineCount: Int,
    val colorHex: Long
)

data class ProjectHealthSummary(
    val projectType: ProjectType,
    val totalFiles: Int,
    val totalFolders: Int,
    val totalBytes: Long,
    val totalLinesOfCode: Int,
    val classCount: Int,
    val functionCount: Int,
    val largeFileCount: Int,
    val avgLinesPerFile: Int,
    val healthStatus: String,
    val healthScore: Int,
    val languages: List<LanguageBreakdown>
)

object ProjectHealthAnalyzer {

    private val TEXT_EXTENSIONS = setOf(
        "kt", "kts", "java", "xml", "js", "jsx", "ts", "tsx", "mjs", "cjs",
        "html", "htm", "css", "scss", "sass", "less", "vue", "svelte",
        "py", "json", "md", "txt", "yaml", "yml", "toml", "gradle",
        "properties", "pro", "sh", "bat", "sql", "rs", "go", "c", "cpp", "h", "hpp",
        "swift", "dart", "php", "rb"
    )

    private val CLASS_REGEX = Regex(
        """^\s*(?:@[A-Za-z_]\w*(?:\([^)]*\))?\s+)*(?:(?:public|private|internal|protected|abstract|open|final|sealed|data|enum|annotation|value|inner|static|export|default|declare)\s+)*(?:class|interface|object|struct|enum)\s+[A-Za-z_]\w*""",
        RegexOption.MULTILINE
    )

    private val FUNCTION_REGEX = Regex(
        """^\s*(?:@[A-Za-z_]\w*(?:\([^)]*\))?\s+)*(?:(?:public|private|internal|protected|suspend|inline|override|operator|infix|tailrec|external|export|async|static)\s+)*(?:fun|function|def)\s+[A-Za-z_]\w*""",
        RegexOption.MULTILINE
    )

    private const val LARGE_FILE_LINE_THRESHOLD = 250
    private const val MAX_FILES_TO_ANALYZE = 140
    private const val MAX_FILE_BYTES = 512L * 1024L

    suspend fun detectProjectType(tree: FileNode, engine: WorkspaceEngine? = null): ProjectType =
        withContext(Dispatchers.IO) {
            val files = mutableListOf<FileNode>()
            collectFiles(tree, files)
            if (files.isEmpty()) return@withContext ProjectType.EMPTY

            val extCounts = mutableMapOf<String, Int>()
            var hasAndroidManifest = false
            var hasPackageJson = false
            var hasComposeHintInPath = false
            val kotlinCandidates = mutableListOf<FileNode>()

            for (f in files) {
                val lowerName = f.name.lowercase()
                val lowerPath = f.path.lowercase()
                val ext = lowerName.substringAfterLast('.', "")
                if (ext.isNotBlank()) {
                    extCounts[ext] = (extCounts[ext] ?: 0) + 1
                }
                if (lowerName == "androidmanifest.xml") hasAndroidManifest = true
                if (lowerName == "package.json") hasPackageJson = true
                if (ext == "kt") {
                    kotlinCandidates.add(f)
                    if (lowerName.contains("screen") || lowerName.contains("theme") ||
                        lowerPath.contains("/ui/") || lowerPath.startsWith("ui/")
                    ) {
                        hasComposeHintInPath = true
                    }
                }
            }

            val ktCount = (extCounts["kt"] ?: 0) + (extCounts["kts"] ?: 0)
            val webCount = (extCounts["html"] ?: 0) + (extCounts["htm"] ?: 0) +
                (extCounts["tsx"] ?: 0) + (extCounts["jsx"] ?: 0) +
                (extCounts["ts"] ?: 0) + (extCounts["js"] ?: 0) +
                (extCounts["css"] ?: 0) + (extCounts["scss"] ?: 0) +
                (extCounts["vue"] ?: 0) + (extCounts["svelte"] ?: 0)
            val pyCount = extCounts["py"] ?: 0
            val javaCount = extCounts["java"] ?: 0

            if (ktCount > 0 && ktCount >= webCount && ktCount >= pyCount) {
                if (hasComposeHintInPath) return@withContext ProjectType.COMPOSE
                if (engine != null) {
                    val sample = kotlinCandidates.take(4)
                    for (node in sample) {
                        val snippet = runCatching { engine.readFile(node.path) }.getOrNull() ?: continue
                        if (snippet.contains("androidx.compose") || snippet.contains("@Composable")) {
                            return@withContext ProjectType.COMPOSE
                        }
                    }
                }
                return@withContext ProjectType.KOTLIN
            }

            if (webCount > 0 || hasPackageJson) {
                if (webCount >= pyCount && webCount >= javaCount) return@withContext ProjectType.WEB
            }

            if (pyCount > 0 && pyCount >= javaCount) {
                return@withContext ProjectType.PYTHON
            }

            if (hasAndroidManifest || javaCount > 0) {
                return@withContext ProjectType.ANDROID
            }

            ProjectType.GENERAL
        }

    suspend fun analyzeHealth(tree: FileNode, engine: WorkspaceEngine): ProjectHealthSummary =
        withContext(Dispatchers.IO) {
            val files = mutableListOf<FileNode>()
            val folders = countFolders(tree)
            collectFiles(tree, files)

            if (files.isEmpty()) {
                return@withContext ProjectHealthSummary(
                    projectType = ProjectType.EMPTY,
                    totalFiles = 0,
                    totalFolders = folders,
                    totalBytes = 0L,
                    totalLinesOfCode = 0,
                    classCount = 0,
                    functionCount = 0,
                    largeFileCount = 0,
                    avgLinesPerFile = 0,
                    healthStatus = "Empty",
                    healthScore = 100,
                    languages = emptyList()
                )
            }

            val totalBytes = files.sumOf { it.sizeBytes }
            var totalLines = 0
            var classCount = 0
            var functionCount = 0
            var largeFiles = 0
            var rootLooseFiles = 0
            var detectedCompose = false

            val langFileCounts = linkedMapOf<String, Int>()
            val langLineCounts = linkedMapOf<String, Int>()

            for (file in files.take(MAX_FILES_TO_ANALYZE)) {
                if (!file.path.contains('/')) rootLooseFiles++
                val ext = file.name.substringAfterLast('.', "").lowercase()
                val bucket = languageBucketFor(ext, file.name)
                langFileCounts[bucket] = (langFileCounts[bucket] ?: 0) + 1

                if (ext in TEXT_EXTENSIONS && file.sizeBytes <= MAX_FILE_BYTES) {
                    val content = runCatching { engine.readFile(file.path) }.getOrNull()
                    if (content != null) {
                        val lines = if (content.isEmpty()) 0 else content.count { it == '\n' } + 1
                        totalLines += lines
                        langLineCounts[bucket] = (langLineCounts[bucket] ?: 0) + lines
                        if (lines > LARGE_FILE_LINE_THRESHOLD) {
                            largeFiles++
                        }
                        if (ext in CODE_DECLARATION_EXTENSIONS) {
                            classCount += CLASS_REGEX.findAll(content).count()
                            functionCount += FUNCTION_REGEX.findAll(content).count()
                            if (!detectedCompose && (content.contains("@Composable") || content.contains("androidx.compose"))) {
                                detectedCompose = true
                            }
                        }
                    }
                }
            }

            val baseType = detectProjectType(tree, engine = null)
            val resolvedType = if (detectedCompose && (baseType == ProjectType.KOTLIN || baseType == ProjectType.ANDROID)) {
                ProjectType.COMPOSE
            } else {
                baseType
            }

            val avgLines = if (files.isNotEmpty() && totalLines > 0) totalLines / files.size else 0
            var score = 100
            score -= (largeFiles * 14).coerceAtMost(42)
            if (avgLines > 220) score -= 12
            if (files.size >= 8 && folders == 0) score -= 18
            else if (rootLooseFiles > 6) score -= 8
            score = score.coerceIn(25, 100)

            val status = when {
                files.size <= 2 -> "Getting Started"
                largeFiles >= 2 || score < 70 -> "Needs Split"
                score >= 88 -> "Healthy"
                else -> "Moderate"
            }

            val breakdown = langFileCounts.entries
                .sortedByDescending { it.value }
                .map { (label, count) ->
                    LanguageBreakdown(
                        label = label,
                        fileCount = count,
                        lineCount = langLineCounts[label] ?: 0,
                        colorHex = colorForBucket(label)
                    )
                }

            ProjectHealthSummary(
                projectType = resolvedType,
                totalFiles = files.size,
                totalFolders = folders,
                totalBytes = totalBytes,
                totalLinesOfCode = totalLines,
                classCount = classCount,
                functionCount = functionCount,
                largeFileCount = largeFiles,
                avgLinesPerFile = avgLines,
                healthStatus = status,
                healthScore = score,
                languages = breakdown
            )
        }

    private val CODE_DECLARATION_EXTENSIONS = setOf(
        "kt", "kts", "java", "ts", "tsx", "js", "jsx", "py", "swift", "dart", "go", "rs", "c", "cpp"
    )

    private fun languageBucketFor(ext: String, fileName: String): String = when (ext) {
        "kt", "kts" -> "Kotlin"
        "java" -> "Java"
        "ts", "tsx", "js", "jsx", "mjs" -> "JS/TS"
        "html", "htm", "css", "scss", "vue", "svelte" -> "Web UI"
        "py" -> "Python"
        "xml" -> "XML"
        "json", "yaml", "yml", "toml", "properties" -> "Config"
        "md", "txt" -> "Docs"
        else -> if (fileName.equals("Dockerfile", ignoreCase = true)) "Config" else "Other"
    }

    private fun colorForBucket(label: String): Long = when (label) {
        "Kotlin" -> 0xFFA855F7L
        "Java" -> 0xFFF97316L
        "JS/TS" -> 0xFF38BDF8L
        "Web UI" -> 0xFF10B981L
        "Python" -> 0xFFF59E0BL
        "XML" -> 0xFF22C55EL
        "Config" -> 0xFF64748BL
        "Docs" -> 0xFF94A3B8L
        else -> 0xFF71717AL
    }

    private fun collectFiles(node: FileNode, acc: MutableList<FileNode>) {
        if (!node.isDirectory && node.path.isNotBlank()) {
            acc.add(node)
        } else {
            for (child in node.children) collectFiles(child, acc)
        }
    }

    private fun countFolders(node: FileNode): Int {
        var count = if (node.isDirectory && node.path.isNotBlank()) 1 else 0
        for (child in node.children) {
            if (child.isDirectory) count += countFolders(child)
        }
        return count
    }
}
