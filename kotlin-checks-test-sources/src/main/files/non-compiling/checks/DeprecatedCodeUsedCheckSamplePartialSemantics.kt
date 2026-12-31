package checks

import java.util.Collections
import java.util.Objects

open class PartialBase
class PartialNarrow : PartialBase()

class PartialScope {
    fun run(x: PartialBase) {}

    @Deprecated("Deprecated narrow run")
    fun run(x: PartialNarrow) {}

    fun runList(xs: List<PartialBase>) {}

    @Deprecated("Deprecated narrow runList")
    @JvmName("runListNarrow")
    fun runList(xs: List<PartialNarrow>) {}
}

fun <T : UnresolvedBound> testPartialBound(scope: PartialScope, boundArg: T) {
    scope.run(boundArg) // Compliant
}

fun testPartialSemanticsWrappers(
    scope: PartialScope,
    u: UnresolvedType,
    n: UnresolvedType?,
) {
    // Stdlib / JDK wrappers with unresolved argument types
    scope.run(u) // Compliant
    scope.run(u!!) // Compliant
    scope.run(requireNotNull(n)) // Compliant
    scope.run(n ?: PartialNarrow()) // Compliant
    scope.run(u.let { it }) // Compliant
    scope.run(Objects.requireNonNull(u)) // Compliant
    scope.runList(listOf(u)) // Compliant
    scope.runList(Collections.singletonList(u)) // Compliant

    // Known narrow arguments inside stdlib / JDK wrappers must still be reported
    val narrow: PartialNarrow? = PartialNarrow()
    scope.run(narrow!!) // Noncompliant
//        ^^^
    scope.run(requireNotNull(narrow)) // Noncompliant
//        ^^^
    scope.run(narrow ?: PartialNarrow()) // Noncompliant
//        ^^^
    scope.run(PartialNarrow().let { it }) // Noncompliant
//        ^^^
    scope.run(Objects.requireNonNull(PartialNarrow())) // Noncompliant
//        ^^^
    scope.runList(listOf(PartialNarrow())) // Noncompliant
//        ^^^^^^^
    scope.runList(Collections.singletonList(PartialNarrow())) // Noncompliant
//        ^^^^^^^
}
