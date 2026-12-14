package com.codexironman.aiplus.core

import android.content.Context
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

fun uid(): String = UUID.randomUUID().toString().replace("-", "").take(16)

fun toast(ctx: Context, msg: String) {
    Toast.makeText(ctx.applicationContext, msg, Toast.LENGTH_SHORT).show()
}

fun timeAgo(t: Long): String {
    if (t <= 0) return ""
    val d = (System.currentTimeMillis() - t) / 1000
    return when {
        d < 60 -> "abhi"
        d < 3600 -> "${d / 60}m"
        d < 86400 -> "${d / 3600}h"
        d < 86400L * 30 -> "${d / 86400}d"
        else -> SimpleDateFormat("dd MMM yy", Locale.getDefault()).format(Date(t))
    }
}

fun humanSize(b: Long): String = when {
    b < 0 -> "?"
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", b / 1024.0)
    b < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024))
    else -> String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024 * 1024))
}

fun parseIso(s: String?): Long = try {
    if (s.isNullOrBlank()) 0L else java.time.Instant.parse(s).toEpochMilli()
} catch (e: Exception) {
    0L
}

/** Returns only the fenced code blocks of a markdown answer (or the whole text if none). */
fun extractCode(md: String): String {
    val blocks = Regex("```[^\\n]*\\n([\\s\\S]*?)```").findAll(md).map { it.groupValues[1].trimEnd() }.toList()
    return if (blocks.isEmpty()) md else blocks.joinToString("\n\n")
}

/** Removes a single wrapping ```lang ... ``` fence. */
fun stripFence(s: String): String {
    val t = s.trim()
    if (t.startsWith("```")) {
        val firstNl = t.indexOf('\n')
        val end = t.lastIndexOf("```")
        if (firstNl in 0 until end) return t.substring(firstNl + 1, end).trimEnd('\n')
    }
    return t
}

fun isProbablyText(bytes: ByteArray): Boolean {
    val n = minOf(bytes.size, 8000)
    for (i in 0 until n) if (bytes[i] == 0.toByte()) return false
    return true
}

fun nextVersion(tag: String?): String {
    if (tag.isNullOrBlank()) return "v1.0.0"
    val m = Regex("(\\d+)\\.(\\d+)\\.(\\d+)").find(tag) ?: return "$tag.1"
    val (a, b, c) = m.destructured
    return tag.substring(0, m.range.first) + "$a.$b.${c.toInt() + 1}"
}

fun compareVersions(a: String, b: String): Int {
    val pa = a.removePrefix("v").split(".", "-").map { it.toIntOrNull() ?: 0 }
    val pb = b.removePrefix("v").split(".", "-").map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val x = pa.getOrElse(i) { 0 }
        val y = pb.getOrElse(i) { 0 }
        if (x != y) return x.compareTo(y)
    }
    return 0
}

/** Tiny diff (common prefix/suffix trimmed) — enough context for an AI commit message. */
fun miniDiff(old: String, new: String, maxLines: Int = 80): String {
    val a = old.lines()
    val b = new.lines()
    var p = 0
    while (p < a.size && p < b.size && a[p] == b[p]) p++
    var s = 0
    while (s < a.size - p && s < b.size - p && a[a.size - 1 - s] == b[b.size - 1 - s]) s++
    val sb = StringBuilder("@@ line ${p + 1}\n")
    a.subList(p, a.size - s).take(maxLines / 2).forEach { sb.append("- ").append(it).append('\n') }
    b.subList(p, b.size - s).take(maxLines / 2).forEach { sb.append("+ ").append(it).append('\n') }
    return sb.toString()
}
