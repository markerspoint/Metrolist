package com.metrolist.shared.db

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.metrolist.shared.api.lyrics.LyricsTiming
import com.metrolist.shared.api.lyrics.LyricsTimingWrites
import com.metrolist.shared.api.lyrics.LyricsUtils
import com.metrolist.shared.api.lyrics.atLyricsSpeed
import com.metrolist.shared.db.entities.LyricsEntity
import com.metrolist.shared.ui.components.lyrics.LyricsOffsetEditor
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class LyricsSpeedProbe {
    @Test
    fun timings() {
        val lines = LyricsUtils.parseLyrics("[00:10.00]One\n[00:20.00]Two")
        assertSame(lines, lines.atLyricsSpeed(1f))
        assertEquals(listOf(8_000L, 16_000L), lines.atLyricsSpeed(1.25f).map { it.time })
        assertEquals(listOf(12_500L, 25_000L), lines.atLyricsSpeed(0.8f).map { it.time })
        val words = LyricsUtils.parseLyrics("[00:10.00]<00:10.00>One <00:11.00>two<00:12.00>").atLyricsSpeed(2f).first()
        println("PROBE words $words")
    }

    @Test
    fun editsWinOverSlowReads() =
        runBlocking<Unit> {
            val saved = mutableListOf<Pair<String, Any>>()
            val writes = LyricsTimingWrites(this, { id, value -> saved += id to value }, { id, value -> saved += id to value })
            val load =
                async {
                    writes.resolve("a", { delay(50); if (saved.any { it.second == 300 }) 300 else 0 }, { delay(400); 1f })
                }
            delay(100)
            writes.saveOffset("a", 300)
            assertEquals(LyricsTiming(300, 1f), load.await())
            writes.saveSpeed("a", 1.1f)
            writes.saveSpeed("a", 1.25f)
            writes.saveSpeed("b", 0.8f)
            assertEquals(LyricsTiming(0, 1.25f), writes.resolve("a", { 0 }, { 1f }))
            delay(400)
            assertEquals(listOf<Pair<String, Any>>("a" to 300, "a" to 1.25f, "b" to 0.8f), saved)
            println("PROBE writes $saved")
        }

    @Test
    fun speedSurvivesEveryWrite() =
        runBlocking<Unit> {
            val directory = createTempDirectory("lyrics-speed").toFile()
            val database = getDesktopDatabaseBuilder(File(directory, "a.db")).build()
            try {
                val dao = database.dao()
                dao.setLyricsSpeed("a", 1.25f)
                assertEquals(1.25f, dao.lyricsSpeed("a"))
                val timingOnly = dao.cachedLyrics("a")
                dao.cacheLyricsIfUnchanged(LyricsEntity("a", "[00:01]x", "LRCLIB"), expected = null)
                assertEquals("[00:01]x", dao.cachedLyrics("a")?.lyrics)
                assertEquals(1.25f, dao.lyricsSpeed("a"))
                dao.saveLyrics(LyricsEntity("a", "[00:02]y", "KuGou"))
                assertEquals(1.25f, dao.lyricsSpeed("a"))
                dao.setLyricsOffset("a", 300)
                dao.setLyricsOffset("a", 0)
                dao.saveUserLyrics("a", "[00:03]z", null)
                dao.saveUserLyrics("a", null, null)
                dao.upsert(LyricsEntity("b", "[00:01]x", "LRCLIB"))
                assertEquals(2, dao.clearFetchedLyrics())
                assertNull(dao.cachedLyrics("b"))
                assertEquals(timingOnly, dao.cachedLyrics("a"))
                dao.setLyricsSpeed("a", 1f)
                assertEquals(1, dao.clearFetchedLyrics())
                assertNull(dao.cachedLyrics("a"))
            } finally {
                database.close()
                directory.deleteRecursively()
            }
        }

    @Test
    fun editor() {
        var speed by mutableStateOf(1f)
        var offset by mutableStateOf(0)
        val scene =
            ImageComposeScene(720, 420, Density(2f)) {
                MaterialTheme(darkColorScheme()) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.padding(16.dp)) {
                            LyricsOffsetEditor(offset, { offset = it }, onDone = {}, speed = speed, onSpeedChange = { speed = it })
                        }
                    }
                }
            }
        var time = 0L

        fun frames(name: String) {
            var image = scene.render(time)
            repeat(40) {
                Thread.sleep(20)
                time += 16_000_000L
                image = scene.render(time)
            }
            File("build/probe").mkdirs()
            File("build/probe/$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }

        fun tap(x: Float, y: Float) {
            scene.sendPointerEvent(PointerEventType.Move, Offset(x, y))
            scene.sendPointerEvent(PointerEventType.Press, Offset(x, y))
            time += 16_000_000L
            scene.render(time)
            scene.sendPointerEvent(PointerEventType.Release, Offset(x, y))
        }
        try {
            frames("1-offset")
            tap(250f, 80f)
            frames("2-speed")
            repeat(3) {
                tap(630f, 200f)
                frames("3-faster")
            }
            println("PROBE speed after three taps $speed, offset $offset")
            assertEquals(1.015f, speed)
            tap(400f, 330f)
            frames("4-slider")
            println("PROBE speed after slider $speed")
        } finally {
            scene.close()
        }
    }
}
