package com.handvector.pico.core

/** Left or right hand. Ported from HandAnchor.Chirality. */
enum class HVChirality(val codableName: String) {
    LEFT("left"),
    RIGHT("right");

    val opposite: HVChirality get() = if (this == LEFT) RIGHT else LEFT

    companion object {
        fun fromCodableName(name: String): HVChirality? =
            entries.firstOrNull { it.codableName == name }
    }
}
