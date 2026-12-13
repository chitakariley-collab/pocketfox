package com.pocketfox.browser

import android.net.Uri

/** Reads password exports from Chrome, Firefox, Edge, Bitwarden and similar (CSV). */
object CsvImport {
    data class Row(val site: String, val user: String, val password: String)

    fun parse(text: String): List<Row> {
        val rows = parseCsv(text.removePrefix("\uFEFF"))
        if (rows.size < 2) return emptyList()
        val header = rows[0].map { it.trim().lowercase() }
        fun idx(vararg names: String): Int =
            names.map { header.indexOf(it) }.firstOrNull { it >= 0 } ?: -1

        val iUrl = idx("url", "login_uri", "origin", "website", "web site", "hostname")
        val iName = idx("name", "title")
        val iUser = idx("username", "login_username", "user", "login", "email")
        val iPass = idx("password", "login_password", "pass")
        if (iPass < 0 || (iUrl < 0 && iName < 0)) return emptyList()

        val out = ArrayList<Row>()
        for (r in rows.drop(1).take(10_000)) {
            val password = r.getOrNull(iPass).orEmpty()
            if (password.isEmpty()) continue
            val url = if (iUrl >= 0) r.getOrNull(iUrl).orEmpty().trim() else ""
            val name = if (iName >= 0) r.getOrNull(iName).orEmpty().trim() else ""
            val site = hostOf(url) ?: name.ifEmpty { url }
            if (site.isEmpty()) continue
            out.add(Row(site, if (iUser >= 0) r.getOrNull(iUser).orEmpty().trim() else "", password))
        }
        return out
    }

    private fun hostOf(url: String): String? {
        if (!url.contains("://")) return null
        return try {
            Uri.parse(url).host?.removePrefix("www.")?.ifEmpty { null }
        } catch (e: Exception) {
            null
        }
    }

    private fun parseCsv(s: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val f = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < s.length && s[i + 1] == '"') {
                        f.append('"')
                        i++
                    } else inQuotes = false
                } else f.append(ch)
            } else when (ch) {
                '"' -> inQuotes = true
                ',' -> {
                    row.add(f.toString())
                    f.setLength(0)
                }
                '\r' -> {}
                '\n' -> {
                    row.add(f.toString())
                    f.setLength(0)
                    rows.add(row)
                    row = ArrayList()
                }
                else -> f.append(ch)
            }
            i++
        }
        if (f.isNotEmpty() || row.isNotEmpty()) {
            row.add(f.toString())
            rows.add(row)
        }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }
}
