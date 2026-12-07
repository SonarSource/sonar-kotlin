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
package org.sonarsource.kotlin.checks

import com.intellij.psi.PsiComment
import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtTreeVisitorVoid
import org.sonar.check.Rule
import org.sonarsource.kotlin.api.checks.AbstractCheck
import org.sonarsource.kotlin.api.reporting.KotlinTextRanges.textPointerAtOffset
import org.sonarsource.kotlin.api.frontend.KotlinFileContext

val fixMePattern = Regex("(?i)fixme")

@Rule(key = "S1134")
class FixMeCommentCheck : AbstractCheck() {

    override fun visitKtFile(file: KtFile, kotlinFileContext: KotlinFileContext) {
        file.accept(object : KtTreeVisitorVoid() {
            /** Note that [visitComment] not called for [org.jetbrains.kotlin.kdoc.psi.api.KDoc] */
            override fun visitElement(element: PsiElement) {
                super.visitElement(element)
                if (element !is PsiComment) {
                    return
                }
                for (matchResult in fixMePattern.findAll(element.text)) {
                    val fixmeOffset = element.textOffset + matchResult.range.first
                    val document = kotlinFileContext.ktFile.viewProvider.document!!
                    val inputFile = kotlinFileContext.inputFileContext.inputFile
                    val fixmeRange = inputFile.newRange(
                        inputFile.textPointerAtOffset(document, fixmeOffset),
                        inputFile.textPointerAtOffset(document, fixmeOffset + 5)
                    )
                    kotlinFileContext.reportIssue(
                        fixmeRange,
                        """Complete this FIXME marker in the comment."""
                    )
                }
            }
        })
    }

}
