package com.mobilestudio.core

import java.io.File
import java.io.IOException
import java.util.Locale

object FileOps {
    data class Node(val file: File, val depth: Int, val expanded: Boolean)

    data class SearchHit(val file: File, val line: Int, val column: Int, val text: String)

    const val MAX_OPEN_BYTES = 2L * 1024 * 1024

    private val skippedDirs = setOf(".git", "node_modules", "__pycache__", ".gradle", "build", ".idea")

    fun children(dir: File): List<File> {
        val items = dir.listFiles()?.toList() ?: return emptyList()
        return items.sortedWith(
            compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) }
        )
    }

    fun flatten(root: File, expanded: Set<String>): List<Node> {
        val out = ArrayList<Node>()
        fun walk(dir: File, depth: Int) {
            for (child in children(dir)) {
                val open = child.isDirectory && expanded.contains(child.absolutePath)
                out.add(Node(child, depth, open))
                if (open) walk(child, depth + 1)
            }
        }
        walk(root, 0)
        return out
    }

    fun validateName(name: String): String? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> "Name cannot be empty"
            trimmed == "." || trimmed == ".." -> "Invalid name"
            trimmed.contains('/') || trimmed.contains('\u0000') -> "Name cannot contain /"
            trimmed.length > 200 -> "Name is too long"
            else -> null
        }
    }

    fun createFile(parent: File, name: String): Result<File> = runCatching {
        validateName(name)?.let { throw IOException(it) }
        val target = File(parent, name.trim())
        if (target.exists()) throw IOException("${target.name} already exists")
        target.parentFile?.mkdirs()
        if (!target.createNewFile()) throw IOException("Could not create ${target.name}")
        target
    }

    fun createFolder(parent: File, name: String): Result<File> = runCatching {
        validateName(name)?.let { throw IOException(it) }
        val target = File(parent, name.trim())
        if (target.exists()) throw IOException("${target.name} already exists")
        if (!target.mkdirs()) throw IOException("Could not create ${target.name}")
        target
    }

    fun rename(file: File, newName: String): Result<File> = runCatching {
        validateName(newName)?.let { throw IOException(it) }
        val target = File(file.parentFile, newName.trim())
        if (target.exists()) throw IOException("${target.name} already exists")
        if (!file.renameTo(target)) throw IOException("Rename failed")
        target
    }

    fun delete(file: File): Result<Unit> = runCatching {
        if (!file.deleteRecursively()) throw IOException("Could not delete ${file.name}")
    }

    fun isInside(root: File, file: File): Boolean {
        val r = root.canonicalPath
        val f = file.canonicalPath
        return f == r || f.startsWith(r + File.separator)
    }

    fun looksLikeText(file: File): Boolean {
        return runCatching {
            file.inputStream().use { input ->
                val buffer = ByteArray(4096)
                val read = input.read(buffer)
                if (read <= 0) return true
                for (i in 0 until read) if (buffer[i].toInt() == 0) return false
                true
            }
        }.getOrDefault(false)
    }

    fun languageFor(file: File): String {
        val name = file.name.lowercase(Locale.ROOT)
        if (name == "dockerfile") return "dockerfile"
        if (name == "makefile" || name == ".bashrc" || name == ".profile") return "shell"
        return when (name.substringAfterLast('.', "")) {
            "js", "mjs", "cjs" -> "javascript"
            "jsx" -> "jsx"
            "ts", "mts", "cts" -> "typescript"
            "tsx" -> "tsx"
            "py", "pyw", "pyi" -> "python"
            "c", "h" -> "c"
            "cpp", "cc", "cxx", "hpp", "hh", "hxx", "ino" -> "cpp"
            "java" -> "java"
            "kt", "kts" -> "kotlin"
            "cs" -> "csharp"
            "scala", "sc" -> "scala"
            "dart" -> "dart"
            "html", "htm" -> "html"
            "css", "scss" -> "css"
            "json", "jsonc" -> "json"
            "md", "markdown" -> "markdown"
            "xml", "svg", "gradle_xml" -> "xml"
            "rs" -> "rust"
            "sql" -> "sql"
            "yml", "yaml" -> "yaml"
            "go" -> "go"
            "sh", "bash", "zsh" -> "shell"
            "lua" -> "lua"
            "toml" -> "toml"
            "rb" -> "ruby"
            "swift" -> "swift"
            "properties", "ini", "cfg" -> "properties"
            else -> "text"
        }
    }

    fun languageLabel(id: String): String = when (id) {
        "javascript" -> "JavaScript"
        "jsx" -> "JavaScript React"
        "typescript" -> "TypeScript"
        "tsx" -> "TypeScript React"
        "python" -> "Python"
        "cpp" -> "C++"
        "c" -> "C"
        "java" -> "Java"
        "kotlin" -> "Kotlin"
        "csharp" -> "C#"
        "html" -> "HTML"
        "css" -> "CSS"
        "json" -> "JSON"
        "markdown" -> "Markdown"
        "xml" -> "XML"
        "rust" -> "Rust"
        "sql" -> "SQL"
        "yaml" -> "YAML"
        "go" -> "Go"
        "shell" -> "Shell"
        "lua" -> "Lua"
        "toml" -> "TOML"
        "ruby" -> "Ruby"
        "swift" -> "Swift"
        "dockerfile" -> "Dockerfile"
        "properties" -> "Properties"
        "scala" -> "Scala"
        "dart" -> "Dart"
        else -> "Plain Text"
    }

    fun search(
        root: File,
        query: String,
        caseSensitive: Boolean,
        useRegex: Boolean,
        limit: Int = 500,
        isCancelled: () -> Boolean = { false }
    ): Result<List<SearchHit>> = runCatching {
        if (query.isEmpty()) return@runCatching emptyList()
        val regex = if (useRegex) {
            Regex(query, if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE))
        } else {
            Regex(Regex.escape(query), if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE))
        }
        val hits = ArrayList<SearchHit>()
        fun walk(dir: File) {
            if (isCancelled() || hits.size >= limit) return
            val items = dir.listFiles() ?: return
            for (item in items.sortedBy { it.name.lowercase(Locale.ROOT) }) {
                if (isCancelled() || hits.size >= limit) return
                if (item.isDirectory) {
                    if (item.name !in skippedDirs) walk(item)
                } else if (item.length() <= MAX_OPEN_BYTES && looksLikeText(item)) {
                    var lineNumber = 0
                    runCatching {
                        item.bufferedReader().useLines { lines ->
                            for (line in lines) {
                                lineNumber++
                                val match = regex.find(line)
                                if (match != null) {
                                    hits.add(SearchHit(item, lineNumber, match.range.first + 1, line.trim().take(160)))
                                    if (hits.size >= limit) break
                                }
                            }
                        }
                    }
                }
            }
        }
        walk(root)
        hits
    }

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
