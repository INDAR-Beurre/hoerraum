package de.hoerraum

import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.rules.ExternalResource
import org.w3c.dom.Element

/** Reads the texts straight from the resource files, no Android needed. */
class FileWords(language: String) : WordSource {
    val texts = mutableMapOf<String, String>()
    val counted = mutableMapOf<String, Map<String, String>>()

    init {
        val folder = if (language == "en") "values" else "values-$language"
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$folder/strings.xml")).documentElement
        for (index in 0 until root.childNodes.length) {
            val node = root.childNodes.item(index) as? Element ?: continue
            val name = node.getAttribute("name")
            if (node.tagName == "string") check(texts.put(name, plain(node)) == null) { "$name twice" }
            else counted[name] = node.getElementsByTagName("item").let { items ->
                (0 until items.length).map { items.item(it) as Element }.associate { it.getAttribute("quantity") to plain(it) }
            }
        }
    }

    private fun plain(node: Element) = node.textContent.replace("\\'", "'").replace("\\\"", "\"")

    override fun text(id: Int, vararg values: Any) = texts.getValue(strings.getValue(id)).let {
        if (values.isEmpty()) it else String.format(Locale.ROOT, it, *values)
    }

    override fun count(id: Int, number: Int): String {
        val forms = counted.getValue(plurals.getValue(id))
        return String.format(Locale.ROOT, forms["one"].takeIf { number == 1 } ?: forms.getValue("other"), number)
    }

    override fun pattern(locale: Locale, withYear: Boolean) = if (withYear) "d. MMM y" else "d. MMM"

    private companion object {
        fun names(of: Class<*>) = of.fields.associate { it.getInt(null) to it.name }
        val strings by lazy { names(R.string::class.java) }
        val plurals by lazy { names(R.plurals::class.java) }
    }
}

class SpeaksGerman : ExternalResource() {
    override fun before() { Words.source = FileWords("de") }
}
