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
import org.jetbrains.kotlin.analysis.api.resolution.KaCallResolutionAttempt
import org.jetbrains.kotlin.analysis.api.resolution.KaCallResolutionError
import org.jetbrains.kotlin.analysis.api.resolution.KaCallResolutionSuccess
import org.jetbrains.kotlin.analysis.api.resolution.KaCompoundAccessCall
import org.jetbrains.kotlin.analysis.api.resolution.KaFunctionCall
import org.jetbrains.kotlin.analysis.api.resolution.KaInapplicableCallCandidate
import org.jetbrains.kotlin.analysis.api.resolution.KaMultiCall
import org.jetbrains.kotlin.analysis.api.resolution.KaMultiCallResolutionAttempt
import org.jetbrains.kotlin.analysis.api.resolution.KaSingleCall
import org.jetbrains.kotlin.analysis.api.resolution.KaSingleOrMultiCall
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaConstructorSymbol
import org.jetbrains.kotlin.analysis.api.types.KaErrorType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtAnnotated
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtBinaryExpressionWithTypeRHS
import org.jetbrains.kotlin.psi.KtCallElement
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtConstructorCalleeExpression
import org.jetbrains.kotlin.psi.KtConstructorDelegationReferenceExpression
import org.jetbrains.kotlin.psi.KtDelegatedSuperTypeEntry
import org.jetbrains.kotlin.psi.KtEnumEntrySuperclassReferenceExpression
import org.jetbrains.kotlin.psi.KtExperimentalApi
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtIsExpression
import org.jetbrains.kotlin.psi.KtOperationReferenceExpression
import org.jetbrains.kotlin.psi.KtParenthesizedExpression
import org.jetbrains.kotlin.psi.KtPostfixExpression
import org.jetbrains.kotlin.psi.KtSuperTypeCallEntry
import org.jetbrains.kotlin.psi.KtSuperTypeEntry
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.kotlin.psi.KtWhenConditionIsPattern
import org.jetbrains.kotlin.psi.psiUtil.getParentOfType
import org.jetbrains.kotlin.psi.psiUtil.parents
import org.jetbrains.kotlin.resolution.KtResolvableCall
import org.sonar.check.Rule
import org.sonarsource.kotlin.api.checks.AbstractCheck
import org.sonarsource.kotlin.api.checks.containsErrorType
import org.sonarsource.kotlin.api.frontend.KotlinFileContext
import org.sonarsource.kotlin.api.visiting.withKaSession

@Rule(key = "S1874")
class DeprecatedCodeUsedCheck : AbstractCheck() {

    override fun visitKtFile(file: KtFile, context: KotlinFileContext) = withKaSession {
        context.kaDiagnostics
            .filter { it.factoryName == FirErrors.DEPRECATION.name }
            .distinctBy { it.psi }
            .filterNot { it.psi.isInsideDeprecatedScope() }
            .filterNot { it.psi.isTypeReferencePosition() }
            .filterNot { isAmbiguousDeprecatedOverload(it.psi) }
            .forEach { context.reportIssue(it.psi.elementToReport(), "Deprecated code should not be used.") }
    }

}

/**
 * When a call passes an expression with an error type (e.g. from incomplete semantics), K2 treats
 * [KaErrorType] as compatible with every parameter type and selects the most specific overload.
 * If a narrower overload is deprecated while a broader overload is not, we would otherwise raise a FP.
 */
@OptIn(KaExperimentalApi::class, KtExperimentalApi::class)
private fun KaSession.isAmbiguousDeprecatedOverload(element: PsiElement): Boolean {
    val callElement = element.enclosingCallElement() ?: return false
    val attempt = callElement.tryResolveCall()
    if (attempt != null && isResolvedWithoutErrorInputs(attempt)) return false

    val candidates = callElement.collectCallCandidates()
    if (candidates.size <= 1) return false
    val bestCandidates = candidates.filter { it.isInBestCandidates }
    if (bestCandidates.isEmpty()) return false

    // If a best candidate is inapplicable, candidate resolution is unreliable under incomplete semantics;
    // treat the call as ambiguous when a non-deprecated overload is applicable or only fails type matching
    // (excluding wrong-arity, invisible, or wrong-receiver candidates).
    if (bestCandidates.any { it !is KaApplicableCallCandidate }) {
        return candidates.any { candidate ->
            (candidate is KaApplicableCallCandidate ||
                (candidate is KaInapplicableCallCandidate &&
                    candidate.diagnostic.factoryName == FirErrors.ARGUMENT_TYPE_MISMATCH.name)) &&
                candidate.candidate.singleCalls().any { !isCallableDeprecated(it.signature.symbol) }
        }
    }

    val bestCalls = bestCandidates.flatMap { it.candidate.singleCalls() }
    val nonDeprecatedApplicableCalls = candidates
        .filterIsInstance<KaApplicableCallCandidate>()
        .flatMap { it.candidate.singleCalls() }
        .filter { !isCallableDeprecated(it.signature.symbol) }
    return bestCalls.any { selectedCall ->
        nonDeprecatedApplicableCalls.any { alternativeCall ->
            hasDistinguishingErrorType(selectedCall, alternativeCall)
        }
    }
}

