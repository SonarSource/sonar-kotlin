package checks

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Deprecated("Old function")
fun noSemanticsDeprecatedFun() {}

open class NoSemanticsBase
class NoSemanticsNarrow : NoSemanticsBase()

fun noSemanticsOverloaded(arg: NoSemanticsBase) {}

@Deprecated("Deprecated narrow overload")
fun noSemanticsOverloaded(arg: NoSemanticsNarrow) {}

fun testNoSemantics(scope: CoroutineScope) {
    noSemanticsDeprecatedFun() // Noncompliant {{Deprecated code should not be used.}}
//  ^^^^^^^^^^^^^^^^^^^^^^^^

    noSemanticsOverloaded(NoSemanticsBase()) // Compliant
    noSemanticsOverloaded(NoSemanticsNarrow()) // Noncompliant
//  ^^^^^^^^^^^^^^^^^^^^^

    // External library call with empty classpath: no crash and no false positive
    scope.launch {} // Compliant
}
