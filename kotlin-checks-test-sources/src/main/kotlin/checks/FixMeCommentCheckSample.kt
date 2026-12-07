package checks

// Noncompliant@+3
/**
 * KDoc with
 * FIXME something */
// ^^^^^
class FixMeCommentCheckSample {

    // Noncompliant@+1
    // FIXME
//     ^^^^^

    // Noncompliant@+1
    // notafixme comment

    // Noncompliant@+1
    // not2fixme comment

    // Noncompliant@+1
    // a fixmelist

}
