# Kotlin integration and ruling tests

Scanner integration and ruling corpora check packaged behavior beyond individual rule samples.
Covers: `its/plugin/`, `its/ruling/`, `its/sq-integration/`, `its/sources/`.

First initialize `git submodule update --init its/sources/source-projects`. The ruling suites scan the physical source files there. SARIF issue paths are relative to each ruling project. The ruling update CI job prepares project-named source directories for diff comments from the same source files.


| Suite | Command | Assertions |
| --- | --- | --- |
| Ruling (SIT) | `./gradlew :its:ruling:integrationTest --info --console=plain --no-daemon` | LITS compares scanner issues to per-project golden SARIF; no server required. |
| Plugin (SIT) | `./gradlew :its:plugin:integrationTest --info --console=plain --no-daemon` | Scanner/plugin behavior. |
| SQ integration | `./gradlew :its:sq-integration:integrationTest` | Server-backed and language-server corpus behavior. |

Run a single ruling corpus with `--tests "org.sonarsource.kotlin.its.KotlinRulingTest.test_kotlin_corda"` appended to the ruling command.

In CI, the `config-gradle` and `config-maven` actions route all dependency resolution through Repox, including the nested Gradle build of `kotlin-language-server` and the Maven projects built by `:its:sq-integration`. Local runs resolve those nested builds from the repositories they declare. So a dependency that Repox does not proxy fails only in CI, with `Could not find` against `repox.jfrog.io`, until it is allowed on the matching Repox remote in `re-service-config`.

## Updating ruling expectations

After changing a rule, inspect its actual SARIF (written even when a test fails) and update each corpus it affects. For a standard corpus, copy the relevant rule file after reviewing the changed issues:

```shell
cp its/ruling/build/actual/<projectKey>/kotlin-S<NNNN>.sarif \
  its/ruling/src/test/resources/expected/<projectKey>/kotlin-S<NNNN>.sarif
```

When the `qa_ruling` CI job fails on a same-repository pull request, the actual results are uploaded
and `ruling_update_notify` commits the SARIF expectations to the tested branch.

The Kotlin compiler corpus (`test_kotlin_compiler`) is skipped by default. Run it with `KOTLIN_COMPILER_IT_ENABLED=true ./gradlew :its:ruling:integrationTest --info --console=plain --no-daemon`; its actual and expected rule SARIF use the same ruling paths above (project key `kotlin-kotlin-project`).

The language-server corpus (`test_kotlin_language_server`) runs with `:its:sq-integration:integrationTest`.
It reads SARIF expectations from the ruling expectation tree. Review the actual file before
updating an expectation:

```shell
cp its/sq-integration/build/tmp/actual/kotlin-kotlin-language-server-project/kotlin-S<NNNN>.sarif \
  its/ruling/src/test/resources/expected/kotlin-kotlin-language-server-project/kotlin-S<NNNN>.sarif
```

When `qa_sq_integration` fails on a same-repository pull request, its SARIF results are uploaded
and `ruling_update_notify` commits them to the ruling expectation tree on the tested branch.
If both ruling suites fail, that job commits their SARIF results together.
It posts a diff comment when SARIF expectations change.
It does not run on push, scheduled or manual runs, or on pull requests from forks.

Use `-DreportAll=true` to inspect all actual issues. See [README.md](../README.md) for additional server settings. Do not update expected files without inspecting the changed issues.
