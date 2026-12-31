package com.metrolist.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.metrolist.shared.model.AlbumTiny
import com.metrolist.shared.model.QueuePlaylist
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.MusicQueueEntry
import com.metrolist.shared.playback.MusicQueueSnapshot
import com.metrolist.shared.playback.MusicQueueState
import com.metrolist.shared.playback.QUEUE_SOURCE_AUTO_MIX
import com.metrolist.shared.playback.QUEUE_SOURCE_RECOMMENDED
import com.metrolist.shared.playback.QueueOrigin
import com.metrolist.shared.playback.asManuallyAddedQueueItem
import com.metrolist.shared.playback.origin
import com.metrolist.shared.ui.player.PlaylistInfo
import com.metrolist.shared.ui.player.QueueScreen
import com.metrolist.shared.ui.player.QueueScreenState
import com.metrolist.shared.ui.player.QueueTrack
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals

class QueueOriginProbe {
    private fun song(id: String, playlist: QueuePlaylist? = null, album: AlbumTiny? = null) =
        SongItem(id = id, title = "Song $id", thumbnail = null, artists = emptyList(), album = album).copy(queuePlaylist = playlist)

    private fun queue(index: Int, vararg songs: SongItem) =
        MusicQueueState(songs.mapIndexed { i, s -> MusicQueueEntry(i.toLong(), s) }, index)

    private val road = QueuePlaylist("PL1", "Road trip")
    private val album = AlbumTiny("MPREb_1", "Blue")
    private val roadOrigin = QueueOrigin.Playlist("PL1", "Road trip")

    @Test
    fun origins() {
        assertEquals(roadOrigin, queue(0, song("a", road)).origin("Road trip"))
        assertEquals(roadOrigin, queue(0, song("a", road)).origin(null))
        assertEquals(null, queue(0, song("a", road)).origin("Song a mix"))
        assertEquals(roadOrigin, queue(1, song("a", road), song("b").asManuallyAddedQueueItem()).origin("Road trip"))
        assertEquals(roadOrigin, queue(1, song("a", road), song("b", QueuePlaylist("PL2", "Gym")).asManuallyAddedQueueItem()).origin(null))
        assertEquals(null, queue(0, song("a", QueuePlaylist(null, "Liked songs"), album)).origin("Liked songs"))
        assertEquals(QueueOrigin.Album("MPREb_1", "Blue"), queue(0, song("a", album = album)).origin("Blue"))
        assertEquals(null, queue(0, song("a", album = album)).origin(null))
        assertEquals(null, queue(0, song("a", album = album)).origin("Quick picks"))
        assertEquals(null, queue(0, song("a", album = AlbumTiny(null, "Blue"))).origin("Blue"))
        assertEquals(null, MusicQueueState().origin("Road trip"))
        assertEquals(roadOrigin, queue(0, song("b").asManuallyAddedQueueItem(), song("a", road)).origin("Road trip"))
        assertEquals(null, queue(0, song("b").asManuallyAddedQueueItem()).origin("Road trip"))
        val mixed = song("r", album = album).copy(queueSourceTitle = QUEUE_SOURCE_RECOMMENDED)
        val auto = song("m", album = album).copy(queueSourceTitle = QUEUE_SOURCE_AUTO_MIX)
        assertEquals(roadOrigin, queue(2, song("a", road), mixed, song("b").asManuallyAddedQueueItem()).origin("Road trip"))
        assertEquals(roadOrigin, queue(2, song("a", road), auto, song("b").asManuallyAddedQueueItem()).origin("Road trip"))
        assertEquals(roadOrigin, queue(1, song("a", road), mixed).origin("Road trip"))
        assertEquals(null, queue(1, song("b").asManuallyAddedQueueItem(), mixed).origin("Blue"))
        val saved = MusicQueueSnapshot(listOf(song("a", road), mixed), listOf(song("a", road), mixed), 1)
        assertEquals(roadOrigin, saved.origin("Road trip"))
        assertEquals(null, MusicQueueSnapshot().origin("Road trip"))
        val show = QueueOrigin.Podcast("MPSPPL1", "Show")
        assertEquals(show, queue(0, song("e", album = AlbumTiny("MPSPPL1", "Show"))).origin("Show"))
        assertEquals(show, queue(0, song("e", QueuePlaylist("MPSPPL1", "Show"))).origin(null))
    }

    private fun render(name: String, origin: QueueOrigin?): QueueOrigin? {
        var opened: QueueOrigin? = null
        val track =
            QueueTrack(
                id = "a", title = "Song a", artist = "Artist", thumbnailUrl = null, duration = 200_000L, isExplicit = false,
                isLiked = false, isSaved = false, isDownloaded = false, isSuggested = false, canRemove = true, queueIndex = 0,
                entryKey = 0L, uniqueKey = "0", thumbnailAspectRatio = 1f, checkAiLabel = false,
            )
        val scene =
            ImageComposeScene(840, 700, Density(2f)) {
                MaterialTheme(darkColorScheme()) {
                    Surface(Modifier.fillMaxSize()) {
                        QueueScreen(
                            queueState =
                                QueueScreenState(
                                    playlist = PlaylistInfo(origin?.title ?: "Quick picks", 1, "3:20", origin),
                                    tracks = listOf(track),
                                    currentEntryKey = 0L,
                                ),
                            onEvent = {},
                            onDismiss = {},
                            backHandlerEnabled = false,
                            onOpenOrigin = { opened = it },
                        )
                    }
                }
            }
        try {
            var image = scene.render(0L)
            repeat(40) {
                Thread.sleep(25)
                image = scene.render(it * 16_000_000L)
            }
            File("build/probe").mkdirs()
            File("build/probe/$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            val at = Offset(120f, 70f)
            scene.sendPointerEvent(PointerEventType.Move, at)
            scene.sendPointerEvent(PointerEventType.Press, at)
            scene.render(800_000_000L)
            scene.sendPointerEvent(PointerEventType.Release, at)
            scene.render(900_000_000L)
        } finally {
            scene.close()
        }
        return opened
    }

    @Test
    fun header() {
        assertEquals(roadOrigin, render("with-origin", roadOrigin))
        assertEquals(null, render("without-origin", null))
        val long = QueueOrigin.Playlist("PL3", "A very long playlist name that cannot fit on a phone screen at all")
        assertEquals(long, render("long-title", long))
    }
}
