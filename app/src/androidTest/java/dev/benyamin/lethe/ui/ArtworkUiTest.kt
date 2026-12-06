package dev.benyamin.lethe.ui

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import dev.benyamin.lethe.data.library.AlbumSummary
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.LibraryPaths
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.TrackAvailability
import dev.benyamin.lethe.ui.components.AlbumCard
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.nowplaying.NowPlayingActions
import dev.benyamin.lethe.ui.nowplaying.NowPlayingScreen
import dev.benyamin.lethe.ui.nowplaying.NowPlayingUiState
import dev.benyamin.lethe.ui.theme.LetheTheme
import dev.benyamin.lethe.util.sha256
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArtworkUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val seeded = mutableSetOf<File>()

    @Test
    fun configuredLoaderDecodesAStoredArtworkFile() = runBlocking {
        val hash = seedArtwork()
        val file = File(LibraryPaths.artworkDir(context), hash)

        val result = SingletonImageLoader.get(context).execute(
            ImageRequest.Builder(context).data(file).build(),
        )

        assertTrue(result is SuccessResult)
    }

    @Test
    fun albumCardShowsStoredArtwork() {
        val hash = seedArtwork()
        compose.setContent {
            LetheTheme {
                AlbumCard(
                    album = AlbumSummary(
                        key = "Aria Dial|Glass Harbor",
                        title = "Glass Harbor",
                        albumArtist = "Aria Dial",
                        year = 2026,
                        artworkHash = hash,
                        trackCount = 1,
                        totalDurationMs = 222_000L,
                    ),
                    onClick = {},
                )
            }
        }

        compose.onNodeWithTag("artwork-image", useUnmergedTree = true).assertExists()
    }

    @Test
    fun nowPlayingShowsArtworkForTheCurrentTrack() {
        val hash = seedArtwork()
        compose.setContent {
            LetheTheme {
                NowPlayingScreen(
                    state = NowPlayingUiState(track = track(artworkHash = hash)),
                    actions = NowPlayingActions(
                        playPause = {},
                        next = {},
                        previous = {},
                        seek = {},
                        toggleShuffle = {},
                        cycleRepeat = {},
                        openQueue = {},
                        openTags = {},
                    ),
                    onClose = {},
                )
            }
        }

        compose.onNodeWithTag("artwork-image").assertExists()
    }

    @Test
    fun missingArtworkShowsTheMonogramTile() {
        compose.setContent {
            LetheTheme {
                Artwork(
                    artworkHash = null,
                    title = "Glass Harbor",
                    artist = "Aria Dial",
                    modifier = Modifier.size(200.dp),
                )
            }
        }

        compose.onNodeWithTag("artwork-fallback").assertExists()
        compose.onNodeWithTag("artwork-image").assertDoesNotExist()
    }

    @After
    fun tearDown() {
        seeded.forEach { file -> file.delete() }
    }

    private fun seedArtwork(): String {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets
            .open("audio/cover.png")
            .use { input -> input.readBytes() }
        val hash = sha256(bytes)
        val file = File(LibraryPaths.artworkDir(context), hash).apply {
            parentFile?.mkdirs()
            writeBytes(bytes)
        }
        seeded += file
        return hash
    }

    private fun track(artworkHash: String?) = Track(
        id = "artwork-track",
        title = "Nightfall",
        artist = "Aria Dial",
        album = "Glass Harbor",
        albumArtist = "Aria Dial",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Dream Pop",
        composer = null,
        comment = null,
        durationMs = 222_000L,
        format = AudioFormat.Flac,
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Nightfall.flac",
        filePath = "/tmp/Nightfall.flac",
        fileSize = 1L,
        blobHash = "0".repeat(64),
        artworkHash = artworkHash,
        addedAt = 1L,
        lastPlayedAt = null,
        availability = TrackAvailability.Downloaded,
    )
}
