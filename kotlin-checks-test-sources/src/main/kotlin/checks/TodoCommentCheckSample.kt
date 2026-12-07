package checks

// Noncompliant@+3
/**
 * KDoc with
 * TODO something */
// ^^^^
class TodoCommentCheckSample {

    // Noncompliant@+1
    // TODO something
//     ^^^^

    // Noncompliant@+1
    // notatodo comment

    // Noncompliant@+1
    // not2todo comment

    // Noncompliant@+1
    // a todolist

}
