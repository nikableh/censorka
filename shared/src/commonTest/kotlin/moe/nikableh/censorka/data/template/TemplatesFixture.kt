package moe.nikableh.censorka.data.template

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.template.Template
import moe.nikableh.censorka.domain.template.TemplateLayer
import okio.FileSystem
import okio.Path.Companion.toPath

internal object TemplatesFixture {
    fun v1Text(): String = FileSystem.SYSTEM.read("src/commonTest/fixtures/templates-v1.json".toPath()) { readUtf8() }

    fun v2Text(): String = FileSystem.SYSTEM.read("src/commonTest/fixtures/templates-v2.json".toPath()) { readUtf8() }

    /** What both fixtures hold. Version 1 also gave each stroke a tip, which is ignored. */
    val templates: List<Template> =
        listOf(
            Template(
                id = "b2c4f6a8",
                name = "Bank statement",
                imageSize = ImageSize(1080, 2400),
                layers =
                    listOf(
                        TemplateLayer(
                            LayerShape.Region(
                                listOf(
                                    RegionPart(
                                        CombineOp.Add,
                                        RegionPrimitive.Rectangle(Point(0.5f, 0.25f), 0.75f, 0.125f, 90f),
                                    ),
                                    RegionPart(
                                        CombineOp.Subtract,
                                        RegionPrimitive.Ellipse(Point(0.5f, 0.25f), 0.25f, 0.0625f, -12.5f),
                                    ),
                                ),
                            ),
                            RedactionStyle.Solid(0xFF0000),
                        ),
                        TemplateLayer(
                            LayerShape.Stroke(
                                listOf(Point(0.125f, 0.5f), Point(0.875f, 0.5f)),
                                0.03125f,
                                EndCaps.Flat,
                            ),
                            RedactionStyle.Blur(0.5f),
                        ),
                    ),
            ),
            Template(
                id = "1d3e5f70",
                name = "Chat screenshot",
                imageSize = ImageSize(1920, 1080),
                layers =
                    listOf(
                        TemplateLayer(
                            LayerShape.Stroke(
                                listOf(Point(0.25f, 0.25f), Point(0.375f, 0.3125f), Point(0.5f, 0.25f)),
                                0.015625f,
                                EndCaps.Round,
                            ),
                            RedactionStyle.Pixelate(0.25f),
                        ),
                        TemplateLayer(
                            LayerShape.Region(
                                listOf(
                                    RegionPart(
                                        CombineOp.Add,
                                        RegionPrimitive.Lasso(listOf(Point(0f, 0f), Point(0.5f, 0f), Point(0.25f, 0.5f))),
                                    ),
                                    RegionPart(
                                        CombineOp.Subtract,
                                        RegionPrimitive.Polygon(
                                            listOf(Point(0.125f, 0.0625f), Point(0.375f, 0.0625f), Point(0.25f, 0.25f)),
                                        ),
                                    ),
                                    RegionPart(
                                        CombineOp.Add,
                                        RegionPrimitive.Ellipse(Point(0.75f, 0.75f), 0.125f, 0.25f),
                                    ),
                                ),
                            ),
                            RedactionStyle.SmartFill,
                        ),
                        TemplateLayer(
                            LayerShape.Region(
                                listOf(
                                    RegionPart(
                                        CombineOp.Add,
                                        RegionPrimitive.Polygon(
                                            listOf(Point(0.5f, 0.5f), Point(0.75f, 0.5f), Point(0.75f, 0.75f), Point(0.5f, 0.75f)),
                                        ),
                                    ),
                                ),
                            ),
                            RedactionStyle.Solid(RedactionStyle.BLACK),
                        ),
                    ),
            ),
        )
}
