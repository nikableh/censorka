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
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.history.HistoryStep
import moe.nikableh.censorka.domain.id.CountingIds
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppPaths
import okio.Buffer
import okio.FileMetadata
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileDraftRepositoryTest {
    private val fileSystem = FileSystem.SYSTEM
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "censorka-draft-${Random.nextLong().toULong().toString(16)}"
    private val draftsDir = root / "drafts"
    private val draftDir = draftsDir / DRAFT_ID.value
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
                draftsDir = draftsDir.toString(),
                exportCacheDir = "",
                captureDir = "",
                fontsDir = "",
                crashReportFile = "",
            ),
            AppDispatchers(StandardTestDispatcher(testScheduler), StandardTestDispatcher(testScheduler)),
            CountingIds(),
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

    private fun draftOf(history: History) = Draft(SourceInfo("image/png"), history)

    /** Of the one draft there. */
    private suspend fun FileDraftRepository.layerCount() = assertIs<StoredDraft.Restorable>(drafts.first().single()).document.layers.size

    private val size = ImageSize(400, 300)

    private fun strokeShape(vararg points: Point) = LayerShape.Stroke.single(points.toList(), 8f, EndCaps.Round)

    private fun rectangleShape(width: Float) =
        LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(100f, 100f), width, 40f))))

    @Test
    fun noDraftIsNone() =
        runTest {
            val repository = repository()
            assertTrue(repository.drafts.first().isEmpty())
            assertNull(repository.load(DRAFT_ID))
        }

    @Test
    fun readsTheFixture() =
        runTest {
            copyFixture()
            val repository = repository()
            assertEquals(6, repository.layerCount())
            assertEquals(DraftFixtures.draft, repository.load(DRAFT_ID))
        }

    @Test
    fun roundTripKeepsEveryStepLabelCurrentIndexAndRedoSteps() =
        runTest {
            val repository = repository()
            assertTrue(repository.writeSource(DRAFT_ID, Buffer().writeUtf8("pixels")))
            assertTrue(repository.writeImage(DRAFT_ID, DraftFixtures.imageId, Buffer().writeUtf8("more pixels")))
            assertTrue(repository.save(DRAFT_ID, DraftFixtures.draft))
            assertEquals(DraftFixtures.draft, repository.load(DRAFT_ID))
            assertEquals(6, repository.layerCount())
            assertEquals("pixels", fileSystem.read(draftDir / "source") { readUtf8() })
        }

    @Test
    fun writingTheFixtureDraftGivesTheFixtureLayerKeys() =
        runTest {
            val repository = repository()
            assertTrue(repository.save(DRAFT_ID, DraftFixtures.draft))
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
                fixtureWith(""""current": 14,""", """"current": 14, "thumbnail": {"width": 64},""")
                    .replaceFirst(""""locked": false,""", """"locked": false, "blendMode": "multiply",""")
            writeDraftFolder(text)
            assertEquals(DraftFixtures.draft, repository().load(DRAFT_ID))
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
            assertTrue(repository.writeSource(DRAFT_ID, Buffer().writeUtf8("pixels")))
            assertTrue(repository.save(DRAFT_ID, draftOf(history)))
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
            assertEquals(draftOf(history), repository.load(DRAFT_ID))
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
            assertTrue(repository.writeSource(DRAFT_ID, Buffer().writeUtf8("pixels")))
            for (history in listOf(strokeBranch, undone, regionBranch)) {
                assertTrue(repository.save(DRAFT_ID, draftOf(history)))
                assertEquals(draftOf(history), repository.load(DRAFT_ID))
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
            assertEquals(1, repository.layerCount())
        }

    @Test
    fun aDraftTheFormatCannotReadBackIsRefusedAndThePreviousOneStays() =
        runTest {
            val repository = repository()
            assertTrue(repository.writeSource(DRAFT_ID, Buffer().writeUtf8("pixels")))
            assertTrue(repository.writeImage(DRAFT_ID, DraftFixtures.imageId, Buffer().writeUtf8("more pixels")))
            assertTrue(repository.save(DRAFT_ID, DraftFixtures.draft))
            val (emptyRegion, _) = Document(size).addLayer(LayerShape.Region(emptyList()))
            assertFalse(repository.save(DRAFT_ID, draftOf(History.start(emptyRegion))))
            val subtractFirst =
                LayerShape.Region(listOf(RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(5f, 5f), 4f, 4f))))
            val (subtracting, _) = Document(size).addLayer(subtractFirst)
            assertFalse(repository.save(DRAFT_ID, draftOf(History.start(subtracting))))
            val (once, layer) = Document(size).addLayer(rectangleShape(10f))
            assertFalse(repository.save(DRAFT_ID, draftOf(History.start(once.copy(layers = listOf(layer, layer.copy(number = 2)))))))
            assertFalse(repository.save(DRAFT_ID, draftOf(History.start(Document(ImageSize(0, 10))))))
            val (bad, _) = Document(size).addLayer(strokeShape(Point(Float.NaN, 1f)))
            assertFalse(repository.save(DRAFT_ID, draftOf(History.start(bad))))
            val (infinite, _) = Document(size).addLayer(rectangleShape(Float.POSITIVE_INFINITY))
            assertFalse(repository.save(DRAFT_ID, draftOf(History.start(infinite))))
            assertFalse(
                repository.save(DRAFT_ID, draftOf(History.start(Document(size)).record(HistoryLabel.Crop, Document(ImageSize(1, 1))))),
            )
            assertEquals(DraftFixtures.draft, repository.load(DRAFT_ID))
        }

    @Test
    fun tornWritesKeepThePreviousDraft() =
        runTest {
            repository().apply {
                assertTrue(writeSource(DRAFT_ID, Buffer().writeUtf8("pixels")))
                assertTrue(writeImage(DRAFT_ID, DraftFixtures.imageId, Buffer().writeUtf8("more pixels")))
                assertTrue(save(DRAFT_ID, DraftFixtures.draft))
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
                assertFalse(repository.save(DRAFT_ID, newer))
                assertFalse(repository.writeSource(DRAFT_ID, Buffer().writeUtf8("other pixels")))
                assertEquals(DraftFixtures.draft, repository().load(DRAFT_ID))
                assertEquals("pixels", fileSystem.read(draftDir / "source") { readUtf8() })
                assertEquals(listOf("draft.json", "images", "source"), fileSystem.list(draftDir).map { it.name }.sorted())
            }
        }

    @Test
    fun movingOverAnExistingFileFallsBackToDeleteAndMove() =
        runTest {
            val failing = FailingFileSystem(fileSystem).apply { refuseMoveOverExisting = true }
            val repository = repository(failing)
            assertTrue(repository.writeSource(DRAFT_ID, Buffer().writeUtf8("first")))
            assertTrue(repository.writeSource(DRAFT_ID, Buffer().writeUtf8("second")))
            assertTrue(repository.save(DRAFT_ID, DraftFixtures.draft))
            val newer = draftOf(History.start(Document(size)))
            assertTrue(repository.save(DRAFT_ID, newer))
            assertEquals(newer, repository.load(DRAFT_ID))
            assertEquals("second", fileSystem.read(draftDir / "source") { readUtf8() })
        }

    @Test
    fun aDraftWithoutTheFileOfAnAddedImageIsDamaged() =
        runTest {
            copyFixture()
            fileSystem.delete(imageFile)
            assertNull(repository().load(DRAFT_ID))
            assertIs<StoredDraft.Damaged>(repository().drafts.first().single())
        }

    @Test
    fun anAddedImageIsCopiedIntoTheDraftAndGoesWithIt() =
        runTest {
            val repository = repository()
            val id = ImageId("one")
            assertFalse(repository.writeImage(DRAFT_ID, id, Buffer().writeUtf8("early")), "No draft to hold it")
            assertFalse(fileSystem.exists(draftDir))

            repository.writeSource(DRAFT_ID, Buffer().writeUtf8("pixels"))
            repository.save(DRAFT_ID, draftOf(History.start(Document(size))))
            assertTrue(repository.writeImage(DRAFT_ID, id, Buffer().writeUtf8("more pixels")))
            assertEquals("more pixels", fileSystem.read(repository.files(DRAFT_ID).imagePath(id).toPath()) { readUtf8() })
            repository.deleteImage(DRAFT_ID, id)
            assertFalse(fileSystem.exists(repository.files(DRAFT_ID).imagePath(id).toPath()))

            val failing = repository(FailingFileSystem(fileSystem).apply { failWritesAfterBytes = 3 })
            assertFalse(failing.writeImage(DRAFT_ID, id, Buffer().writeUtf8("more pixels")))
            assertEquals(emptyList(), fileSystem.list(draftDir / "images"))

            assertTrue(repository.writeImage(DRAFT_ID, id, Buffer().writeUtf8("more pixels")))
            assertTrue(repository.discard(DRAFT_ID))
            assertFalse(fileSystem.exists(draftDir))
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
    fun aCurrentIndexOutsideTheStepsIsDamaged() =
        runTest {
            assertDamaged(fixtureWith(""""current": 14""", """"current": ${DraftFixtures.draft.history.steps.size}"""))
        }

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
    fun aDraftThatCannotBeReadStaysWhereItIs() =
        runTest {
            copyFixture()
            val failing = FailingFileSystem(fileSystem).apply { failReads = true }
            val repository = repository(failing)
            assertIs<StoredDraft.Damaged>(repository.drafts.first().single())
            assertNull(repository.load(DRAFT_ID))
            assertEquals(fixtureText, fileSystem.read(draftDir / "draft.json") { readUtf8() })
            assertTrue(fileSystem.exists(draftDir / "source"))

            failing.failReads = false
            assertEquals(6, repository.layerCount())
            assertEquals(DraftFixtures.draft, repository.load(DRAFT_ID))
        }

    @Test
    fun aDraftWhoseFilesCannotBeCheckedStaysWhereItIs() =
        runTest {
            copyFixture()
            val failing = FailingFileSystem(fileSystem).apply { failMetadata = true }
            val repository = repository(failing)
            assertIs<StoredDraft.Damaged>(repository.drafts.first().single())
            assertNull(repository.load(DRAFT_ID))
            failing.failMetadata = false
            assertEquals(listOf("draft.json", "images", "source"), fileSystem.list(draftDir).map { it.name }.sorted())
            assertEquals(6, repository.layerCount())
        }

    @Test
    fun aDraftLeftUnderItsOldNameIsPutBack() =
        runTest {
            copyFixture()
            fileSystem.atomicMove(draftDir / "draft.json", draftDir / "draft.json.old")
            assertEquals(6, repository().layerCount())
            assertEquals(listOf("draft.json", "images", "source"), fileSystem.list(draftDir).map { it.name }.sorted())

            fileSystem.atomicMove(draftDir / "draft.json", draftDir / "draft.json.old")
            assertEquals(DraftFixtures.draft, repository().load(DRAFT_ID))
            assertEquals(listOf("draft.json", "images", "source"), fileSystem.list(draftDir).map { it.name }.sorted())

            fileSystem.atomicMove(draftDir / "source", draftDir / "source.old")
            assertEquals(6, repository().layerCount())
            assertEquals(listOf("draft.json", "images", "source"), fileSystem.list(draftDir).map { it.name }.sorted())
        }

    @Test
    fun theListFollowsEveryChangeWithTheLastWrittenFirst() =
        runTest {
            val other = DraftId("other")
            val repository = repository(datedFiles(latest = other))
            repository.drafts.test {
                assertEquals(emptyList(), awaitItem())
                repository.writeSource(DRAFT_ID, Buffer().writeUtf8("pixels"))
                repository.writeImage(DRAFT_ID, DraftFixtures.imageId, Buffer().writeUtf8("more pixels"))
                repository.save(DRAFT_ID, DraftFixtures.draft)
                assertEquals(listOf(DRAFT_ID), awaitItem().map { it.id })

                repository.writeSource(other, Buffer().writeUtf8("other pixels"))
                repository.save(other, draftOf(History.start(Document(size))))
                assertEquals(listOf(other, DRAFT_ID), awaitItem().map { it.id })

                assertTrue(repository.discard(DRAFT_ID))
                assertEquals(listOf(other), awaitItem().map { it.id })
                assertFalse(fileSystem.exists(draftDir))
                assertEquals("other pixels", fileSystem.read(draftsDir / "other" / "source") { readUtf8() })
            }
        }

    @Test
    fun aNewProcessListsTheLastWrittenFirst() =
        runTest {
            val ids = listOf(DraftId("a"), DraftId("b"), DraftId("c"))
            for (id in ids) {
                repository().writeSource(id, Buffer().writeUtf8("pixels"))
                repository().save(id, draftOf(History.start(Document(size))))
            }
            for (id in ids) {
                val listed = repository(datedFiles(latest = id)).drafts.first().map { it.id }
                assertEquals(id, listed.first())
                assertEquals(ids.toSet(), listed.toSet())
            }
        }

    /** Says the file of [latest] was written after every other, since file times are too coarse to rely on. */
    private fun datedFiles(latest: DraftId) =
        object : ForwardingFileSystem(fileSystem) {
            override fun metadataOrNull(path: Path): FileMetadata? {
                val metadata = super.metadataOrNull(path)
                val date = if (path.parent?.name == latest.value) 2_000L else 1_000L
                return metadata?.copy(lastModifiedAtMillis = date)
            }
        }

    @Test
    fun theDraftOfVersion1MovesInAmongTheOthersAndOpens() =
        runTest {
            fileSystem.createDirectories(root / "draft")
            fileSystem.copy("src/commonTest/fixtures/released/draft-25.json".toPath(), root / "draft" / "draft.json")
            fileSystem.write(root / "draft" / "source") { writeUtf8("pixels") }
            val draft = assertNotNull(DraftCodec.decode(fileSystem.read(root / "draft" / "draft.json") { readUtf8() }))
            fileSystem.createDirectories(root / "draft-damaged")
            fileSystem.write(root / "draft-damaged" / "draft.json") { writeUtf8("not json") }

            val repository = repository()
            val (damaged, kept) = repository.drafts.first().partition { it is StoredDraft.Damaged }
            assertEquals(1, damaged.size)
            assertEquals(draft, repository.load(kept.single().id))
            assertEquals(listOf("drafts"), fileSystem.list(root).map { it.name })
            assertEquals(2, repository().drafts.first().size, "The next process finds them where they are")
        }

    @Test
    fun anImageWhoseOpeningWasCutShortIsDeletedByTheNextProcess() =
        runTest {
            val repository = repository()
            repository.writeSource(DRAFT_ID, Buffer().writeUtf8("pixels"))
            assertTrue(repository.drafts.first().isEmpty())
            assertTrue(fileSystem.exists(draftDir / "source"), "It is still being opened")

            assertTrue(repository().drafts.first().isEmpty())
            assertFalse(fileSystem.exists(draftDir))
        }

    @Test
    fun aFailedDeleteIsReportedAndTheDraftStaysListed() =
        runTest {
            copyFixture()
            val failing = repository(FailingFileSystem(fileSystem).apply { failDelete = true })
            assertEquals(6, failing.layerCount())
            assertFalse(failing.discard(DRAFT_ID))
            assertEquals(6, failing.layerCount())
            assertTrue(fileSystem.exists(draftDir / "draft.json"))
        }

    private suspend fun TestScope.assertDamaged(
        json: String,
        withSource: Boolean = true,
    ) {
        writeDraftFolder(json, withSource)
        val repository = repository()
        assertNull(repository.load(DRAFT_ID))
        assertIs<StoredDraft.Damaged>(repository.drafts.first().single())
        assertIs<StoredDraft.Damaged>(repository().drafts.first().single())
        assertEquals(json, fileSystem.read(draftDir / "draft.json") { readUtf8() }, "It stays until the user deletes it")

        assertTrue(repository.discard(DRAFT_ID))
        assertFalse(fileSystem.exists(draftDir))
        assertTrue(repository.drafts.first().isEmpty())
    }
}
