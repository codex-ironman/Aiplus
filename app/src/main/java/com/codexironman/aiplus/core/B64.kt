package com.codexironman.aiplus.core

import java.util.Base64

/** java.util.Base64 (works on Android 8+ and in plain JVM unit tests). */
object B64 {
    fun encode(b: ByteArray): String = Base64.getEncoder().encodeToString(b)

    /** Lenient decode: ignores line breaks (GitHub content API) and stray whitespace. */
    fun decode(s: String): ByteArray = try {
        Base64.getMimeDecoder().decode(s.trim())
    } catch (e: IllegalArgumentException) {
        ByteArray(0)
    }
}
