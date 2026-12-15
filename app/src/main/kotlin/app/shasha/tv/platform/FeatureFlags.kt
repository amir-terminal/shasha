package app.shasha.tv.platform

/** Switches for features that depend on items marked VERIFY in the docs. */
object FeatureFlags {
    /** Stremio email sign-in and "install all" (unofficial account API). */
    const val STREMIO_ACCOUNT = true
    /** Stremio link-code / QR approval. Off until the link API is verified. */
    const val STREMIO_LINK_CODE = false
}
