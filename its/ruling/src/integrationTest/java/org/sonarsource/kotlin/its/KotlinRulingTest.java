/*
 * SonarSource Kotlin
 * Copyright (C) SonarSource Sàrl
 * mailto:info AT sonarsource DOT com
 *
 * You can redistribute and/or modify this program under the terms of
 * the Sonar Source-Available License Version 1, as published by SonarSource Sàrl.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the Sonar Source-Available License for more details.
 *
 * You should have received a copy of the Sonar Source-Available License
 * along with this program; if not, see https://sonarsource.com/license/ssal/
 */
package org.sonarsource.kotlin.its;

import com.sonar.orchestrator.locator.FileLocation;
import com.sonar.orchestrator.locator.MavenLocation;
import com.sonarsource.scanner.integrationtester.dsl.EngineVersion;
import com.sonarsource.scanner.integrationtester.dsl.Log;
import com.sonarsource.scanner.integrationtester.dsl.ScannerInput;
import com.sonarsource.scanner.integrationtester.dsl.SonarProjectContext;
import com.sonarsource.scanner.integrationtester.dsl.SonarServerContext;
import com.sonarsource.scanner.integrationtester.runner.ScannerRunner;
import com.sonarsource.scanner.integrationtester.runner.ScannerRunnerConfig;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ruling test running the analyzer through the sonar-scanner-integration-tester (SIT) instead of the orchestrator:
 * the scanner engine runs in-process against a mock server, so no SonarQube server and no license are needed.
 * LITS runs in the scanner and compares issues against the golden files under {@code src/test/resources/expected}.
 * <p>
 * {@code test_kotlin_language_server} is not ported here: it needs a real Gradle build to supply the Java
 * classpath and its golden files are project-dir-relative. It stays on the orchestrator in {@code :its:sq-integration}.
 */
class KotlinRulingTest {

  private static final String LANGUAGE_KEY = "kotlin";

  private static final String REPO_KEY = "kotlin";

  /** Analyses run against {@code its/}: golden component keys are {@code <projectKey>:sources/source-projects/kotlin/<corpus>/...}. */
  private static final Path BASE_DIRECTORY = new File("..").toPath().toAbsolutePath().normalize();

  private static final Path EXPECTED_ROOT = new File("src/test/resources/expected").toPath();

  private static final Path ACTUAL_ROOT = new File("build/actual").toPath();

  private static final boolean REPORT_ALL = "true".equals(System.getProperty("reportAll"));

  private static final String HEADER_FORMAT = "/\\*\n \\* Copyright \\d{4}-\\d{4} JetBrains s\\.r\\.o\\.";

  private static final Path KOTLIN_PLUGIN_LOCATION = FileLocation.byWildcardFilename(
    new File("../../sonar-kotlin-plugin/build/libs"), "sonar-kotlin-plugin.jar")
    .getFile().toPath();

  private static SonarServerContext serverContext;

  @BeforeAll
  static void setUp() {
    var activeRules = RulingRules.nativeRules(KOTLIN_PLUGIN_LOCATION, LANGUAGE_KEY, Map.of(
      "S1451", Map.of(
        "headerFormat", HEADER_FORMAT,
        "isRegularExpression", "true")));

    serverContext = SonarServerContext.builder()
      .withProduct(SonarServerContext.Product.SERVER)
      .withServerEdition(SonarServerContext.ServerEdition.ENTERPRISE)
      .withEngineVersion(EngineVersion.latestRelease())
      // SIT's mock server indexes files by statically declared suffixes; the plugin's own KotlinLanguage extension
      // does not make the engine index .kt/.kts files by itself.
      .withLanguage(LANGUAGE_KEY, "Kotlin", ".kt,.kts")
      .withPlugin(KOTLIN_PLUGIN_LOCATION)
      .withPlugin(MavenLocation.of("org.sonarsource.sonar-lits-plugin", "sonar-lits-plugin", "0.13.0.16223"))
      .withProjectContext(SonarProjectContext.builder().withActiveRules(activeRules).build())
      .build();
  }

  @AfterAll
  static void tearDown() {
    ScannerRunner.closeAllClassLoaders();
  }

  @Test
  @EnabledIfEnvironmentVariable(named = "KOTLIN_COMPILER_IT_ENABLED", matches = "true")
  void test_kotlin_compiler() throws IOException {
    List<String> exclusions = List.of(
      "**/testData/**/*",
      "sources/source-projects/kotlin/kotlin/compiler/daemon/src/org/jetbrains/kotlin/daemon/CompileServiceImpl.kt",
      "sources/source-projects/kotlin/kotlin/compiler/psi/src/org/jetbrains/kotlin/psi/psiUtil/ktPsiUtil.kt",
      "sources/source-projects/kotlin/kotlin/compiler/psi/src/org/jetbrains/kotlin/psi/psiUtil/psiUtils.kt",
      "sources/source-projects/kotlin/kotlin/j2k/src/org/jetbrains/kotlin/j2k/ast/Statements.kt",
      "sources/source-projects/kotlin/kotlin/libraries/stdlib/js/src/org.w3c/org.w3c.dom.kt",
      "sources/source-projects/kotlin/kotlin/libraries/stdlib/js/src/org.w3c/org.khronos.webgl.kt"
    );
    analyzeAndAssertDifferences("kotlin", Map.of(
      "sonar.inclusions", "sources/source-projects/kotlin/kotlin/**/*.kt",
      "sonar.exclusions", String.join(",", exclusions)));
  }

