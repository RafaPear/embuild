package io.github.rafap.embuild.error

import com.sun.tools.javac.code.TypeAnnotationPosition.field

class ErrorCollector {
    /** Cópia só de leitura das exceções guardadas. */
    private val _errors = mutableListOf<Throwable>()
    val errors: List<Throwable> get() = _errors.toList()

    val hasErrors: Boolean get() = _errors.isNotEmpty()

    class ErrorCollectionRequestedException : Exception("Error collection requested.")

    /** Guarda a exceção sem a lançar. */
    fun emit(error: Throwable) {
        _errors += error
    }

    /** Atalho para guardar só uma mensagem. */
    fun emit(message: String) = emit(IllegalStateException(message))

    fun clear() = _errors.clear()

    /** Lança uma exceção com todas as mensagens, se existir alguma. */
    fun throwIfAny() {
        if (_errors.isEmpty()) return
        throw ErrorCollectionRequestedException()
    }

    companion object {
        val globalCollector = ErrorCollector()
    }
}