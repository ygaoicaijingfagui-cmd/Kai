package com.inspiredandroid.kai

import android.content.Context
import android.util.Xml
import org.xmlpull.v1.XmlPullParser as X
import java.io.File
import java.util.zip.ZipFile

object OfficePreview {
    fun read(context: Context, ext: String, data: ByteArray): String {
        val tmp = File.createTempFile("preview", ".zip", context.cacheDir)
        try {
            tmp.writeBytes(data)
            return ZipFile(tmp).use { archive -> parse(archive, ext) }
        } finally {
            tmp.delete()
        }
    }

    private fun parse(zip: ZipFile, ext: String): String {
        require(zip.size() in 1..5000)
        val names = zip.entries().asSequence().map { it.name }.toList()
        if (ext == "zip") return buildString {
            appendLine("ZIP 目录（共 ${names.size} 项，仅文件名）：")
            for (name in names) {
                if (length + name.length > 24000) { appendLine("…目录已截断"); break }
                appendLine(name)
            }
        }
        val paths = when (ext) {
            "docx" -> listOf("word/document.xml")
            "pptx" -> names.filter { it.matches(Regex("ppt/slides/slide[0-9]+[.]xml")) }
            "xlsx" -> names.filter { it.matches(Regex("xl/worksheets/sheet[0-9]+[.]xml")) }
            else -> error("Unknown format")
        }.sortedWith(compareBy<String> { it.length }.thenBy { it })
        require(paths.isNotEmpty())
        val out = StringBuilder()
        val strings = mutableListOf<String>()
        var budget = 8_000_000
        val shared = "xl/sharedStrings.xml"
        val parts = if (ext == "xlsx" && shared in names) listOf(shared) + paths else paths
        for (path in parts) {
            val entry = requireNotNull(zip.getEntry(path))
            require(entry.size in 0L..budget.toLong())
            budget -= entry.size.toInt()
            val bytes = ByteArray(entry.size.toInt())
            java.io.DataInputStream(zip.getInputStream(entry)).use { it.readFully(bytes) }
            val p = Xml.newPullParser()
            p.setFeature(X.FEATURE_PROCESS_DOCDECL, false)
            p.setInput(bytes.inputStream(), null)
            if (path != shared && ext != "docx") out.appendLine("[${path.substringAfterLast('/') }]")
            var ref = false
            var capture = false
            val value = StringBuilder()
            while (true) {
                when (p.nextToken()) {
                    X.END_DOCUMENT -> break
                    X.DOCDECL -> error("DTD not allowed")
                    X.START_TAG -> when (p.name) {
                        "c" -> {
                            ref = p.getAttributeValue(null, "t") == "s"
                            out.append(p.getAttributeValue(null, "r").orEmpty()).append('=')
                        }
                        "si" -> value.clear()
                        "t", "v" -> capture = true
                        "br" -> out.appendLine()
                        "tab" -> out.append('\t')
                    }
                    X.TEXT, X.CDSECT, X.ENTITY_REF -> if (capture) value.append(p.text.orEmpty())
                    X.END_TAG -> when (p.name) {
                        "si" -> { require(strings.size < 100000); strings.add(value.toString()); value.clear() }
                        "t", "v" -> {
                            capture = false
                            if (path != shared) {
                                if (ref && p.name == "v") out.append(strings[value.toString().toInt()]) else out.append(value)
                                value.clear()
                            }
                        }
                        "c", "tc" -> { ref = false; out.append('\t') }
                        "row", "p", "tr" -> out.appendLine()
                    }
                }
                if (out.length >= 24000) return out.take(24000).toString() + "\n…正文已截断"
            }
        }
        return out.toString().trim().also { require(it.isNotBlank()) }
    }
}
