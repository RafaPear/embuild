package io.github.rafap.embuild.module.metadata

import io.github.rafap.embuild.module.metadata.variables.MakeVariable

data class MakeMetadata(
    val targets: List<MakeTarget> = emptyList(),
    val variables: List<MakeVariable> = emptyList(),
) {
    val isEmpty: Boolean get() = targets.isEmpty() && variables.isEmpty()

    companion object {
        val EMPTY = MakeMetadata()
    }
}