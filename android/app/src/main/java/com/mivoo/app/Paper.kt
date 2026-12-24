package com.mivoo.app

/** The paper a page asks for in its own @page rule: A4, an 80 or 58 mm receipt as long as its text, or a label. Millimetres. */
class Paper(html: String, page: String = "") {
    var width = 210f; private set
    var height: Float? = 297f; private set
    var margin = 14f; private set
    var landscape = false; private set

    init {
        // the page's own words first: a browser drops "80mm auto" from the rule it reports
        val rule = RULE.find(html)?.value ?: page
        SIZE.find(rule)?.value?.let { size ->
            landscape = size.contains("landscape", true)
            val mm = numbers(size)
            if (!size.contains("A4", true) && mm.isNotEmpty()) { width = mm[0]; height = mm.getOrNull(1); margin = 3f }
        }
        MARGIN.find(rule)?.value?.let { margin = numbers(it).firstOrNull() ?: 0f }
    }

    /** a roll of 80 or 58 mm: it can go straight to a receipt printer. A label (wider than it is high) can't */
    val receipt: Boolean get() = (width in 70f..82f || width in 56f..58.5f) && (height ?: 1000f) > width
    val dots: Int get() = if (width < 70f) 384 else 576

    companion object {
        private val RULE = Regex("""@page[^{]*\{[^}]*\}""")
        private val SIZE = Regex("""size:\s*[^;}]+""", RegexOption.IGNORE_CASE)
        private val MARGIN = Regex("""margin:\s*[^;}]+""", RegexOption.IGNORE_CASE)
        private fun numbers(s: String) = Regex("""(\d+(?:\.\d+)?)mm""").findAll(s).map { it.groupValues[1].toFloat() }.toList()
        /** the app sets the paper itself, so the page's rule must not add its margins a second time */
        fun without(html: String) = RULE.replace(html, "")
    }
}
