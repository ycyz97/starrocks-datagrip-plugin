plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.3.0"
    id("org.jetbrains.intellij.platform") version "2.17.0"
    id("org.jetbrains.grammarkit") version "2023.3.0.3"
}

group = "com.github.ycyz.starrocks.datagrip"
version = "2.1.4"

val grammarKitGeneratedRoot = layout.buildDirectory.dir("generated/src/main/java")
val generatedParserGrammar = layout.buildDirectory.file("generated/grammar/starrocks.bnf")
val keywordRegistryGeneratedRoot = layout.buildDirectory.dir("generated/keyword-registry/main/java")
val generatedReservedKeywords = keywordRegistryGeneratedRoot.map {
    it.file("com/github/ycyz/starrocks/datagrip/lang/StarRocksReservedKeywords.java")
}
val generatedOptionalKeywords = keywordRegistryGeneratedRoot.map {
    it.file("com/github/ycyz/starrocks/datagrip/lang/StarRocksOptionalKeywords.java")
}
val generatedKeywordCatalog = keywordRegistryGeneratedRoot.map {
    it.file("com/github/ycyz/starrocks/datagrip/lang/StarRocksKeywordCatalog.java")
}
val localIntellijPlatformPath = providers.gradleProperty("intellijPlatformLocalPath").orNull
val intellijPlatformVersion = providers.gradleProperty("intellijPlatformVersion").orElse("2026.2.6.1")
val starRocksFunctionHelpSource = layout.projectDirectory.dir("src/main/functionHelp")
val starRocksFunctionHelpZip = tasks.register<org.gradle.api.tasks.bundling.Zip>("packageStarRocksFunctionHelp") {
    group = "build"
    description = "Packages StarRocks built-in function documentation for DataGrip quick documentation."
    archiveFileName.set("starrocks-help.zip")
    destinationDirectory.set(layout.buildDirectory.dir("generated/starrocks-help"))
    from(starRocksFunctionHelpSource.dir("functions")) {
        into("functions")
    }
}

fun readStarRocksKeywordSets(source: String): Pair<Set<String>, Set<String>> {
    val reserved = sortedSetOf<String>()
    val optional = sortedSetOf<String>()
    var target: MutableSet<String>? = null
    source.lineSequence().forEachIndexed { index, rawLine ->
        val line = rawLine.trim()
        when {
            line.isEmpty() || line.startsWith("#") -> Unit
            line == "[reserved]" -> target = reserved
            line == "[optional]" -> target = optional
            line.startsWith("[") -> error("Unknown keyword section at line ${index + 1}: $line")
            else -> {
                check(Regex("[A-Z][A-Z0-9_]*").matches(line)) {
                    "Invalid StarRocks keyword at line ${index + 1}: $line"
                }
                val section = target ?: error("Keyword declared before a section at line ${index + 1}: $line")
                check(section.add(line)) { "Duplicate StarRocks keyword in section at line ${index + 1}: $line" }
            }
        }
    }
    check(reserved.isNotEmpty()) { "The reserved keyword section must not be empty." }
    check(optional.isNotEmpty()) { "The optional keyword section must not be empty." }
    check((reserved intersect optional).isEmpty()) {
        "Reserved and optional StarRocks keyword sets must be disjoint."
    }
    return reserved to optional
}

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

