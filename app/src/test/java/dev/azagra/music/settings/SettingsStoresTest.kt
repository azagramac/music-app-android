package dev.azagra.music.settings

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStoresTest {

    @Test
    fun audioSettingsStoreAppliesDefaultsAndClamping() {
        val prefs = InMemorySharedPreferences()
        val store = AudioSettingsStore(prefs)

        assertTrue(store.enableHiFi)
        assertTrue(store.is32BitFloatEnabled)
        assertEquals(2048, store.remoteAudioCacheSizeMb)
        assertEquals(2, store.autoResumeDelaySeconds)

        store.crossfeedMode = 99
        assertEquals(3, store.crossfeedMode)
        store.crossfeedMode = -5
        assertEquals(0, store.crossfeedMode)

        store.autoResumeDelaySeconds = 12
        assertEquals(5, store.autoResumeDelaySeconds)

        store.nothingGlyphMode = 7
        assertEquals(1, store.nothingGlyphMode)

        store.remoteAudioCacheSizeMb = -100
        assertEquals(0, store.remoteAudioCacheSizeMb)

        assertFalse(store.getPlaylistShuffle(42L))
        store.setPlaylistShuffle(42L, true)
        assertTrue(store.getPlaylistShuffle(42L))
    }

    @Test
    fun widgetSettingsStorePersistsValues() {
        val prefs = InMemorySharedPreferences()
        val store = WidgetSettingsStore(prefs)

        assertFalse(store.widgetUseSolidBackground)
        assertEquals(50, store.widgetBackgroundBlur)
        assertEquals(0.50f, store.widgetBackgroundDarkness, 0.001f)

        store.widgetUseSolidBackground = true
        store.widgetBackgroundBlur = 80
        store.widgetVinylCover = true

        assertTrue(store.widgetUseSolidBackground)
        assertEquals(80, store.widgetBackgroundBlur)
        assertTrue(store.widgetVinylCover)
    }

    @Test
    fun librarySettingsStoreHandlesFilteringSortingAndWhatsappToggle() {
        val prefs = InMemorySharedPreferences()
        val store = LibrarySettingsStore(prefs)

        assertEquals("TRACK_NUMBER", store.getSortOption("album_1"))
        assertEquals("ALPHABETICAL", store.getSortOption("artist_1"))
        assertEquals("CUSTOM", store.getSortOption("playlist_1"))
        store.setSortOption("album_1", "DURATION")
        assertEquals("DURATION", store.getSortOption("album_1"))

        assertTrue(store.showWhatsappAudio)
        store.showWhatsappAudio = false
        assertFalse(store.showWhatsappAudio)
        assertTrue(store.hiddenFolders.contains("WhatsApp Audio"))

        store.isFilterDurationEnabled = true
        store.filterMinDurationSeconds = 30
        assertTrue(store.isSongFiltered(songId = 1L, duration = 15_000L))
        assertFalse(store.isSongFiltered(songId = 1L, duration = 45_000L))
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = (data[key] as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = EditorImpl(data)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        private class EditorImpl(private val target: MutableMap<String, Any?>) : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toSet()
            }
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }
            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) target.clear()
                pending.forEach { (k, v) ->
                    if (v == null) target.remove(k) else target[k] = v
                }
            }
        }
    }
}
