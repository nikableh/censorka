package moe.nikableh.censorka.domain.metadata

/**
 * The XMP [packet] without the properties that hold a picture or describe a part the copy does not have: thumbnails, the
 * gain map, depth, a motion photo's video and content credentials. The photo's turn and size go too, since EXIF has the
 * copy's own. Null when it does not parse.
 */
internal fun cleanXmp(packet: ByteArray): ByteArray? {
    val root = XmlReader(packet.xmpText() ?: return null).read() ?: return null
    return root.clean()?.packet()
}

/**
 * [packet] with the properties of [added] in front of its own, since a file may hold only one. Each keeps the prefixes it
 * was written with. Null when either does not parse.
 */
internal fun mergeXmp(
    packet: ByteArray,
    added: ByteArray,
): ByteArray? {
    val root = XmlReader(packet.xmpText() ?: return null).read() ?: return null
    val descriptions = XmlReader(added.xmpText() ?: return null).read()?.descriptions(emptyList()) ?: return null
    return root.withDescriptions(descriptions)?.packet()
}

/** The rdf:Descriptions in this one, each with the namespaces declared around it. */
private fun XmlNode.Element.descriptions(outer: List<XmlAttribute>): List<XmlNode.Element> {
    val own = attributes.map { it.name.written }
    val declared = attributes + outer.filterNot { it.name.written in own }
    if (name.namespace == RDF && name.local == "Description") return listOf(XmlNode.Element(name, declared, children))
    val passed = declared.filter { it.declaredNamespace != null }
    return children.flatMap { if (it is XmlNode.Element) it.descriptions(passed) else emptyList() }
}

/** This one with [descriptions] first in its rdf:RDF, or null when it has none. */
private fun XmlNode.Element.withDescriptions(descriptions: List<XmlNode.Element>): XmlNode.Element? {
    if (name.namespace == RDF && name.local == "RDF") return XmlNode.Element(name, attributes, descriptions + children)
    for ((index, child) in children.withIndex()) {
        val merged = (child as? XmlNode.Element)?.withDescriptions(descriptions) ?: continue
        return XmlNode.Element(name, attributes, children.take(index) + merged + children.drop(index + 1))
    }
    return null
}

private fun XmlNode.Element.packet(): ByteArray {
    val out = StringBuilder("<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>")
    write(out)
    return out.append("<?xpacket end=\"w\"?>").toString().encodeToByteArray()
}

internal fun xmpKinds(packet: ByteArray): Set<MetadataKind> {
    val root = XmlReader(packet.xmpText() ?: return emptySet()).read() ?: return emptySet()
    return buildSet { root.collectKinds(this) }
}

/** Null for UTF-16, which no camera or phone writes. Android clears a hidden location to zero bytes, which XML forbids. */
private fun ByteArray.xmpText(): String? =
    if (size < 2 || this[0] == 0.toByte() ||
        this[1] == 0.toByte()
    ) {
        null
    } else {
        decodeToString().replace("\u0000", "")
    }

private class XmlName(
    val written: String,
    val namespace: String,
) {
    val local: String get() = written.substringAfter(':')
}

private class XmlAttribute(
    val name: XmlName,
    /** As written, with its character references. */
    val value: String,
) {
    val declaredNamespace: String? get() = value.takeIf { name.written == "xmlns" || name.written.startsWith("xmlns:") }
}

private sealed interface XmlNode {
    class Text(
        val raw: String,
    ) : XmlNode

    class Element(
        val name: XmlName,
        val attributes: List<XmlAttribute>,
        val children: List<XmlNode>,
    ) : XmlNode
}

private fun XmlNode.Element.clean(): XmlNode.Element? {
    if (name.isDropped() || children.any { it is XmlNode.Text && holdsEncodedData(it.raw) }) return null
    return XmlNode.Element(
        name,
        attributes.filterNot { attribute ->
            val declared = attribute.declaredNamespace
            if (declared != null) isDroppedNamespace(declared) else attribute.name.isDropped() || holdsEncodedData(attribute.value)
        },
        children.mapNotNull { if (it is XmlNode.Element) it.clean() else it },
    )
}

private fun XmlName.isDropped(): Boolean =
    isDroppedNamespace(namespace) ||
        (DROPPED_PROPERTIES[namespace]?.contains(local) == true) ||
        (namespace == GOOGLE_CAMERA && (local.startsWith("MotionPhoto") || local.startsWith("MicroVideo")))