sourceSets {
    named("main") {
        java.srcDir(grammarKitGeneratedRoot)
        java.srcDir(keywordRegistryGeneratedRoot)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.starrocks:starrocks-connector-j:1.1.1")
    testRuntimeOnly(kotlin("stdlib"))

    intellijPlatform {
        if (localIntellijPlatformPath != null) {
            local(localIntellijPlatformPath)
        } else {
            datagrip(intellijPlatformVersion.get())
        }

        // DatabaseTools declares these as bundled runtime dependencies. They are
        // required for loading its extension descriptors in platform tests.
        // DataGrip 2026.2 moved required modules into separate bundled plugins;
        // without their descriptors Database Tools (and SQL PSI) is disabled.
        bundledPlugin("com.intellij.modules.json")
        bundledPlugin("com.intellij.platform.images")
        bundledModule("intellij.charts")
        bundledPlugin("intellij.libraries.misc.plugin")
        bundledPlugin("intellij.grid.core.plugin")
        bundledPlugin("intellij.execution.serviceView.plugin")
        bundledPlugin("intellij.structureView.plugin")
        bundledPlugin("intellij.structuralSearch.plugin")
        bundledPlugin("intellij.testRunner.plugin")
        bundledPlugin("intellij.navbar.plugin")
        bundledPlugin("intellij.grid.plugin")
        bundledPlugin("com.intellij.database")
        testFramework(org.jetbrains.intellij.platform.gradle.TestFrameworkType.Platform)
    }
}

intellijPlatform {
    pluginConfiguration {
        ideaVersion {
            sinceBuild = "262.11879.100"
        }
    }
    pluginVerification {
        ides {
            create("DB", intellijPlatformVersion.get())
        }
    }
}

tasks {
    named<ProcessResources>("processResources") {
        dependsOn(starRocksFunctionHelpZip)
        from(starRocksFunctionHelpSource.dir("zh")) {
            into("help/zh")
        }
        from(starRocksFunctionHelpZip) {
            into("help")
        }
    }

    register("validateStarRocksFunctionHelp") {
        group = "verification"
        description = "Validates the StarRocks built-in function documentation catalog."

        val functionsXmlFile = layout.projectDirectory.file(
            "src/main/resources/com/github/ycyz/starrocks/datagrip/dialect/functions.xml"
        )
        val requiredFunctions = Regex("<name>([^<]+)</name>")
            .findAll(functionsXmlFile.asFile.readText())
            .map { it.groupValues[1].trim().lowercase() }
            .distinct()
            .toList()
        inputs.file(functionsXmlFile)
        inputs.dir(starRocksFunctionHelpSource)

        doLast {
            check(starRocksFunctionHelpSource.asFile.isDirectory) {
                "Missing StarRocks function help source directory: ${starRocksFunctionHelpSource.asFile}"
            }
            for (language in listOf("", "zh/")) requiredFunctions.forEach { function ->
                val file = starRocksFunctionHelpSource.file("${language}functions/$function.html").asFile
                check(file.isFile) { "Missing StarRocks function help: ${file.relativeTo(projectDir)}" }
                val content = file.readText()
                if (language == "zh/") check("lang=\"zh-CN\"" in content && Regex("[\\u4e00-\\u9fff]").containsMatchIn(content)) {
                    "Chinese function help must contain Chinese text: ${file.relativeTo(projectDir)}"
                }
                check("<h2>$function</h2>" in content) {
                    "Function help must have its own function heading: ${file.relativeTo(projectDir)}"
                }
                check(Regex("\\b${Regex.escape(function)}\\s*\\(", RegexOption.IGNORE_CASE).containsMatchIn(content)) {
                    "Function help must include its own callable syntax: ${file.relativeTo(projectDir)}"
                }
                check("<title>$function</title>" in content) {
                    "Function help title must match $function: ${file.relativeTo(projectDir)}"
                }
                check("<pre><code>" in content) {
                    "Function help must include a SQL example: ${file.relativeTo(projectDir)}"
                }
                if (function == "schema") check(
                    "<h2>schema</h2>" in content && "SCHEMA()" in content && "FILES(" !in content &&
                        "utility-functions/database.md" in content
                ) {
                    "SCHEMA help must describe the current database function: ${file.relativeTo(projectDir)}"
                }
            }
        }
    }

    withType<JavaCompile> {
        sourceCompatibility = "17"
        targetCompatibility = "17"
    }
    withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    register("validateGrammarSources") {
        group = "verification"
        description = "Validates StarRocks JFlex and Grammar-Kit grammar source assets."

        val flexFile = layout.projectDirectory.file("grammar/starrocks.flex")
        val bnfFile = layout.projectDirectory.file("grammar/starrocks.bnf")
        val keywordCatalogFile = layout.projectDirectory.file("grammar/starrocks-keywords.txt")
        val elementTypeRegistryFile = layout.projectDirectory.file(
            "src/main/kotlin/com/github/ycyz/starrocks/datagrip/lang/StarRocksElementTypeRegistry.kt"
        )
        inputs.file(flexFile)
        inputs.file(bnfFile)
        inputs.file(keywordCatalogFile)
        inputs.file(elementTypeRegistryFile)

        doLast {
            check(flexFile.asFile.isFile) { "Missing parser lexer grammar: ${flexFile.asFile}" }
            check(bnfFile.asFile.isFile) { "Missing parser grammar: ${bnfFile.asFile}" }

            val flex = flexFile.asFile.readText()
            check("%class _StarRocksParserLexer" in flex) {
                "starrocks.flex must declare the generated parser lexer class."
            }
            check("StarRocksLexer" !in flex) {
                "Parser lexer grammar must not depend on the highlighting lexer."
            }
            listOf("SQL_IDENT", "SQL_STRING_TOKEN", "SQL_INTEGER_TOKEN", "SQL_SEMICOLON").forEach { token ->
                check(token in flex) { "starrocks.flex must map base SQL token $token." }
            }

            val bnf = bnfFile.asFile.readText()
            listOf(
                "script",
                "statement",
                "query_expression",
                "value_expression",
                "type_element",
                "cast_type",
                "table_column_list",
                "analytic_clause"
            ).forEach { rule ->
                check(Regex("""(?m)^(?:private\s+)?$rule\s*::=""").containsMatchIn(bnf)) {
                    "starrocks.bnf must define required entry rule $rule."
                }
            }
            check("pin=" in bnf) { "starrocks.bnf must model pin points explicitly." }
            check("recoverWhile=" in bnf) { "starrocks.bnf must model recovery explicitly." }
            check("STATEMENT_SEGMENT" !in bnf && "statement_tail" !in bnf) {
                "starrocks.bnf must not define broad statement fallback segments."
            }

            val platformGrammarTypes = Regex("""elementType=\"(SQL_[A-Z0-9_]+)\"""")
                .findAll(bnf)
                .map { it.groupValues[1] }
                .toSortedSet()
            val mappedPlatformTypes = Regex(
                """\"(SQL_[A-Z0-9_]+)\"\s*->\s*SqlCompositeElementTypes\."""
            )
                .findAll(elementTypeRegistryFile.asFile.readText())
                .map { it.groupValues[1] }
                .toSet()
            val unmappedPlatformTypes = platformGrammarTypes - mappedPlatformTypes
            check(unmappedPlatformTypes.isEmpty()) {
                "Grammar platform element types missing from StarRocksElementTypeRegistry: " +
                    unmappedPlatformTypes.joinToString()
            }

            val grammarRules = bnf.replace(
                Regex("""(?m)^\s*(elementType|elementTypeFactory|pin|recoverWhile)=.*$"""),
                ""
            )
            val grammarKeywords = Regex("""\"([A-Z][A-Z0-9_]*)\"""")
                .findAll(grammarRules)
                .map { it.groupValues[1] }
                .filterNot { it.startsWith("SQL_") || it.startsWith("STARROCKS_") }
                .toSet()
            val (reservedKeywords, optionalKeywords) = readStarRocksKeywordSets(
                keywordCatalogFile.asFile.readText()
            )
            val catalogKeywords = reservedKeywords + optionalKeywords
            val missingKeywords = grammarKeywords - catalogKeywords
            check(missingKeywords.isEmpty()) {
                "Grammar keywords missing from StarRocksKeywordCatalog: ${missingKeywords.sorted().joinToString()}"
            }

        }
    }

    register("generateStarRocksKeywordRegistries") {
        group = "generation"
        description = "Generates SQL token interfaces from the StarRocks keyword catalog."
        notCompatibleWithConfigurationCache("Generates Java keyword registry sources from the keyword catalog.")

        val keywordCatalog = layout.projectDirectory.file("grammar/starrocks-keywords.txt")

        inputs.file(keywordCatalog)
        outputs.files(generatedReservedKeywords, generatedOptionalKeywords, generatedKeywordCatalog)

        doLast {
            val source = keywordCatalog.asFile.readText()
            val (reserved, optional) = readStarRocksKeywordSets(source)

            fun registrySource(interfaceName: String, keywords: Set<String>): String = buildString {
                appendLine("package com.github.ycyz.starrocks.datagrip.lang;")
                appendLine()
                appendLine("import com.intellij.sql.psi.SqlTokenType;")
                appendLine()
                appendLine("// Generated from grammar/starrocks-keywords.txt. Do not edit manually.")
                appendLine("public interface $interfaceName {")
                keywords.forEach { keyword ->
                    appendLine(
                        "    SqlTokenType STARROCKS_$keyword = StarRocksElementFactory.token(\"$keyword\");"
                    )
                }
                appendLine("}")
            }

            generatedReservedKeywords.get().asFile.apply {
                parentFile.mkdirs()
                writeText(registrySource("StarRocksReservedKeywords", reserved))
            }
            generatedOptionalKeywords.get().asFile.apply {
                parentFile.mkdirs()
                writeText(registrySource("StarRocksOptionalKeywords", optional))
            }
            generatedKeywordCatalog.get().asFile.apply {
                parentFile.mkdirs()
                writeText(buildString {
                    appendLine("package com.github.ycyz.starrocks.datagrip.lang;")
                    appendLine()
                    appendLine("import java.util.Collections;")
                    appendLine("import java.util.LinkedHashSet;")
                    appendLine("import java.util.Locale;")
                    appendLine("import java.util.Set;")
                    appendLine()
                    appendLine("// Generated from grammar/starrocks-keywords.txt. Do not edit manually.")
                    appendLine("public final class StarRocksKeywordCatalog {")
                    appendLine("    public static final Set<String> RESERVED_KEYWORDS = Set.of(")
                    reserved.forEachIndexed { index, keyword ->
                        appendLine("        \"$keyword\"${if (index == reserved.size - 1) "" else ","}")
                    }
                    appendLine("    );")
                    appendLine("    public static final Set<String> OPTIONAL_KEYWORDS = Set.of(")
                    optional.forEachIndexed { index, keyword ->
                        appendLine("        \"$keyword\"${if (index == optional.size - 1) "" else ","}")
                    }
                    appendLine("    );")
                    appendLine("    public static final Set<String> KEYWORDS;")
                    appendLine()
                    appendLine("    static {")
                    appendLine("        LinkedHashSet<String> keywords = new LinkedHashSet<>(RESERVED_KEYWORDS);")
                    appendLine("        keywords.addAll(OPTIONAL_KEYWORDS);")
                    appendLine("        KEYWORDS = Collections.unmodifiableSet(keywords);")
                    appendLine("    }")
                    appendLine()
                    appendLine("    private StarRocksKeywordCatalog() {}")
                    appendLine()
                    appendLine("    public static boolean isKeyword(String text) {")
                    appendLine("        return text != null && KEYWORDS.contains(text.toUpperCase(Locale.ROOT));")
                    appendLine("    }")
                    appendLine()
                    appendLine("    public static boolean isOptionalKeyword(String text) {")
                    appendLine("        return text != null && OPTIONAL_KEYWORDS.contains(text.toUpperCase(Locale.ROOT));")
                    appendLine("    }")
                    appendLine("}")
                })
            }
        }
    }

    register("prepareStarRocksParserGrammar") {
        group = "generation"
        description = "Generates the Grammar-Kit input with tokens derived from the keyword catalog."
        notCompatibleWithConfigurationCache("Generates a Grammar-Kit source file from project inputs.")

        val sourceGrammar = layout.projectDirectory.file("grammar/starrocks.bnf")
        val keywordCatalog = layout.projectDirectory.file("grammar/starrocks-keywords.txt")

        inputs.file(sourceGrammar)
        inputs.file(keywordCatalog)
        outputs.file(generatedParserGrammar)

        doLast {
            val grammar = sourceGrammar.asFile.readText()
            val (reservedKeywords, optionalKeywords) = readStarRocksKeywordSets(
                keywordCatalog.asFile.readText()
            )
            val keywords = (reservedKeywords + optionalKeywords).toSortedSet()
            val tokenDeclarations = buildString {
                append("\n  tokens=[\n")
                append("    SQL_LEFT_PAREN=\"(\"\n")
                append("    SQL_RIGHT_PAREN=\")\"\n")
                append("    SQL_LEFT_BRACKET=\"[\"\n")
                append("    SQL_RIGHT_BRACKET=\"]\"\n")
                append("    SQL_COMMA=\",\"\n")
                append("    SQL_SEMICOLON=\";\"\n")
                append("    SQL_PERIOD=\".\"\n")
                append("    SQL_COLON=\":\"\n")
                append("    SQL_OP_PLUS=\"+\"\n")
                append("    SQL_OP_MINUS=\"-\"\n")
                append("    SQL_ASTERISK=\"*\"\n")
                append("    SQL_OP_DIV=\"/\"\n")
                append("    SQL_OP_MODULO=\"%\"\n")
                append("    SQL_OP_EQ=\"=\"\n")
                append("    SQL_OP_LT=\"<\"\n")
                append("    SQL_OP_GT=\">\"\n")
                append("    SQL_OP_LE=\"<=\"\n")
                append("    SQL_OP_GE=\">=\"\n")
                append("    SQL_OP_NEQ=\"<>\"\n")
                append("    SQL_OP_NEQ2=\"!=\"\n")
                append("    SQL_OP_CONCAT=\"||\"\n")
                append("    SQL_OP_NOT2=\"!\"\n")
                append("    STARROCKS_OP_NULL_SAFE_EQ=\"<=>\"\n")
                append("    STARROCKS_OP_BITWISE_NOT=\"~\"\n")
                append("    STARROCKS_AT_SIGN=\"@\"\n")
                keywords.forEach { keyword -> append("    $keyword=\"$keyword\"\n") }
                append("  ]")
            }
            val marker = "  tokenTypeFactory=\"com.github.ycyz.starrocks.datagrip.lang.StarRocksElementFactory.token\""
            check(marker in grammar) { "Cannot locate token factory in starrocks.bnf." }
            val preparedGrammar = grammar.replaceFirst(marker, marker + tokenDeclarations)
            val target = generatedParserGrammar.get().asFile
            target.parentFile.mkdirs()
            target.writeText(preparedGrammar)
        }
    }

    named<org.jetbrains.grammarkit.tasks.GenerateLexerTask>("generateLexer") {
        group = "generation"
        description = "Generates the StarRocks parser lexer from grammar/starrocks.flex."

        dependsOn("validateGrammarSources")

        val flexFile = layout.projectDirectory.file("grammar/starrocks.flex")
        val generatedLexerDir = layout.buildDirectory.dir(
            "generated/src/main/java/com/github/ycyz/starrocks/datagrip/lang"
        )

        sourceFile.set(flexFile)
        targetOutputDir.set(generatedLexerDir)
        purgeOldFiles.set(true)
    }

    named<org.jetbrains.grammarkit.tasks.GenerateParserTask>("generateParser") {
        group = "generation"
        description = "Generates the StarRocks parser from grammar/starrocks.bnf."

        dependsOn("generateLexer", "prepareStarRocksParserGrammar")

        val generatedRoot = grammarKitGeneratedRoot

        sourceFile.set(generatedParserGrammar)
        targetRootOutputDir.set(generatedRoot)
        pathToParser.set("/com/github/ycyz/starrocks/datagrip/lang/StarRocksGeneratedParser.java")
        pathToPsiRoot.set("/com/github/ycyz/starrocks/datagrip/lang/psi")
        purgeOldFiles.set(true)

        doFirst {
            val generatedLanguageDir = generatedRoot.get().asFile.resolve(
                "com/github/ycyz/starrocks/datagrip/lang"
            )
            generatedLanguageDir.resolve("psi").deleteRecursively()
            generatedLanguageDir.resolve("StarRocksGeneratedParser.java").delete()
            generatedLanguageDir.resolve("StarRocksElementTypes.java").delete()
        }

    }

    named("compileKotlin") {
        dependsOn("generateParser", "generateStarRocksKeywordRegistries")
    }

    named("compileJava") {
        dependsOn("generateLexer", "generateStarRocksKeywordRegistries")
    }

    register("validateStarRocksFixtureManifest") {
        group = "verification"
        description = "Validates StarRocks SQL scenario fixture manifest and documentation."

        val testDataDir = layout.projectDirectory.dir("src/testData/sql")
        val manifestFile = testDataDir.file("scenarios.properties")

        inputs.file(manifestFile)
        inputs.file(testDataDir.file("README.md"))

        doLast {
            val scenarios = manifestFile.asFile.readLines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .map { line ->
                    val parts = line.split("=", limit = 2)
                    check(parts.size == 2) { "Invalid scenario manifest line: $line" }
                    val fileName = parts[0].trim()
                    val metadata = parts[1].split("|", limit = 2)
                    check(metadata.size == 2) { "Invalid scenario metadata for $fileName" }
                    val milestone = metadata[0].trim()
                    val features = metadata[1].split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    Triple(fileName, milestone, features)
                }
            check(scenarios.isNotEmpty()) { "No StarRocks SQL scenarios declared." }

            val expectedFiles = scenarios.map { it.first }
            val missingFiles = expectedFiles.filterNot { testDataDir.file(it).asFile.isFile }
            check(missingFiles.isEmpty()) {
                "Missing StarRocks SQL fixtures: ${missingFiles.joinToString()}"
            }

            val readme = testDataDir.file("README.md").asFile.readText()
            val undocumentedFiles = expectedFiles.filterNot { readme.contains("`$it`") }
            check(undocumentedFiles.isEmpty()) {
                "Missing StarRocks fixture documentation: ${undocumentedFiles.joinToString()}"
            }

            val undocumentedMilestones = scenarios.map { it.second }.distinct().filterNot { readme.contains("`$it`") }
            check(undocumentedMilestones.isEmpty()) {
                "Missing StarRocks rewrite milestone documentation: ${undocumentedMilestones.joinToString()}"
            }

            val undocumentedFeatures = scenarios.flatMap { it.third }.distinct().filterNot { readme.contains("`$it`") }
            check(undocumentedFeatures.isEmpty()) {
                "Missing StarRocks rewrite feature documentation: ${undocumentedFeatures.joinToString()}"
            }
        }
    }

    register<JavaExec>("validateStarRocksScenarios") {
        group = "verification"
        description = "Runs native StarRocks parser and local context scenario checks."

        dependsOn("testClasses")
        classpath = sourceSets["test"].runtimeClasspath + sourceSets["test"].compileClasspath
        mainClass.set("com.github.ycyz.starrocks.datagrip.StarRocksScenarioValidator")
        args(layout.projectDirectory.asFile.absolutePath)
    }

    named("check") {
        dependsOn(
            "validateGrammarSources",
            "validateStarRocksFixtureManifest",
            "validateStarRocksScenarios",
            "validateStarRocksFunctionHelp"
        )
    }
}
