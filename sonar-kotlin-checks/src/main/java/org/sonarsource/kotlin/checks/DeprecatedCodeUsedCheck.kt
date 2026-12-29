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

import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.resolution.KaApplicableCallCandidate
import org.jetbrains.kotlin.analysis.api.resolution.KaFunctionCall
import org.jetbrains.kotlin.analysis.api.resolution.KaSingleCall
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaConstructorSymbol
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaErrorType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.psi.KtAnnotated
import org.jetbrains.kotlin.psi.KtBinaryExpressionWithTypeRHS
import org.jetbrains.kotlin.psi.KtCallElement
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtConstructorCalleeExpression
import org.jetbrains.kotlin.psi.KtDelegatedSuperTypeEntry
import org.jetbrains.kotlin.psi.KtEnumEntrySuperclassReferenceExpression
import org.jetbrains.kotlin.psi.KtExperimentalApi
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtIsExpression
import org.jetbrains.kotlin.psi.KtOperationReferenceExpression
import org.jetbrains.kotlin.psi.KtSuperTypeCallEntry
import org.jetbrains.kotlin.psi.KtSuperTypeEntry
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.kotlin.psi.KtWhenConditionIsPattern
import org.jetbrains.kotlin.psi.psiUtil.getParentOfType
import org.jetbrains.kotlin.psi.psiUtil.parents
import org.jetbrains.kotlin.resolution.KtResolvableCall
import org.sonar.check.Rule
import org.sonarsource.kotlin.api.checks.AbstractCheck
import org.sonarsource.kotlin.api.frontend.KotlinFileContext
import org.sonarsource.kotlin.api.visiting.withKaSession

@Rule(key = "S1874")
class DeprecatedCodeUsedCheck : AbstractCheck() {

    override fun visitKtFile(file: KtFile, context: KotlinFileContext) = withKaSession {
        context.kaDiagnostics
            .filter { it.factoryName == FirErrors.DEPRECATION.name }
            .filterNot { it.psi.isInsideDeprecatedScope() }
            .filterNot { it.psi.isTypeReferencePosition() }
            .filterNot { isAmbiguousDeprecatedOverload(it.psi) }
            .distinctBy { it.psi }
            .forEach { context.reportIssue(it.psi.elementToReport(), "Deprecated code should not be used.") }
    }

}

/**
 * When a call passes an expression with an error type (e.g. from incomplete semantics), K2 treats
 * [KaErrorType] as compatible with every parameter type and selects the most specific overload.
 * If a narrower overload is deprecated while a broader applicable overload is not, we would otherwise raise a FP.
 */
@OptIn(KaExperimentalApi::class, KtExperimentalApi::class)
private fun KaSession.isAmbiguousDeprecatedOverload(element: PsiElement): Boolean {
    val callElement = element.enclosingCallElement() ?: return false
    val candidates = callElement.collectCallCandidates()
    if (candidates.size <= 1) return false
    val bestCalls = candidates.mapNotNull { candidate ->
        (candidate.candidate as? KaSingleCall<*, *>)?.takeIf { candidate.isInBestCandidates }
    }
    if (bestCalls.isEmpty()) return false
    val nonDeprecatedApplicableCalls = candidates.mapNotNull { candidate ->
        (candidate.candidate as? KaSingleCall<*, *>)?.takeIf {
            candidate is KaApplicableCallCandidate && !isCallableDeprecated(it.signature.symbol)
        }
    }
    if (nonDeprecatedApplicableCalls.isEmpty()) return false
    return bestCalls.any { best ->
        nonDeprecatedApplicableCalls.any { alternative ->
            hasDistinguishingErrorType(best, alternative)
        }
    }
}

@OptIn(KaExperimentalApi::class)
private fun KaSession.isCallableDeprecated(symbol: KaCallableSymbol): Boolean =
    symbol.isDeprecated || (symbol as? KaConstructorSymbol)?.containingSymbol?.isDeprecated == true

// Maps a DEPRECATION diagnostic PSI anchor (callee name, operator token, constructor callee, or call)
// to the KtResolvableCall that `collectCallCandidates()` expects.
@OptIn(KtExperimentalApi::class)
private fun PsiElement.enclosingCallElement(): KtResolvableCall? = when (this) {
    is KtCallElement -> this
    is KtConstructorCalleeExpression, is KtOperationReferenceExpression -> parent as? KtResolvableCall
    else -> (parent as? KtCallElement)?.takeIf { it.calleeExpression == this }
        ?: (this as? KtResolvableCall)
}

@OptIn(KaExperimentalApi::class)
private fun KaSession.hasDistinguishingErrorType(
    best: KaSingleCall<*, *>,
    alternative: KaSingleCall<*, *>,
): Boolean {
    if (best.dispatchReceiver?.type?.containsErrorType() == true &&
        best.signature.symbol.containingDeclaration != alternative.signature.symbol.containingDeclaration
    ) {
        return true
    }
    if (best.extensionReceiver?.type?.containsErrorType() == true &&
        !nullableTypesEqual(best.signature.receiverType, alternative.signature.receiverType)
    ) {
        return true
    }
    val bestFn = best as? KaFunctionCall<*> ?: return false
    val altFn = alternative as? KaFunctionCall<*> ?: return false
    return bestFn.combinedArgumentMapping.any { (argExpr, bestParam) ->
        if (argExpr.expressionType?.containsErrorType() != true) return@any false
        val altParam = altFn.combinedArgumentMapping[argExpr] ?: return@any true
        !bestParam.returnType.semanticallyEquals(altParam.returnType)
    }
}

private fun KaSession.nullableTypesEqual(a: KaType?, b: KaType?): Boolean = when {
    a == null && b == null -> true
    a == null || b == null -> false
    else -> a.semanticallyEquals(b)
}

private fun KaType.containsErrorType(): Boolean =
    this is KaErrorType || (this is KaClassType && typeArguments.any { it.type?.containsErrorType() == true })

private fun PsiElement.isTypeReferencePosition(): Boolean {
    val typeRef = (sequenceOf(this) + parents).filterIsInstance<KtTypeReference>().firstOrNull() ?: return false
    return when (typeRef.parent) {
        // actual usages of the deprecated element — must be reported
        is KtConstructorCalleeExpression,   // class Foo : DeprecatedClass() / @DeprecatedAnnotation[()]
        is KtSuperTypeEntry,                // class Foo : DeprecatedInterface
        is KtDelegatedSuperTypeEntry,       // class Foo : DeprecatedInterface by d
        is KtIsExpression,                  // x is DeprecatedCode
        is KtWhenConditionIsPattern,        // when (x) { is DeprecatedCode -> ... }
        is KtBinaryExpressionWithTypeRHS -> // x as DeprecatedCode
            false
        // structural / signature positions — suppress
        else -> true
    }
}

private fun PsiElement.isInsideDeprecatedScope(): Boolean =
    parents.filterIsInstance<KtAnnotated>()
        .any { annotated -> annotated.annotationEntries.any { it.shortName?.asString() == "Deprecated" } }

private fun PsiElement.elementToReport() = when (this) {
    is KtCallExpression -> calleeExpression
    is KtEnumEntrySuperclassReferenceExpression -> getParentOfType<KtSuperTypeCallEntry>(false)
        ?.valueArgumentList
        ?.leftParenthesis
    else -> this
} ?: this
