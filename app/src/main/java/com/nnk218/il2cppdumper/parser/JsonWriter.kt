package com.nnk218.il2cppdumper.parser

// Byte-compatible replica of Python's json.dump(obj, indent=1, ensure_ascii=False).

object JsonWriter {

    fun dump(obj: Any): String {
        val sb = StringBuilder()
        writeValue(obj, 0, sb)
        return sb.toString()
    }

    private fun writeValue(v: Any?, d: Int, sb: StringBuilder) {
        when (v) {
            is LinkedHashMap<*, *> -> writeDict(v, d, sb)
            is List<*> -> writeList(v, d, sb)
            is String -> {
                sb.append('"')
                writeEscaped(v, sb)
                sb.append('"')
            }
            is Boolean -> sb.append(if (v) "true" else "false")
            null -> sb.append("null")
            is Double -> sb.append(v.toString())
            is Float -> sb.append(v.toString())
            else -> sb.append(v.toString()) // Int / Long
        }
    }

    private fun writeDict(m: LinkedHashMap<*, *>, d: Int, sb: StringBuilder) {
        if (m.isEmpty()) {
            sb.append("{}")
            return
        }
        sb.append("{\n")
        var first = true
        for ((k, value) in m) {
            if (!first) sb.append(",\n")
            first = false
            indent(d + 1, sb)
            sb.append('"')
            writeEscaped(k.toString(), sb)
            sb.append("\": ")
            writeValue(value, d + 1, sb)
        }
        sb.append("\n")
        indent(d, sb)
        sb.append("}")
    }

    private fun writeList(l: List<*>, d: Int, sb: StringBuilder) {
        if (l.isEmpty()) {
            sb.append("[]")
            return
        }
        sb.append("[\n")
        var first = true
        for (item in l) {
            if (!first) sb.append(",\n")
            first = false
            indent(d + 1, sb)
            writeValue(item, d + 1, sb)
        }
        sb.append("\n")
        indent(d, sb)
        sb.append("]")
    }

    private fun indent(d: Int, sb: StringBuilder) {
        repeat(d) { sb.append(' ') }
    }

    private fun writeEscaped(s: String, sb: StringBuilder) {
        for (ch in s) {
            when {
                ch == '"' -> sb.append("\\\"")
                ch == '\\' -> sb.append("\\\\")
                ch == '\b' -> sb.append("\\b")
                ch == '\u000C' -> sb.append("\\f")
                ch == '\n' -> sb.append("\\n")
                ch == '\r' -> sb.append("\\r")
                ch == '\t' -> sb.append("\\t")
                ch < ' ' -> sb.append("\\u%04x".format(ch.code))
                else -> sb.append(ch)
            }
        }
    }
}
