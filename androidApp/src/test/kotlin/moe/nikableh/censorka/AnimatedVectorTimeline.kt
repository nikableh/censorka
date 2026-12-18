package moe.nikableh.censorka

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** An animated vector drawable read the way Android builds its timeline, not the way the XML seems to say. */
class AnimatedVectorTimeline(
    path: String,
) {
    class Step(
        val target: String,
        val property: String,
        val start: Long,
        val end: Long,
        val from: Float,
        val to: Float,
    )

    val document: Document =
        DocumentBuilderFactory
            .newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(File(path))

    val steps: List<Step> =
        document.documentElement.children().filter { it.localName == "target" }.flatMap { target ->
            val animation =
                target
                    .children()
                    .single()
                    .children()
                    .single()
            animation.steps(target.getAttributeNS(ANDROID, "name"), 0)
        }

    val sets: List<Element>
        get() {
            val sets = document.getElementsByTagName("set")
            return (0 until sets.length).map { sets.item(it) as Element }
        }

    /** The `name`d path or group in the drawable. */
    fun element(name: String): Element =
        listOf("path", "group").firstNotNullOf { tag ->
            val nodes = document.getElementsByTagName(tag)
            (0 until nodes.length).map { nodes.item(it) as Element }.firstOrNull { it.getAttributeNS(ANDROID, "name") == name }
        }

    // AnimatorInflater reads only `ordering` on a <set>, so a startOffset there never takes effect
    private fun Element.steps(
        target: String,
        from: Long,
    ): List<Step> =
        when (localName) {
            "objectAnimator" -> {
                val start = from + long("startOffset")
                listOf(
                    Step(
                        target = target,
                        property = getAttributeNS(ANDROID, "propertyName"),
                        start = start,
                        end = start + long("duration"),
                        from = getAttributeNS(ANDROID, "valueFrom").toFloat(),
                        to = getAttributeNS(ANDROID, "valueTo").toFloat(),
                    ),
                )
            }

            "set" -> {
                var next = from
                val sequential = getAttributeNS(ANDROID, "ordering") == "sequentially"
                children().flatMap { child ->
                    val steps = child.steps(target, if (sequential) next else from)
                    if (sequential) next = steps.maxOf { it.end }
                    steps
                }
            }

            else -> {
                emptyList()
            }
        }

    private fun Element.long(name: String) = getAttributeNS(ANDROID, name).ifEmpty { "0" }.toLong()

    private fun Element.children(): List<Element> = (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>()

    companion object {
        const val ANDROID = "http://schemas.android.com/apk/res/android"
    }
}
