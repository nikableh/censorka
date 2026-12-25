package moe.nikableh.censorka.data.draft

import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.history.HistoryStep
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.Buffer
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileDraftRepositoryTest {
    private val fileSystem = FileSystem.SYSTEM
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "censorka-draft-${Random.nextLong().toULong().toString(16)}"
    private val draftDir = root / "draft"
    private val damagedDir = root / "draft-damaged"
    private val imageFile = draftDir / "images" / DraftFixtures.imageId.value
    private val fixtureDir = "src/commonTest/fixtures/draft".toPath()
    private val fixtureText: String by lazy { fileSystem.read(fixtureDir / "draft.json") { readUtf8() } }

    @BeforeTest
    fun createRoot() {
        fileSystem.createDirectories(root)
    }

    @AfterTest
    fun deleteRoot() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    private fun TestScope.repository(files: FileSystem = fileSystem) =
        FileDraftRepository(
            files,
            AppPaths(
                settingsFile = (root / "settings.json").toString(),
                draftDir = draftDir.toString(),
                exportCacheDir = "",
                captureDir = "",
                fontsDir = "",
                crashReportFile = "",
            ),
            AppDispatchers(StandardTestDispatcher(testScheduler), StandardTestDispatcher(testScheduler)),
        )

    private fun copyFixture() {
        fileSystem.createDirectories(draftDir)
        fileSystem.copy(fixtureDir / "draft.json", draftDir / "draft.json")
        fileSystem.copy(fixtureDir / "source", draftDir / "source")
        writeImageFile()
    }

    private fun writeDraftFolder(
        json: String?,
        withSource: Boolean = true,
    ) {
        fileSystem.createDirectories(draftDir)
        if (json != null) fileSystem.write(draftDir / "draft.json") { writeUtf8(json) }
        if (withSource) fileSystem.write(draftDir / "source") { writeUtf8("pixels") }
        writeImageFile()
    }

    /** The added image of [DraftFixtures.draft], without which it is damaged. */
    private fun writeImageFile() {
        fileSystem.createDirectories(imageFile.parent!!)
        fileSystem.write(imageFile) { writeUtf8("more pixels") }
    }

    private fun fixtureWith(
        old: String,
        new: String,
    ): String {
        assertTrue(old in fixtureText, "Fixture has no $old")
        return fixtureText.replaceFirst(old, new)
    }

    private fun readDraftJson() = Json.parseToJsonElement(fileSystem.read(draftDir / "draft.json") { readUtf8() }).jsonObject

    private fun draftOf(history: History) = Draft(SourceInfo("image/png"), history, hasUnexportedChanges = true)

    private val size = ImageSize(400, 300)

    private fun strokeShape(vararg points: Point) = LayerShape.Stroke.single(points.toList(), 8f, EndCaps.Round)

    private fun rectangleShape(width: Float) =
        LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(100f, 100f), width, 40f))))

    @Test
    fun noDraftIsNone() =
        runTest {
            val repository = repository()
            assertEquals(DraftStatus.None, repository.status.first())
            assertNull(repository.load())
        }

    @Test
    fun readsTheFixture() =
        runTest {
            copyFixture()
            val repository = repository()
            assertEquals(DraftStatus.Restorable(layerCount = 6), repository.status.first())
            assertEquals(DraftFixtures.draft, repository.load())
        }

    @Test
    fun roundTripKeepsEveryStepLabelCurrentIndexAndRedoSteps() =
        runTest {
            val repository = repository()
            assertTrue(repository.writeSource(Buffer().writeUtf8("pixels")))
            assertTrue(repository.writeImage(DraftFixtures.imageId, Buffer().writeUtf8("more pixels")))
            assertTrue(repository.save(DraftFixtures.draft))
            assertEquals(DraftFixtures.draft, repository.load())
            assertEquals(DraftStatus.Restorable(layerCount = 6), repository.status.first())
            assertEquals("pixels", fileSystem.read(draftDir / "source") { readUtf8() })
        }

    @Test
    fun writingTheFixtureDraftGivesTheFixtureLayerKeys() =
        runTest {
            val repository = repository()
            assertTrue(repository.save(DraftFixtures.draft))
            val fixture = Json.parseToJsonElement(fixtureText).jsonObject
            val written = readDraftJson()
            assertEquals(
                fixture
                    .getValue("layers")
                    .jsonObject.keys
                    .toList(),
                written
                    .getValue("layers")
                    .jsonObject.keys
                    .toList(),
            )
            assertEquals(
                fixture.getValue("steps").jsonArray.map { it.jsonObject.getValue("layers") },
                written.getValue("steps").jsonArray.map { it.jsonObject.getValue("layers") },
            )
        }

    @Test
    fun unknownKeysFromALaterVersionAreIgnored() =
        runTest {
            val text =
                fixtureWith(""""hasUnexportedChanges": true,""", """"hasUnexportedChanges": true, "thumbnail": {"width": 64},""")
                    .replaceFirst(""""locked": false,""", """"locked": false, "blendMode": "multiply",""")
            writeDraftFolder(text)
            assertEquals(DraftFixtures.draft, repository().load())
        }

    @Test
    fun oneKeyNeverNamesTwoContentsOfALayer() =
        runTest {
            val a = Layer(LayerId(1), 1, strokeShape(Point(1f, 1f), Point(2f, 2f)))
            val b = a.copy(shape = rectangleShape(50f), number = 1)
            val document = Document(size, nextLayerId = 2, nextStrokeNumber = 2)
            // Built by hand, because record alone cannot give id 1 the contents A, then B, then A again in one history.
            val history =
                History(
                    listOf(
                        HistoryStep(HistoryLabel.Opened, Document(size)),
                        HistoryStep(HistoryLabel.AddStroke(a.ref), document.copy(layers = listOf(a))),
                        HistoryStep(HistoryLabel.Resize(a.ref), document.copy(layers = listOf(b))),
                        HistoryStep(HistoryLabel.Resize(a.ref), document.copy(layers = listOf(a))),
                    ),
                    current = 3,
                )
            val repository = repository()
            assertTrue(repository.writeSource(Buffer().writeUtf8("pixels")))
            assertTrue(repository.save(draftOf(history)))
            val json = readDraftJson()
            assertEquals(
                listOf("1:1", "1:2"),
                json
                    .getValue("layers")
                    .jsonObject.keys
                    .toList(),
            )
            assertEquals(
                listOf(listOf(), listOf("1:1"), listOf("1:2"), listOf("1:1")),
                json.getValue("steps").jsonArray.map { step ->
                    (step.jsonObject.getValue("layers") as JsonArray).map { it.jsonPrimitive.content }
                },
            )
            assertEquals(draftOf(history), repository.load())
        }

    @Test
    fun aLayerRecordedAgainAfterUndoingItsCreationKeepsItsOwnContent() =
        runTest {
            val opened = Document(size)
            val (withStroke, _) = opened.addLayer(strokeShape(Point(10f, 10f), Point(90f, 90f)).withStyle(RedactionStyle.Blur()))
            val strokeBranch = History.start(opened).record(HistoryLabel.AddStroke(withStroke.layers[0].ref), withStroke)
            val undone = strokeBranch.undo()
            val (withRegion, region) = opened.addLayer(rectangleShape(120f).withStyle(RedactionStyle.SmartFill))
            val regionBranch = undone.record(HistoryLabel.AddRegion(region.ref, SelectionShape.Rectangle), withRegion)
            assertEquals(withStroke.layers[0].id, region.id)
            assertNotEquals(withStroke.layers[0], region)

            val repository = repository()
            assertTrue(repository.writeSource(Buffer().writeUtf8("pixels")))
            for (history in listOf(strokeBranch, undone, regionBranch)) {
                assertTrue(repository.save(draftOf(history)))
                assertEquals(draftOf(history), repository.load())
            }
            val layers = readDraftJson().getValue("layers").jsonObject
            assertEquals(setOf("1:1"), layers.keys)
            assertEquals(
                "region",
                layers
                    .getValue("1:1")
                    .jsonObject
                    .getValue("shape")
                    .jsonObject
                    .getValue("type")
                    .jsonPrimitive.content,
            )
            assertEquals(DraftStatus.Restorable(layerCount = 1), repository.status.first())
        }

    @Test
    fun aDraftTheFormatCannotReadBackIsRefusedAndThePreviousOneStays() =
        runTest {
            val repository = repository()
            assertTrue(repository.writeSource(Buffer().writeUtf8("pixels")))
            assertTrue(repository.writeImage(DraftFixtures.imageId, Buffer().writeUtf8("more pixels")))
            assertTrue(repository.save(DraftFixtures.draft))
            val (emptyRegion, _) = Document(size).addLayer(LayerShape.Region(emptyList()))
            assertFalse(repository.save(draftOf(History.start(emptyRegion))))
            val subtractFirst =
                LayerShape.Region(listOf(RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(5f, 5f), 4f, 4f))))
            val (subtracting, _) = Document(size).addLayer(subtractFirst)
            assertFalse(repository.save(draftOf(History.start(subtracting))))
            val (once, layer) = Document(size).addLayer(rectangleShape(10f))
            assertFalse(repository.save(draftOf(History.start(once.copy(layers = listOf(layer, layer.copy(number = 2)))))))
            assertFalse(repository.save(draftOf(History.start(Document(ImageSize(0, 10))))))
            val (bad, _) = Document(size).addLayer(strokeShape(Point(Float.NaN, 1f)))
            assertFalse(repository.save(draftOf(History.start(bad))))
            val (infinite, _) = Document(size).addLayer(rectangleShape(Float.POSITIVE_INFINITY))
            assertFalse(repository.save(draftOf(History.start(infinite))))
            assertFalse(repository.save(draftOf(History.start(Document(size)).record(HistoryLabel.Crop, Document(ImageSize(1, 1))))))
            assertEquals(DraftFixtures.draft, repository.load())
        }

    @Test
    fun tornWritesKeepThePreviousDraft() =
        runTest {
            repository().apply {
                assertTrue(writeSource(Buffer().writeUtf8("pixels")))
                assertTrue(writeImage(DraftFixtures.imageId, Buffer().writeUtf8("more pixels")))
                assertTrue(save(DraftFixtures.draft))
            }
            val newer = draftOf(History.start(Document(size)))
            val failures: List<FailingFileSystem.() -> Unit> =
                listOf(
                    { failWritesAfterBytes = 10 },
                    { failWritesAfterBytes = 0 },
                    { failFlush = true },
                    { failMove = true },
                    { failMoveFromTemp = true },
                )
            for (fail in failures) {
                val failing = FailingFileSystem(fileSystem).apply(fail)
                val repository = repository(failing)
                assertFalse(repository.save(newer))
                assertFalse(repository.writeSource(Buffer().writeUtf8("other pixels")))
                assertEquals(DraftFixtures.draft, repository().load())
                assertEquals("pixels", fileSystem.read(draftDir / "source") { readUtf8() })
                assertEquals(listOf("draft.json", "images", "source"), fileSystem.list(draftDir).map { it.name }.sorted())
            }
        }

    @Test
    fun movingOverAnExistingFileFallsBackToDeleteAndMove() =
        runTest {
            val failing = FailingFileSystem(fileSystem).apply { refuseMoveOverExisting = true }
            val repository = repository(failing)
            assertTrue(repository.writeSource(Buffer().writeUtf8("first")))
            assertTrue(repository.writeSource(Buffer().writeUtf8("second")))
            assertTrue(repository.save(DraftFixtures.draft))
            val newer = draftOf(History.start(Document(size)))
            assertTrue(repository.save(newer))
            assertEquals(newer, repository.load())
            assertEquals("second", fileSystem.read(draftDir / "source") { readUtf8() })
        }

    @Test
    fun statusFollowsChangesMadeThroughTheRepository() =
        runTest {
            val repository = repository()
            repository.status.test {
                assertEquals(DraftStatus.None, awaitItem())
                repository.writeSource(Buffer().writeUtf8("pixels"))
                repository.writeImage(DraftFixtures.imageId, Buffer().writeUtf8("more pixels"))
                repository.save(DraftFixtures.draft)
                assertEquals(DraftStatus.Restorable(layerCount = 6), awaitItem())
                assertTrue(repository.discard())
                assertEquals(DraftStatus.None, awaitItem())
                assertFalse(fileSystem.exists(draftDir))
            }
        }

    @Test
    fun aDraftWithoutTheFileOfAnAddedImageIsDamaged() =
        runTest {
            copyFixture()
            fileSystem.delete(imageFile)
            assertNull(repository().load())
            assertEquals(DraftStatus.Damaged, repository().status.first())
        }

    @Test
    fun anAddedImageIsCopiedIntoTheDraftAndGoesWithIt() =
        runTest {
            val repository = repository()
            val id = ImageId("one")
            assertFalse(repository.writeImage(id, Buffer().writeUtf8("early")), "No draft to hold it")
            assertFalse(fileSystem.exists(draftDir))

            repository.writeSource(Buffer().writeUtf8("pixels"))
            assertTrue(repository.writeImage(id, Buffer().writeUtf8("more pixels")))
            assertEquals("more pixels", fileSystem.read(repository.imagePath(id).toPath()) { readUtf8() })
            repository.deleteImage(id)
            assertFalse(fileSystem.exists(repository.imagePath(id).toPath()))

            val failing = repository(FailingFileSystem(fileSystem).apply { failWritesAfterBytes = 3 })
            assertFalse(failing.writeImage(id, Buffer().writeUtf8("more pixels")))
            assertEquals(emptyList(), fileSystem.list(draftDir / "images"))

            assertTrue(repository.writeImage(id, Buffer().writeUtf8("more pixels")))
            assertTrue(repository.discard())
            assertFalse(fileSystem.exists(draftDir))
        }

    @Test
    fun aFolderWithOnlyTheSourceIsNoDraft() =
        runTest {
            writeDraftFolder(json = null)
            assertEquals(DraftStatus.None, repository().status.first())
            assertTrue(fileSystem.exists(draftDir / "source"))
        }

    @Test
    fun brokenJsonIsDamaged() = runTest { assertDamaged(fixtureText.take(500)) }

    @Test
    fun aStepThatFailsToReadIsDamaged() = runTest { assertDamaged(fixtureWith(""""nextLayerId": 3,""", """"nextLayerId": "three",""")) }

    @Test
    fun aStepNamingAMissingLayerIsDamaged() =
        runTest {
            assertDamaged(fixtureWith(""""layers": ["1:1", "2:1"]""", """"layers": ["1:1", "2:9"]"""))
        }

    @Test
    fun aCurrentIndexOutsideTheStepsIsDamaged() = runTest { assertDamaged(fixtureWith(""""current": 14""", """"current": 24""")) }

    @Test
    fun anUnknownLabelTypeIsDamaged() = runTest { assertDamaged(fixtureWith(""""type": "crop"""", """"type": "sharpen"""")) }

    @Test
    fun anUnknownEnumValueIsDamaged() = runTest { assertDamaged(fixtureWith(""""caps": "flat"""", """"caps": "triangle"""")) }

    @Test
    fun aRegionWithoutPartsIsDamaged() =
        runTest {
            val text = fixtureText.replace(Regex("""\{\s*"op": "add",\s*"primitive": \{ "type": "lasso"[^}]*}\s*}"""), "")
            assertNotEquals(fixtureText, text)
            assertDamaged(text)
        }

    @Test
    fun aNewerFormatVersionIsDamaged() =
        runTest {
            assertDamaged(
                fixtureWith(""""formatVersion": ${DraftCodec.FORMAT_VERSION}""", """"formatVersion": ${DraftCodec.FORMAT_VERSION + 1}"""),
            )
        }

    @Test
    fun aMissingFormatVersionIsDamaged() = runTest { assertDamaged(fixtureWith(""""formatVersion": ${DraftCodec.FORMAT_VERSION},""", "")) }

    @Test
    fun aNanLiteralIsDamaged() = runTest { assertDamaged(fixtureWith(""""straightenDegrees": 2.5""", """"straightenDegrees": NaN""")) }

    @Test
    fun aQuotedNanIsDamaged() = runTest { assertDamaged(fixtureWith(""""previewOpacity": 0.5""", """"previewOpacity": "NaN"""")) }

    @Test
    fun anOverflowingNumberIsDamaged() = runTest { assertDamaged(fixtureWith(""""width": 24""", """"width": 1e999""")) }

    @Test
    fun aMissingSourceIsDamaged() = runTest { assertDamaged(fixtureText, withSource = false) }

    @Test
    fun aDamagedDraftReplacesAnOlderDamagedOne() =
        runTest {
            fileSystem.createDirectories(damagedDir)
            fileSystem.write(damagedDir / "old") { writeUtf8("old") }
            assertDamaged("not json")
            assertFalse(fileSystem.exists(damagedDir / "old"))
        }

    @Test
    fun aReadableDraftWinsOverAnOlderDamagedOne() =
        runTest {
            fileSystem.createDirectories(damagedDir)
            fileSystem.write(damagedDir / "draft.json") { writeUtf8("not json") }
            copyFixture()
            assertEquals(DraftStatus.Restorable(layerCount = 6), repository().status.first())
            assertTrue(fileSystem.exists(damagedDir / "draft.json"))
        }

    @Test
    fun aDraftThatCannotBeReadStaysWhereItIs() =
        runTest {
            copyFixture()
            val failing = FailingFileSystem(fileSystem).apply { failReads = true }
            val repository = repository(failing)
            assertNotEquals(DraftStatus.None, repository.status.first())
            assertNull(repository.load())
            assertEquals(fixtureText, fileSystem.read(draftDir / "draft.json") { readUtf8() })
            assertTrue(fileSystem.exists(draftDir / "source"))
            assertFalse(fileSystem.exists(damagedDir))

            failing.failReads = false
            assertEquals(DraftStatus.Restorable(layerCount = 6), repository.status.first())
            assertEquals(DraftFixtures.draft, repository.load())
        }

    @Test
    fun aDraftWhoseFilesCannotBeCheckedStaysWhereItIs() =
        runTest {
            copyFixture()
            val failing = FailingFileSystem(fileSystem).apply { failMetadata = true }
            val repository = repository(failing)
            assertNotEquals(DraftStatus.None, repository.status.first())
            assertNull(repository.load())
            failing.failMetadata = false
            assertFalse(fileSystem.exists(damagedDir))
            assertEquals(listOf("draft.json", "images", "source"), fileSystem.list(draftDir).map { it.name }.sorted())
            assertEquals(DraftStatus.Restorable(layerCount = 6), repository.status.first())
        }

    @Test
    fun aDraftLeftUnderItsOldNameIsPutBack() =
        runTest {
            copyFixture()
            fileSystem.atomicMove(draftDir / "draft.json", draftDir / "draft.json.old")
            assertEquals(DraftStatus.Restorable(layerCount = 6), repository().status.first())
            assertEquals(listOf("draft.json", "images", "source"), fileSystem.list(draftDir).map { it.name }.sorted())

            fileSystem.atomicMove(draftDir / "draft.json", draftDir / "draft.json.old")
            assertEquals(DraftFixtures.draft, repository().load())
            assertEquals(listOf("draft.json", "images", "source"), fileSystem.list(draftDir).map { it.name }.sorted())

            fileSystem.atomicMove(draftDir / "source", draftDir / "source.old")
            assertEquals(DraftStatus.Restorable(layerCount = 6), repository().status.first())
            assertEquals(listOf("draft.json", "images", "source"), fileSystem.list(draftDir).map { it.name }.sorted())
            assertFalse(fileSystem.exists(damagedDir))
        }

    @Test
    fun discardAndDismissReportDeleteFailures() =
        runTest {
            copyFixture()
            fileSystem.createDirectories(damagedDir)
            fileSystem.write(damagedDir / "draft.json") { writeUtf8("not json") }
            val failing = repository(FailingFileSystem(fileSystem).apply { failDelete = true })
            assertFalse(failing.discard())
            assertFalse(failing.dismissDamaged())
            assertTrue(fileSystem.exists(draftDir / "draft.json"))
            assertTrue(fileSystem.exists(damagedDir / "draft.json"))
            assertTrue(repository().discard())
            assertTrue(repository().dismissDamaged())
            assertTrue(repository().discard())
            assertFalse(fileSystem.exists(draftDir))
            assertFalse(fileSystem.exists(damagedDir))
        }

    private suspend fun TestScope.assertDamaged(
        json: String,
        withSource: Boolean = true,
    ) {
        writeDraftFolder(json, withSource)
        val repository = repository()
        assertNull(repository.load())
        assertEquals(DraftStatus.Damaged, repository.status.first())
        assertFalse(fileSystem.exists(draftDir))
        assertEquals(json, fileSystem.read(damagedDir / "draft.json") { readUtf8() })

        // A second collection, and a fresh repository after process death, must not move or lose anything again.
        assertEquals(DraftStatus.Damaged, repository.status.first())
        assertEquals(DraftStatus.Damaged, repository().status.first())
        assertEquals(json, fileSystem.read(damagedDir / "draft.json") { readUtf8() })
        assertNull(repository.load())

        assertTrue(repository.dismissDamaged())
        assertFalse(fileSystem.exists(damagedDir))
        assertEquals(DraftStatus.None, repository.status.first())
    }
}