private fun isDroppedNamespace(namespace: String): Boolean = DROPPED_NAMESPACES.any(namespace::startsWith)

private fun XmlNode.Element.write(out: StringBuilder) {
    out.append('<').append(name.written)
    for (attribute in attributes) {
        val quote = if ('"' in attribute.value) '\'' else '"'
        out
            .append(' ')
            .append(attribute.name.written)
            .append('=')
            .append(quote)
            .append(attribute.value)
            .append(quote)
    }
    if (children.isEmpty()) {
        out.append("/>")
        return
    }
    out.append('>')
    for (child in children) {
        when (child) {
            is XmlNode.Text -> out.append(child.raw)
            is XmlNode.Element -> child.write(out)
        }
    }
    out.append("</").append(name.written).append('>')
}

/** Every property is a child or an attribute of an rdf:Description. */
private fun XmlNode.Element.collectKinds(into: MutableSet<MetadataKind>) {
    if (name.namespace == RDF && name.local == "Description") {
        for (attribute in attributes) {
            if (attribute.declaredNamespace == null && attribute.value.isNotBlank()) attribute.name.kind()?.let(into::add)
        }
        for (child in children) if (child is XmlNode.Element && child.saysSomething()) child.name.kind()?.let(into::add)
    } else {
        children.forEach { if (it is XmlNode.Element) it.collectKinds(into) }
    }
}

private fun XmlNode.Element.saysSomething(): Boolean =
    attributes.any { it.name.namespace != RDF && it.declaredNamespace == null && it.value.isNotBlank() } ||
        children.any { if (it is XmlNode.Text) it.raw.isNotBlank() else (it as XmlNode.Element).saysSomething() }

private fun XmlName.kind(): MetadataKind? =
    when {
        namespace == RDF || namespace == XML || namespace.isEmpty() -> null
        local in DATE_PROPERTIES -> MetadataKind.Dates
        local in LOCATION_PROPERTIES || (local.startsWith("GPS") && local != "GPSVersionID") -> MetadataKind.Location
        local in CAMERA_PROPERTIES -> MetadataKind.Camera
        local in AUTHOR_PROPERTIES -> MetadataKind.Author
        else -> MetadataKind.Other
    }

/**
 * Reads the subset of XML that XMP uses and keeps text as written, so what is not dropped comes out unchanged. Null from
 * [read] for anything else, a document type above all, which could define its own entities.
 */
private class XmlReader(
    private val text: String,
) {
    private var at = 0

    fun read(): XmlNode.Element? =
        try {
            // Only the packet's own marks and white space stand before the root
            do {
                val skipped = skipInstruction() || skipSpace()
            } while (skipped)
            element(mapOf("xml" to XML), depth = 0)
        } catch (e: MalformedXml) {
            null
        }

    private fun element(
        outer: Map<String, String>,
        depth: Int,
    ): XmlNode.Element {
        if (depth > MAX_DEPTH) fail()
        expect("<")
        val written = name()
        val attributes = mutableListOf<Pair<String, String>>()
        while (true) {
            val spaced = skipSpace()
            if (peek("/>") || peek(">")) break
            if (!spaced) fail()
            val attribute = name()
            skipSpace()
            expect("=")
            skipSpace()
            val quote = next()
            if (quote != '"' && quote != '\'') fail()
            attributes += attribute to until(quote.toString())
        }
        val names = outer + attributes.mapNotNull { (key, value) -> key.declaredPrefix()?.let { it to value } }
        val element = XmlName(written, names[written.prefix()].orEmpty())
        // An attribute without a prefix has no namespace, whatever the default is
        val named =
            attributes.map { (key, value) ->
                XmlAttribute(
                    XmlName(
                        key,
                        if (':' in
                            key
                        ) {
                            names[key.prefix()].orEmpty()
                        } else {
                            ""
                        },
                    ),
                    value,
                )
            }
        if (peek("/>")) {
            expect("/>")
            return XmlNode.Element(element, named, emptyList())
        }
        expect(">")
        val children = mutableListOf<XmlNode>()
        while (!peek("</")) {
            when {
                skipInstruction() -> Unit
                peek("<!") -> fail()
                peek("<") -> children += element(names, depth + 1)
                else -> children += XmlNode.Text(text())
            }
        }
        expect("</")
        if (name() != written) fail()
        skipSpace()
        expect(">")
        return XmlNode.Element(element, named, children)
    }

    /** Skips a processing instruction or a comment. */
    private fun skipInstruction(): Boolean {
        when {
            peek("<?") -> until("?>")
            peek("<!--") -> until("-->")
            else -> return false
        }
        return true
    }

    private fun skipSpace(): Boolean {
        val start = at
        while (at < text.length && (text[at].isWhitespace() || text[at] == '\uFEFF')) at++
        return at > start
    }

    private fun name(): String {
        val start = at
        while (at < text.length && (text[at].isLetterOrDigit() || text[at] in ":_-.")) at++
        if (at == start) fail()
        return text.substring(start, at)
    }

    private fun text(): String {
        val end = text.indexOf('<', at)
        if (end < 0) fail()
        return text.substring(at, end).also { at = end }
    }

    private fun until(end: String): String {
        val found = text.indexOf(end, at)
        if (found < 0) fail()
        return text.substring(at, found).also { at = found + end.length }
    }

    private fun next(): Char = if (at < text.length) text[at++] else fail()

    private fun peek(expected: String): Boolean = text.startsWith(expected, at)

    private fun expect(expected: String) {
        if (!peek(expected)) fail()
        at += expected.length
    }

    private fun String.prefix(): String = substringBefore(':', missingDelimiterValue = "")

    private fun String.declaredPrefix(): String? =
        when {
            this == "xmlns" -> ""
            startsWith("xmlns:") -> substringAfter(':')
            else -> null
        }

    private fun fail(): Nothing = throw MalformedXml()
}