@OptIn(KaExperimentalApi::class)
private fun KaSession.isResolvedWithoutErrorInputs(attempt: KaCallResolutionAttempt): Boolean = when (attempt) {
    is KaCallResolutionSuccess -> !hasAnyErrorTypeInput(attempt.call)
    is KaCallResolutionError -> false
    is KaMultiCallResolutionAttempt -> attempt.attempts.all { isResolvedWithoutErrorInputs(it) }
}

@OptIn(KaExperimentalApi::class)
private fun KaSingleOrMultiCall.singleCalls(): List<KaSingleCall<*, *>> = when (this) {
    is KaSingleCall<*, *> -> listOf(this)
    is KaCompoundAccessCall -> listOf(compoundOperation.operationCall)
    is KaMultiCall -> calls
}

@OptIn(KaExperimentalApi::class)
private fun KaSession.hasAnyErrorTypeInput(call: KaSingleCall<*, *>): Boolean =
    call.extensionReceiver?.type is KaErrorType ||
        (call as? KaFunctionCall<*>)?.combinedArgumentMapping?.keys?.any { hasErrorTypeInput(it) } == true

@OptIn(KaExperimentalApi::class)
private fun KaSession.isCallableDeprecated(symbol: KaCallableSymbol): Boolean =
    symbol.isDeprecated || (symbol as? KaConstructorSymbol)?.containingSymbol?.isDeprecated == true

// Maps a DEPRECATION diagnostic PSI anchor (callee name, operator token, constructor callee, or call)
// to the KtResolvableCall that `tryResolveCall()` / `collectCallCandidates()` expect.
@OptIn(KtExperimentalApi::class)
private fun PsiElement.enclosingCallElement(): KtResolvableCall? = when (this) {
    is KtCallElement -> this
    is KtConstructorCalleeExpression,
    is KtConstructorDelegationReferenceExpression,
    is KtOperationReferenceExpression -> parent as? KtResolvableCall
    else -> (parent as? KtCallElement)?.takeIf { it.calleeExpression == this }
        ?: (this as? KtResolvableCall)
}

@OptIn(KaExperimentalApi::class)
private fun KaSession.hasDistinguishingErrorType(
    selectedCall: KaSingleCall<*, *>,
    alternativeCall: KaSingleCall<*, *>,
): Boolean {
    if (selectedCall.extensionReceiver?.type is KaErrorType &&
        !nullableTypesEqual(selectedCall.signature.receiverType, alternativeCall.signature.receiverType)
    ) {
        return true
    }
    val selectedFunctionCall = selectedCall as? KaFunctionCall<*> ?: return false
    val alternativeFunctionCall = alternativeCall as? KaFunctionCall<*> ?: return false
    return selectedFunctionCall.combinedArgumentMapping.any { (argument, selectedParameter) ->
        if (!hasErrorTypeInput(argument)) return@any false
        val alternativeParameter = alternativeFunctionCall.combinedArgumentMapping[argument] ?: return@any true
        !selectedParameter.returnType.semanticallyEquals(alternativeParameter.returnType)
    }
}

// Covers direct error types and simple wrappers (e.g. `u!!`, `n ?: fallback`, `requireNotNull(u)`)
// where K2 back-propagates the selected overload's parameter type onto the outer expression.
private fun KaSession.hasErrorTypeInput(expression: KtExpression): Boolean =
    expression.expressionType?.containsErrorType() == true || when (expression) {
        is KtParenthesizedExpression -> expression.expression?.let { hasErrorTypeInput(it) } == true
        is KtPostfixExpression -> expression.operationToken == KtTokens.EXCLEXCL &&
            expression.baseExpression?.let { hasErrorTypeInput(it) } == true
        is KtBinaryExpression -> expression.operationToken == KtTokens.ELVIS &&
            (expression.left?.let { hasErrorTypeInput(it) } == true || expression.right?.let { hasErrorTypeInput(it) } == true)
        is KtCallExpression -> expression.valueArguments.any {
            it.getArgumentExpression()?.let { arg -> hasErrorTypeInput(arg) } == true
        }
        else -> false
    }

private fun KaSession.nullableTypesEqual(a: KaType?, b: KaType?): Boolean = when {
    a == null && b == null -> true
    a == null || b == null -> false
    else -> a.semanticallyEquals(b)
}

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
