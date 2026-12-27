package com.goodcontent.perliferpgstats.common.config.json

data class CurveDef(
    val type: String = "hyperbola",
    val cap: Double = 0.0,
    val k: Double = 1.0,
    val perPoint: Double = 0.0,
    val min: Double = Double.NEGATIVE_INFINITY,
    val max: Double = Double.POSITIVE_INFINITY
) {
    init {
        require(type.lowercase() in TYPES) { "Unsupported stat curve: $type" }
        require(cap.isFinite() && k.isFinite() && perPoint.isFinite()) { "Stat curve coefficients must be finite" }
        // Omitted bounds use the respective unbounded sentinel, never a forced infinity.
        require(!min.isNaN() && !max.isNaN() && min != Double.POSITIVE_INFINITY &&
            max != Double.NEGATIVE_INFINITY && min <= max) { "Invalid stat curve bounds" }
    }

    private companion object {
        val TYPES = setOf("hyperbola", "exp", "exponential", "linear")
    }
}