private class MalformedXml : Exception()

private const val MAX_DEPTH = 64
private const val XML = "http://www.w3.org/XML/1998/namespace"
private const val RDF = "http://www.w3.org/1999/02/22-rdf-syntax-ns#"
private const val GOOGLE_CAMERA = "http://ns.google.com/photos/1.0/camera/"

/** Compared by their start, since most have versions or parts after it. */
private val DROPPED_NAMESPACES =
    listOf(
        // Gain maps
        "http://ns.adobe.com/hdr-gain-map/",
        "http://ns.apple.com/HDRGainMap/",
        // The list of further images in the file, depth, and the original stored beside a portrait shot
        "http://ns.google.com/photos/1.0/container/",
        "http://ns.google.com/photos/1.0/depthmap/",
        "http://ns.google.com/photos/1.0/image/",
        "http://ns.google.com/photos/1.0/audio/",
        "http://ns.google.com/photos/dd/",
        "http://ns.apple.com/depthData/",
        "http://ns.apple.com/pixeldatainfo/",
        // Thumbnails
        "http://ns.adobe.com/xap/1.0/g/img/",
    )

private val DROPPED_PROPERTIES =
    mapOf(
        "http://ns.adobe.com/xap/1.0/" to setOf("Thumbnails"),
        // Points at a second packet, which is where depth and originals are stored
        "http://ns.adobe.com/xmp/note/" to setOf("HasExtendedXMP"),
        // Where the content credentials are
        "http://purl.org/dc/terms/" to setOf("provenance"),
        "http://ns.adobe.com/tiff/1.0/" to setOf("Orientation", "ImageWidth", "ImageLength"),
        "http://ns.adobe.com/exif/1.0/" to setOf("PixelXDimension", "PixelYDimension", "ColorSpace"),
        "http://ns.adobe.com/photoshop/1.0/" to setOf("ICCProfile"),
    )

private val LOCATION_PROPERTIES = setOf("City", "State", "Country", "CountryCode", "Location", "LocationCreated", "LocationShown")
private val DATE_PROPERTIES =
    setOf("CreateDate", "ModifyDate", "MetadataDate", "DateCreated", "DateTimeOriginal", "DateTimeDigitized", "GPSTimeStamp")
private val CAMERA_PROPERTIES =
    setOf("Make", "Model", "Lens", "LensModel", "LensInfo", "SerialNumber", "ExposureTime", "FNumber", "FocalLength", "ISOSpeedRatings")
private val AUTHOR_PROPERTIES =
    setOf(
        "creator",
        "rights",
        "title",
        "description",
        "subject",
        "Artist",
        "Copyright",
        "ImageDescription",
        "UserComment",
        "Headline",
        "Credit",
        "AuthorsPosition",
        "CaptionWriter",
        "Regions",
    )
