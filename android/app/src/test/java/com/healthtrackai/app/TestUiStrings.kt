package com.healthtrackai.app

import com.healthtrackai.app.core.presentation.UiStrings
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/** Resolve the real default resources in JVM tests without an Android Context. */
object TestUiStrings : UiStrings {
    private val document by lazy {
        val file = listOf(File("src/main/res/values/strings.xml"), File("app/src/main/res/values/strings.xml"))
            .first { it.isFile }
        DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newDocumentBuilder().parse(file)
    }
    private fun name(type: Class<*>, id: Int) = type.fields.first { it.getInt(null) == id }.name
    private fun value(tag: String, resource: String): String {
        val nodes = document.getElementsByTagName(tag)
        val element = (0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element }
            .first { it.getAttribute("name") == resource }
        return if (tag == "plurals") {
            val items = element.getElementsByTagName("item")
            (0 until items.length).map { items.item(it) as org.w3c.dom.Element }
                .first { it.getAttribute("quantity") == "other" }.textContent
        } else element.textContent
    }
    private fun format(value: String, args: Array<out Any>) =
        String.format(Locale.forLanguageTag("vi"), value.replace("\\'", "'").replace("\\\"", "\""), *args)
    override fun get(id: Int, vararg args: Any): String = format(value("string", name(R.string::class.java, id)), args)
    override fun quantity(id: Int, count: Int, vararg args: Any): String =
        format(value("plurals", name(R.plurals::class.java, id)), args)
}
