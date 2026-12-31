package com.nanovnape.companion.export

import android.content.Context
import android.net.Uri
import java.io.IOException

/**
 * Writes Touchstone v1.0 (.s1p / .s2p) payloads to a SAF document Uri (FR-18, FR-19).
 */
object SafTouchstoneExporter {

    fun suggestedFileName(twoPort: Boolean, prefix: String = "nanovnape_sweep"): String =
        if (twoPort) "$prefix.s2p" else "$prefix.s1p"

    fun writeToUri(context: Context, uri: Uri, content: String) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: throw IOException("Unable to open SAF output stream for $uri")
    }
}
