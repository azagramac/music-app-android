package dev.azagra.music.library

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class LibraryCacheTest {

    private data class FakeTrack(
        val id: Long,
        val title: String,
        val isFavorite: Boolean = false,
    )

    @Test
    fun getOrLoad_onlyReadsDiskOnceAndServesSubsequentCallsFromMemory() {
        val store = InMemorySongStore<FakeTrack>(
            idOf = { it.id },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
        val loadCount = AtomicInteger(0)
        val loader = {
            loadCount.incrementAndGet()
            listOf(FakeTrack(1L, "Track 1"), FakeTrack(2L, "Track 2"))
        }

        val first = store.getOrLoad(loader)
        val second = store.getOrLoad(loader)
        val third = store.getOrLoad(loader)

        assertEquals(1, loadCount.get())
        assertEquals(2, first.size)
        assertEquals(first, second)
        assertEquals(first, third)
        assertEquals(1L, store.currentSnapshot().version)
        assertNotNull(store.getById(2L))
        assertNull(store.getById(999L))
    }

    @Test
    fun patchSong_updatesMemoryImmediatelyBumpsVersionAndCoalescesDiskWrites() {
        val store = InMemorySongStore<FakeTrack>(
            idOf = { it.id },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            debounceMs = 200L,
        )
        store.getOrLoad { listOf(FakeTrack(1L, "Original", isFavorite = false)) }
        val writeCount = AtomicInteger(0)
        var lastWritten: List<FakeTrack> = emptyList()
        val writer: (List<FakeTrack>) -> Unit = { songs ->
            writeCount.incrementAndGet()
            lastWritten = songs
        }

        for (i in 1..5) {
            store.patchSong(FakeTrack(1L, "Edit $i", isFavorite = true), loader = { emptyList() }, writer = writer)
        }

        assertEquals("Edit 5", store.getById(1L)?.title)
        assertTrue(store.getById(1L)?.isFavorite == true)
        assertEquals(6L, store.currentSnapshot().version)

        store.flushNow()
        assertEquals(1, writeCount.get())
        assertEquals("Edit 5", lastWritten.first().title)
    }

    @Test
    fun concurrentGetOrLoadAndPatch_remainsThreadSafeAndConsistent() {
        val store = InMemorySongStore<FakeTrack>(
            idOf = { it.id },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            debounceMs = 50L,
        )
        val loadCalls = AtomicInteger(0)
        val pool = Executors.newFixedThreadPool(8)
        val latch = CountDownLatch(8)

        for (t in 0 until 8) {
            pool.submit {
                try {
                    store.getOrLoad {
                        loadCalls.incrementAndGet()
                        (1L..20L).map { FakeTrack(it, "Track $it") }
                    }
                    store.patchSong(
                        updatedSong = FakeTrack(100L + t, "Concurrent $t"),
                        loader = { emptyList() },
                        writer = { },
                    )
                } finally {
                    latch.countDown()
                }
            }
        }

        assertTrue(latch.await(5, TimeUnit.SECONDS))
        pool.shutdown()
        store.flushNow()

        assertEquals(1, loadCalls.get())
        assertEquals(28, store.currentSnapshot().songs.size)
        for (t in 0 until 8) {
            assertNotNull(store.getById(100L + t))
        }
    }
}
