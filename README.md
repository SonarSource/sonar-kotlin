<!-- Sonar Marketing hosts these approved brand assets on its Kentico Kontent CDN (assets-eu-01.kc-usercontent.com). Shared URLs are intentional; consult Marketing before replacing them. -->
<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://assets-eu-01.kc-usercontent.com/ef593040-b591-0198-9506-ed88b30bc023/a23fc7ba-23f0-489a-829d-ed88c0748521/Sonar_Logo_Dark%20Backgrounds.svg">
    <img src="https://assets-eu-01.kc-usercontent.com/ef593040-b591-0198-9506-ed88b30bc023/82c13eba-d95c-4bb8-8007-7ce77c14e043/Sonar_Logo_Light%20Backgrounds.svg" alt="Sonar logo" width="400">
  </picture>
</p>

[![Build](https://github.com/SonarSource/sonar-kotlin/actions/workflows/build.yml/badge.svg)](https://github.com/SonarSource/sonar-kotlin/actions/workflows/build.yml) [![Quality gate status](https://sonarcloud.io/api/project_badges/measure?project=SonarSource_sonar-kotlin&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=SonarSource_sonar-kotlin) [![Coverage](https://sonarcloud.io/api/project_badges/measure?project=SonarSource_sonar-kotlin&metric=coverage)](https://sonarcloud.io/summary/new_code?id=SonarSource_sonar-kotlin)

<!-- sonar-marketing:start -->
<!-- Marketing maintains this section. For wording changes, consult the relevant Product Marketing Manager (PMM). Repository CODEOWNERS review accuracy and merge changes. -->

# Code quality and security for Kotlin

This repository contains the SonarQube analyzer for Kotlin. It analyzes Kotlin projects and imports issues from external Kotlin linters (Detekt, ktlint, Android Lint) and test results from Surefire reports.

To learn more about Sonar’s Kotlin analysis, visit the [Sonar website](https://www.sonarsource.com/knowledge/languages/kotlin/).

<!-- sonar-marketing:end -->

Features
--------

* 140+ rules (Kotlin and Kotlin Gradle DSL; including 10+ security rules using semantic)
* Metrics (cognitive complexity, cyclomatic complexity, number of lines etc.)
* Import of [test coverage reports](https://docs.sonarqube.org/display/PLUG/Code+Coverage+by+Unit+Tests+for+Java+Project)
* Import of [external linters](https://docs.sonarqube.org/latest/analysis/external-issues/): Detekt, ktLint, AndroidLint

Useful links
------------

* [Project homepage](https://redirect.sonarsource.com/plugins/kotlin.html)
* [Issue tracking](https://sonarsource.atlassian.net/browse/KOTLIN/)
* [Available rules](https://rules.sonarsource.com/kotlin)
* [Community Forum](https://community.sonarsource.com/)

### Build

#### Requirements

* Java 21

#### Setup

To configure build dependencies, run the following command:

```shell
git submodule update --init -- build-logic/common
```

To always get the latest version of the build logic during git operations, set the following configuration:

```shell
git config submodule.recurse true
```

For more information see [README.md](https://github.com/SonarSource/cloud-native-gradle-modules/blob/master/README.md) of cloud-native-gradle-modules.

#### Build and run Unit Tests:

```shell
./gradlew build dist
```

## Integration Tests

Integration and ruling tests require the source projects submodule:

```shell
git submodule update --init its/sources/source-projects
```

Run ruling tests (uses SIT — no SonarQube server needed):

```shell
./gradlew :its:ruling:integrationTest --info --console=plain --no-daemon
```

Run plugin tests:

```shell
./gradlew :its:plugin:integrationTest --info --console=plain --no-daemon
```

To run a single ruling test method, e.g.:

```shell
./gradlew :its:ruling:integrationTest --info --console=plain --no-daemon --tests "org.sonarsource.kotlin.its.KotlinRulingTest.test_kotlin_corda"
```

### Updating ruling golden files

See [docs/integration-tests.md](docs/integration-tests.md) for the SARIF golden-file procedure, including the `test_kotlin_compiler` and `test_kotlin_language_server` corpora and `-DreportAll=true`.

### Additional sq-integration parameters

The orchestrator-based `:its:sq-integration` tests additionally support:

* `-Dsonar.runtimeVersion=<version>` — override the SonarQube version (default: `DEV`)
* `-DcleanProjects=true` — force a clean build of the analysed projects
* `-DkeepSonarqubeRunning=true` — leave the SonarQube instance running after the analysis
* `-Dsonar.rulingDebugPort=5005` — attach a debugger to the spawned scanner JVM

## Utilities and Developing

### Generating/downloading rule metadata

The Gradle task `ruleApiGenerateRuleKotlin` will download the rule metadata from the [RSPEC repository](https://github.com/SonarSource/rspec/).

For example, execute the following in the project root to fetch the metadata for rule `S42`:

```shell
./gradlew :sonar-kotlin-plugin:ruleApiGenerateRuleKotlin -Prule=S42
```

If fetching from a branch:

```shell
./gradlew :sonar-kotlin-plugin:ruleApiGenerateRuleKotlin -Prule=S4830 -Pbranch=a_branch
```

Alternatively, you can let the tool auto-detect the branch. If you do not provide a branch, it will look at the PRs
open in the RSPEC repository that contain the rule key in their name. If it finds any, you will be presented with a
choice of which branch to fetch the metadata from. Points to note about this feature:

* You can also add `-PautoSelectBranch` if you would like the script to automatically use the first branch it finds,
  if any, instead of prompting you for an interactive decision.
* You can specify `-Pbranch=master` to default to master.
* Usually, this feature should work as-is. However, it is possible to run into GitHub's rate limiting, which is lower
  for unauthenticated API requests. If you store a GitHub API token in the environment variable `GH_API_TOKEN`,
  it will be used for all requests to GitHub. Make sure you give the token sufficient rights to fetch details about and
  search pull requests in the RSPEC repository.

If you want to update all rules' metadata, you can use:

```shell
./gradlew :sonar-kotlin-plugin:ruleApiUpdateKotlin
```

### Implementing a new rule

The Gradle task `setupRuleStubs` will create the commonly required files for implementing a new rule, including usual boilerplate code. It
will also put the rule into the list of checks and call `ruleApiGenerateRuleKotlin` to download the rule's metadata.

To use this task, you need to know the rule key and a fitting name for the check class. For instance, if you want to implement the new
rule `S42` in the class `AnswersEverythingCheck`, you can call the following in the root of the project:

```shell
./gradlew setupRuleStubs -Prule=S42 -PclassName=AnswersEverythingCheck
```

To create stubs for Kotlin Gradle DSL rules instead of Kotlin rules, use `setupGradleRuleStubs`, as in: 

```shell
./gradlew setupGradleRuleStubs -Prule=S6626 -PclassName=TaskDefinitionsCheck
```

### Updating external linter rule mappings

See [this README in the utils](utils-kotlin/README.md).

### Visualizing ASTs

If you want a graphical output of ASTs, see [this README in the utils](utils-kotlin/README.md) for more info on how to convert an AST into a
DOT format.

# License

Copyright 2018-2025 SonarSource.

SonarQube analyzers released after November 29, 2024, including patch fixes for prior versions,
are published under the [Sonar Source-Available License Version 1 (SSALv1)](LICENSE.txt).

See individual files for details that specify the license applicable to each file.
Files subject to the SSALv1 will be noted in their headers.
