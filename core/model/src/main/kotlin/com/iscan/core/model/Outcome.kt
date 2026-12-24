package com.iscan.core.model

/** Result of an operation that can be refused for a reason the interface must explain. */
sealed interface Outcome<out T, out E> {
    data class Success<out T>(
        val value: T,
    ) : Outcome<T, Nothing>

    data class Failure<out E>(
        val error: E,
    ) : Outcome<Nothing, E>
}

/** Returns why the operation was refused, or null when it succeeded. */
fun <E> Outcome<*, E>.errorOrNull(): E? = (this as? Outcome.Failure)?.error
