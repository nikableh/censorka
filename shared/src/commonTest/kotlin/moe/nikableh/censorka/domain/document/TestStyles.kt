package moe.nikableh.censorka.domain.document

/** The one style a test layer is drawn in. */
val Layer.style: RedactionStyle get() = shape.styles.single()
