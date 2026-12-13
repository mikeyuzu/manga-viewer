package com.example.mangaviewer

import java.text.Normalizer

/** 「2」が「10」より前に来る自然順ソート。全角数字にも対応(漢数字は非対応) */
object NaturalOrder : Comparator<String> {
    private val chunk = Regex("[0-9]+|[^0-9]+")
    private val extension = Regex("\\.(jpe?g|png)$")

    override fun compare(a: String, b: String): Int {
        val x = split(a)
        val y = split(b)
        for (i in 0 until minOf(x.size, y.size)) {
            val bothNumbers = x[i][0] in '0'..'9' && y[i][0] in '0'..'9'
            val result =
                if (bothNumbers) x[i].toBigInteger().compareTo(y[i].toBigInteger())
                else x[i].compareTo(y[i])
            if (result != 0) return result
        }
        return if (x.size != y.size) x.size.compareTo(y.size) else a.compareTo(b)
    }

    private fun split(name: String): List<String> {
        val normalized = Normalizer.normalize(name, Normalizer.Form.NFKC)
            .lowercase()
            .replace(extension, "")
        return chunk.findAll(normalized).map { it.value }.toList()
    }
}
