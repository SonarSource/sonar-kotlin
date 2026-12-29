package checks

open class BaseContext
open class NarrowContext : BaseContext()
object StrictestContext : NarrowContext()

class Box<out T>(val value: T)

class Scope {
    operator fun plus(other: BaseContext): Scope = this

    @Deprecated("Deprecated narrow operator")
    operator fun plus(other: NarrowContext): Scope = this
}

fun Scope.launchLike(context: BaseContext = BaseContext(), block: () -> Unit) {}

@Deprecated("Passing NarrowContext is discouraged")
fun Scope.launchLike(context: NarrowContext, block: () -> Unit) {}

@Deprecated("Passing StrictestContext is discouraged")
fun Scope.launchLike(context: StrictestContext, block: () -> Unit) {}

@Deprecated("Always deprecated")
fun alwaysDeprecated(arg: BaseContext) {}

@Deprecated("Always deprecated (narrow)")
fun allOverloadsDeprecated(arg: NarrowContext) {}

@Deprecated("Always deprecated (broad)")
fun allOverloadsDeprecated(arg: BaseContext) {}

open class OverloadedConstructor(context: BaseContext) {
    @Deprecated("Deprecated narrow constructor")
    constructor(context: NarrowContext) : this(context as BaseContext)
}

@Deprecated("Always deprecated class")
class AlwaysDeprecatedConstructor(context: BaseContext)

@Deprecated("Always deprecated class with multiple constructors")
class AlwaysDeprecatedMultiConstructor(context: BaseContext) {
    constructor(context: NarrowContext) : this(context as BaseContext)
}

fun Scope.extensionOverload() {}

@Deprecated("Deprecated narrow extension")
fun NarrowContext.extensionOverload() {}

fun genericOverload(box: Box<BaseContext>) {}

@Deprecated("Deprecated narrow generic overload")
fun genericOverload(box: Box<NarrowContext>) {}

fun multiParamOverload(first: Any, second: BaseContext) {}

@Deprecated("Deprecated narrow second parameter")
fun multiParamOverload(first: Any, second: NarrowContext) {}

interface DeprecatedRefHolder {
    @Deprecated("Deprecated method referenced via ::")
    fun deprecatedRefMethod(): Unit
}

fun consumeRef(ref: Any) {}

class SubWithUnresolvedArg(arg: UnresolvedType) : OverloadedConstructor(arg) // Compliant

class SubWithNarrowArg(arg: NarrowContext) : OverloadedConstructor(arg) // Noncompliant
//                                           ^^^^^^^^^^^^^^^^^^^^^

fun testUnresolvedArguments(
    scope: Scope,
    unresolvedArg: UnresolvedType,
    unresolvedReceiver: UnresolvedReceiver,
    genericUnresolved: Box<UnresolvedType>,
) {
    // Unresolved argument: K2 picks the most specific (deprecated) overload, but a non-deprecated overload is also applicable
    scope.launchLike(unresolvedArg) {} // Compliant
    scope.launchLike(unresolvedArg.prop) {} // Compliant
    scope.launchLike {} // Compliant

    // Known deprecated argument must still be reported
    scope.launchLike(NarrowContext()) {} // Noncompliant {{Deprecated code should not be used.}}
//        ^^^^^^^^^^
    scope.launchLike(StrictestContext) {} // Noncompliant
//        ^^^^^^^^^^

    // Unresolved argument when there is no non-deprecated overload must still be reported
    alwaysDeprecated(unresolvedArg) // Noncompliant
//  ^^^^^^^^^^^^^^^^
    allOverloadsDeprecated(unresolvedArg) // Noncompliant
//  ^^^^^^^^^^^^^^^^^^^^^^

    // Constructor with narrower deprecated overload vs non-deprecated overload
    OverloadedConstructor(unresolvedArg) // Compliant
    OverloadedConstructor(NarrowContext()) // Noncompliant
//  ^^^^^^^^^^^^^^^^^^^^^
    AlwaysDeprecatedConstructor(unresolvedArg) // Noncompliant
//  ^^^^^^^^^^^^^^^^^^^^^^^^^^^
    AlwaysDeprecatedMultiConstructor(unresolvedArg) // Noncompliant
//  ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^

    // Unresolved receiver where a non-deprecated extension overload exists
    unresolvedReceiver.extensionOverload() // Compliant
    NarrowContext().extensionOverload() // Noncompliant
//                  ^^^^^^^^^^^^^^^^^

    // Generic type containing an error type argument
    genericOverload(genericUnresolved) // Compliant
    genericOverload(Box(NarrowContext())) // Noncompliant
//  ^^^^^^^^^^^^^^^

    // Overloaded operator with unresolved argument
    val s1 = scope + unresolvedArg // Compliant
    val s2 = scope + NarrowContext() // Noncompliant
//                 ^

    // Unrelated error-typed argument must not suppress a deprecation chosen by another resolved argument
    multiParamOverload(unresolvedArg, NarrowContext()) // Noncompliant
//  ^^^^^^^^^^^^^^^^^^
    multiParamOverload(unresolvedArg, BaseContext()) // Compliant

    // Callable reference to a deprecated method (regression for ClassCastException in resolveToCallCandidates)
    consumeRef(DeprecatedRefHolder::deprecatedRefMethod) // Noncompliant
//                                  ^^^^^^^^^^^^^^^^^^^
}
