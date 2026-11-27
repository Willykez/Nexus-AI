package com.nexusforge.app.data.workspace

enum class ProjectTemplate(
    val id: String,
    val label: String,
    val description: String,
    val projectType: ProjectType,
    val previewFiles: List<String>
) {
    EMPTY(
        id = "empty",
        label = "Empty Folder",
        description = "Start clean with a blank workspace",
        projectType = ProjectType.EMPTY,
        previewFiles = emptyList()
    ),
    COMPOSE_APP(
        id = "compose_app",
        label = "Compose App",
        description = "Android Jetpack Compose + Material 3 starter",
        projectType = ProjectType.COMPOSE,
        previewFiles = listOf(
            "README.md",
            "app/build.gradle.kts",
            "app/src/main/AndroidManifest.xml",
            "app/src/main/java/com/example/app/MainActivity.kt",
            "app/src/main/java/com/example/app/ui/theme/Theme.kt",
            "app/src/main/java/com/example/app/ui/screens/HomeScreen.kt"
        )
    ),
    KOTLIN_LIBRARY(
        id = "kotlin_library",
        label = "Kotlin Library",
        description = "Modular Kotlin package with Core, Result & unit test",
        projectType = ProjectType.KOTLIN,
        previewFiles = listOf(
            "README.md",
            "build.gradle.kts",
            "src/main/kotlin/lib/Core.kt",
            "src/main/kotlin/lib/Result.kt",
            "src/test/kotlin/lib/CoreTest.kt"
        )
    ),
    WEB_APP(
        id = "web_app",
        label = "Web App",
        description = "Responsive HTML5, CSS & vanilla ES6 starter",
        projectType = ProjectType.WEB,
        previewFiles = listOf(
            "README.md",
            "package.json",
            "index.html",
            "styles/main.css",
            "scripts/app.js"
        )
    ),
    PYTHON_CLI(
        id = "python_cli",
        label = "Python CLI",
        description = "Structured Python package with tests & requirements",
        projectType = ProjectType.PYTHON,
        previewFiles = listOf(
            "README.md",
            "requirements.txt",
            "src/__init__.py",
            "src/main.py",
            "tests/test_main.py"
        )
    );

    fun scaffoldFiles(projectName: String): Map<String, String> {
        val cleanName = projectName.trim().ifBlank { "My Project" }
        val slug = cleanName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "my-project" }
        val pkgSegment = slug.replace("-", "").take(16).ifBlank { "app" }

        return when (this) {
            EMPTY -> emptyMap()
            COMPOSE_APP -> mapOf(
                "README.md" to """
                    # $cleanName

                    Android Jetpack Compose & Material 3 starter project.

                    ## Structure
                    - `app/src/main/java/com/example/$pkgSegment/MainActivity.kt`
                    - `app/src/main/java/com/example/$pkgSegment/ui/theme/Theme.kt`
                    - `app/src/main/java/com/example/$pkgSegment/ui/screens/HomeScreen.kt`
                """.trimIndent() + "\n",
                "app/build.gradle.kts" to """
                    plugins {
                        id("com.android.application")
                        id("org.jetbrains.kotlin.android")
                    }

                    android {
                        namespace = "com.example.$pkgSegment"
                        compileSdk = 34

                        defaultConfig {
                            applicationId = "com.example.$pkgSegment"
                            minSdk = 26
                            targetSdk = 34
                            versionCode = 1
                            versionName = "1.0"
                        }

                        buildFeatures {
                            compose = true
                        }
                        composeOptions {
                            kotlinCompilerExtensionVersion = "1.5.14"
                        }
                    }

                    dependencies {
                        implementation(platform("androidx.compose:compose-bom:2024.06.00"))
                        implementation("androidx.activity:activity-compose:1.9.1")
                        implementation("androidx.compose.material3:material3")
                        implementation("androidx.compose.ui:ui-tooling-preview")
                    }
                """.trimIndent() + "\n",
                "app/src/main/AndroidManifest.xml" to """
                    <?xml version="1.0" encoding="utf-8"?>
                    <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                        <application
                            android:label="$cleanName"
                            android:theme="@android:style/Theme.Material.Light.NoActionBar">
                            <activity
                                android:name=".MainActivity"
                                android:exported="true">
                                <intent-filter>
                                    <action android:name="android.intent.action.MAIN" />
                                    <category android:name="android.intent.category.LAUNCHER" />
                                </intent-filter>
                            </activity>
                        </application>
                    </manifest>
                """.trimIndent() + "\n",
                "app/src/main/java/com/example/$pkgSegment/MainActivity.kt" to """
                    package com.example.$pkgSegment

                    import android.os.Bundle
                    import androidx.activity.ComponentActivity
                    import androidx.activity.compose.setContent
                    import androidx.activity.enableEdgeToEdge
                    import com.example.$pkgSegment.ui.screens.HomeScreen
                    import com.example.$pkgSegment.ui.theme.AppTheme

                    class MainActivity : ComponentActivity() {
                        override fun onCreate(savedInstanceState: Bundle?) {
                            super.onCreate(savedInstanceState)
                            enableEdgeToEdge()
                            setContent {
                                AppTheme {
                                    HomeScreen(title = "$cleanName")
                                }
                            }
                        }
                    }
                """.trimIndent() + "\n",
                "app/src/main/java/com/example/$pkgSegment/ui/theme/Theme.kt" to """
                    package com.example.$pkgSegment.ui.theme

                    import androidx.compose.foundation.isSystemInDarkTheme
                    import androidx.compose.material3.MaterialTheme
                    import androidx.compose.material3.darkColorScheme
                    import androidx.compose.material3.lightColorScheme
                    import androidx.compose.runtime.Composable
                    import androidx.compose.ui.graphics.Color

                    private val DarkColors = darkColorScheme(
                        primary = Color(0xFF38BDF8),
                        background = Color(0xFF09090B),
                        surface = Color(0xFF16181D)
                    )

                    private val LightColors = lightColorScheme(
                        primary = Color(0xFF0284C7),
                        background = Color(0xFFFAFAFA),
                        surface = Color(0xFFFFFFFF)
                    )

                    @Composable
                    fun AppTheme(
                        darkTheme: Boolean = isSystemInDarkTheme(),
                        content: @Composable () -> Unit
                    ) {
                        MaterialTheme(
                            colorScheme = if (darkTheme) DarkColors else LightColors,
                            content = content
                        )
                    }
                """.trimIndent() + "\n",
                "app/src/main/java/com/example/$pkgSegment/ui/screens/HomeScreen.kt" to """
                    package com.example.$pkgSegment.ui.screens

                    import androidx.compose.foundation.layout.Arrangement
                    import androidx.compose.foundation.layout.Column
                    import androidx.compose.foundation.layout.fillMaxSize
                    import androidx.compose.foundation.layout.padding
                    import androidx.compose.material3.Button
                    import androidx.compose.material3.MaterialTheme
                    import androidx.compose.material3.Scaffold
                    import androidx.compose.material3.Text
                    import androidx.compose.runtime.Composable
                    import androidx.compose.runtime.getValue
                    import androidx.compose.runtime.mutableIntStateOf
                    import androidx.compose.runtime.remember
                    import androidx.compose.runtime.setValue
                    import androidx.compose.ui.Alignment
                    import androidx.compose.ui.Modifier
                    import androidx.compose.ui.unit.dp

                    @Composable
                    fun HomeScreen(title: String) {
                        var count by remember { mutableIntStateOf(0) }
                        Scaffold { padding ->
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(padding)
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(text = title, style = MaterialTheme.typography.headlineMedium)
                                Text(text = "Tapped ${'$'}count times", style = MaterialTheme.typography.bodyLarge)
                                Button(onClick = { count++ }) {
                                    Text("Increment")
                                }
                            }
                        }
                    }
                """.trimIndent() + "\n"
            )
            KOTLIN_LIBRARY -> mapOf(
                "README.md" to """
                    # $cleanName

                    A modular Kotlin library starter with typed results and unit tests.
                """.trimIndent() + "\n",
                "build.gradle.kts" to """
                    plugins {
                        kotlin("jvm") version "1.9.24"
                    }

                    group = "com.example.$pkgSegment"
                    version = "0.1.0"

                    repositories {
                        mavenCentral()
                    }

                    dependencies {
                        testImplementation(kotlin("test"))
                    }

                    tasks.test {
                        useJUnitPlatform()
                    }
                """.trimIndent() + "\n",
                "src/main/kotlin/lib/Core.kt" to """
                    package com.example.$pkgSegment

                    class ${pkgSegment.replaceFirstChar { it.uppercase() }}Service(private val prefix: String = "$cleanName") {
                        fun greet(target: String): AppResult<String> {
                            val trimmed = target.trim()
                            if (trimmed.isEmpty()) {
                                return AppResult.Failure(IllegalArgumentException("Target must not be blank"))
                            }
                            return AppResult.Success("${'$'}prefix: Hello, ${'$'}trimmed!")
                        }
                    }
                """.trimIndent() + "\n",
                "src/main/kotlin/lib/Result.kt" to """
                    package com.example.$pkgSegment

                    sealed interface AppResult<out T> {
                        data class Success<T>(val value: T) : AppResult<T>
                        data class Failure(val error: Throwable) : AppResult<Nothing>
                    }
                """.trimIndent() + "\n",
                "src/test/kotlin/lib/CoreTest.kt" to """
                    package com.example.$pkgSegment

                    import kotlin.test.Test
                    import kotlin.test.assertTrue

                    class CoreTest {
                        @Test
                        fun greetReturnsSuccessForValidInput() {
                            val service = ${pkgSegment.replaceFirstChar { it.uppercase() }}Service()
                            assertTrue(service.greet("World") is AppResult.Success)
                        }
                    }
                """.trimIndent() + "\n"
            )
            WEB_APP -> mapOf(
                "README.md" to """
                    # $cleanName

                    Lightweight modern web application starter.
                """.trimIndent() + "\n",
                "package.json" to """
                    {
                      "name": "$slug",
                      "version": "1.0.0",
                      "private": true,
                      "description": "$cleanName web starter",
                      "scripts": {
                        "dev": "npx serve ."
                      }
                    }
                """.trimIndent() + "\n",
                "index.html" to """
                    <!DOCTYPE html>
                    <html lang="en">
                    <head>
                      <meta charset="UTF-8" />
                      <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                      <title>$cleanName</title>
                      <link rel="stylesheet" href="styles/main.css" />
                    </head>
                    <body>
                      <main class="shell">
                        <h1>$cleanName</h1>
                        <p id="status">Ready to build.</p>
                        <button id="actionBtn" type="button">Run Action</button>
                      </main>
                      <script src="scripts/app.js"></script>
                    </body>
                    </html>
                """.trimIndent() + "\n",
                "styles/main.css" to """
                    :root {
                      --bg: #09090b;
                      --surface: #16181d;
                      --accent: #10b981;
                      --text: #f4f4f5;
                    }

                    * { box-sizing: border-box; }
                    body {
                      margin: 0;
                      min-height: 100vh;
                      display: grid;
                      place-items: center;
                      background: var(--bg);
                      color: var(--text);
                      font-family: system-ui, -apple-system, sans-serif;
                    }
                    .shell {
                      background: var(--surface);
                      border: 1px solid #26282f;
                      border-radius: 16px;
                      padding: 2rem;
                      width: min(90vw, 440px);
                    }
                    button {
                      margin-top: 1rem;
                      padding: 0.7rem 1.2rem;
                      border: 0;
                      border-radius: 10px;
                      background: var(--accent);
                      color: #052e16;
                      font-weight: 600;
                      cursor: pointer;
                    }
                """.trimIndent() + "\n",
                "scripts/app.js" to """
                    const statusEl = document.getElementById("status");
                    const buttonEl = document.getElementById("actionBtn");

                    let clicks = 0;
                    buttonEl?.addEventListener("click", () => {
                      clicks += 1;
                      if (statusEl) {
                        statusEl.textContent = `Action triggered ${'$'}{clicks} time(s).`;
                      }
                    });
                """.trimIndent() + "\n"
            )
            PYTHON_CLI -> mapOf(
                "README.md" to """
                    # $cleanName

                    Python CLI starter package.

                    ```bash
                    python -m src.main
                    ```
                """.trimIndent() + "\n",
                "requirements.txt" to "# Add project dependencies here\n",
                "src/__init__.py" to "\"\"\"$cleanName package.\"\"\"\n",
                "src/main.py" to """
                    import argparse


                    def run(name: str) -> str:
                        return f"[$cleanName] Hello, {name}!"


                    def main() -> None:
                        parser = argparse.ArgumentParser(description="$cleanName CLI")
                        parser.add_argument("--name", default="Developer", help="Target name")
                        args = parser.parse_args()
                        print(run(args.name))


                    if __name__ == "__main__":
                        main()
                """.trimIndent() + "\n",
                "tests/test_main.py" to """
                    from src.main import run


                    def test_run() -> None:
                        assert "Developer" in run("Developer")
                """.trimIndent() + "\n"
            )
        }
    }
}