  @Test
  void test_resources_sources() throws IOException {
    analyzeAndAssertDifferences("test-resources-sources", Map.of(
      "sonar.inclusions", "ruling/src/integrationTest/resources/sources/kotlin/**/*.kt",
      "sonar.java.libraries", System.getProperty("gradle.main.compile.classpath").replace(File.pathSeparatorChar, ',')
    ));
  }

  @Test
  void test_kotlin_android() throws IOException {
    analyzeAndAssertDifferences("android-architecture-components", Map.of(
      "sonar.inclusions", "sources/source-projects/kotlin/android-architecture-components/**/*.kt",
      "sonar.exclusions", "**/testData/**/*"
    ));
  }

  @Test
  void test_kotlin_corda() throws IOException {
    analyzeAndAssertDifferences("corda", Map.of(
      "sonar.inclusions", "sources/source-projects/kotlin/corda/**/*.kt",
      "sonar.exclusions", "**/testData/**/*"
    ));
  }

  @Test
  void test_kotlin_intellij_rust() throws IOException {
    analyzeAndAssertDifferences("intellij-rust", Map.of(
      "sonar.inclusions", "sources/source-projects/kotlin/intellij-rust/**/*.kt",
      "sonar.exclusions", "**/testData/**/*"
    ));
  }

  @Test
  void test_kotlin_okio() throws IOException {
    analyzeAndAssertDifferences("okio", Map.of(
      "sonar.inclusions", "sources/source-projects/kotlin/okio/**/*.kt",
      "sonar.exclusions", "**/testData/**/*"));
  }

  private void analyzeAndAssertDifferences(String projectName, Map<String, String> additionalProperties) throws IOException {
    String projectKey = REPO_KEY + "-" + projectName + "-project";

    Map<String, String> properties = new HashMap<>(additionalProperties);
    properties.put("sonar.slang.converter.validation", "log");
    properties.put("sonar.slang.duration.statistics", "true");
    properties.put("sonar.kotlin.performance.measure", "true");
    properties.put("sonar.internal.analysis.failFast", "true");

    Path performanceMeasuresDirectory = Path.of("build", "performance", projectName);
    Files.createDirectories(performanceMeasuresDirectory);
    properties.put("sonar.kotlin.performance.measure.json",
      performanceMeasuresDirectory.resolve("sonar.kotlin.performance.measure.json").toString());

    Path expectedDir = EXPECTED_ROOT.resolve(projectKey).toAbsolutePath().normalize();
    if (REPORT_ALL) {
      expectedDir = Path.of("build", "empty", projectKey).toAbsolutePath().normalize();
      Files.createDirectories(expectedDir);
    }
    Path actualDir = ACTUAL_ROOT.resolve(projectKey).toAbsolutePath().normalize();
    Files.createDirectories(actualDir);
    Path differencesFile = Path.of("build", projectKey + "-differences").toAbsolutePath().normalize();
    properties.put("sonar.lits.dump.old", expectedDir.toString());
    properties.put("sonar.lits.dump.new", actualDir.toString());
    properties.put("sonar.lits.differences", differencesFile.toString());

    var input = ScannerInput.create(projectKey, BASE_DIRECTORY)
      .withSourceDirs(".")
      .withSourceEncoding("utf-8")
      .withScmDisabled()
      .withCpdExclusionForAllFiles()
      .withScannerProperties(properties)
      .build();

    var result = ScannerRunner.run(serverContext, input, ScannerRunnerConfig.builder().build());

    var errorLogs = result.logOutput().stream()
      .filter(log -> log.level() == Log.Level.ERROR)
      .map(log -> log.message() + (log.stacktrace() != null ? "\n" + log.stacktrace() : ""))
      .reduce("", (a, b) -> a + "\n" + b);
    assertThat(result.exitCode()).describedAs("Scanner should succeed. Errors:%s", errorLogs).isZero();

    String differences = Files.readString(differencesFile);
    if (!differences.isEmpty()) {
      writeEmptyReportsForMissingRules(EXPECTED_ROOT.resolve(projectKey), actualDir);
    }
    assertThat(differences).isEmpty();
  }

  private static void writeEmptyReportsForMissingRules(Path expectedDir, Path actualDir) throws IOException {
    try (Stream<Path> expectedFiles = Files.list(expectedDir)) {
      for (Path expectedFile : expectedFiles.filter(Files::isRegularFile).toList()) {
        String name = expectedFile.getFileName().toString();
        if (!name.endsWith(".sarif")) {
          continue;
        }
        Path actualFile = actualDir.resolve(name);
        if (!Files.exists(actualFile)) {
          Files.writeString(actualFile, """
            {
              "$schema": "https://json.schemastore.org/sarif-2.1.0.json",
              "version": "2.1.0",
              "runs": [{"tool": {"driver": {"name": "LITS"}}, "results": []}]
            }
            """);
        }
      }
    }
  }
}
