package com.mknlabs.expensetracker.ai

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.mknlabs.expensetracker.data.local.FakePreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedAddPromptHistoryTest {

    private val dayMs = 24L * 60L * 60L * 1000L
    private val baseNow = 100L * dayMs

    private fun newStore(dataStore: FakePreferencesDataStore = FakePreferencesDataStore()) =
        UnifiedAddPromptHistory(dataStore)

    @Test
    fun observeHistory_isEmptyInitially() = runTest {
        assertTrue(newStore().observeHistory { baseNow }.first().isEmpty())
    }

    @Test
    fun record_prependsNewestFirstAndTrims() = runTest {
        val store = newStore()
        store.record("  coffee 120  ", now = baseNow - 2_000L)
        store.record("lunch 350", now = baseNow - 1_000L)

        val entries = store.observeHistory { baseNow }.first()
        assertEquals(2, entries.size)
        assertEquals("lunch 350", entries[0].text)
        assertEquals("coffee 120", entries[1].text)
    }

    @Test
    fun record_blankIsIgnored() = runTest {
        val store = newStore()
        store.record("   ", now = baseNow)
        assertTrue(store.observeHistory { baseNow }.first().isEmpty())
    }

    @Test
    fun record_deduplicatesCaseInsensitivelyAndBumpsToTop() = runTest {
        val store = newStore()
        store.record("Coffee 120", now = baseNow - 3_000L)
        store.record("Uber 250", now = baseNow - 2_000L)
        store.record("coffee 120", now = baseNow - 1_000L)

        val entries = store.observeHistory { baseNow }.first()
        assertEquals(2, entries.size)
        assertEquals("coffee 120", entries[0].text)
        assertEquals(baseNow - 1_000L, entries[0].timestampMillis)
        assertEquals("Uber 250", entries[1].text)
    }

    @Test
    fun observeAndRecord_pruneEntriesOlderThanSevenDays() = runTest {
        val store = newStore()
        store.record("old bill", now = baseNow - UnifiedAddPromptHistory.WINDOW_MILLIS - 1L)
        store.record("edge bill", now = baseNow - UnifiedAddPromptHistory.WINDOW_MILLIS)
        store.record("fresh bill", now = baseNow - dayMs)

        val observed = store.observeHistory { baseNow }.first()
        assertEquals(listOf("fresh bill", "edge bill"), observed.map { it.text })

        store.record("newest bill", now = baseNow + 1_000L)
        val afterRecord = store.observeHistory { baseNow + 1_000L }.first()
        assertEquals(listOf("newest bill", "fresh bill"), afterRecord.map { it.text })
    }

    @Test
    fun record_capsAtMaxEntries() = runTest {
        val store = newStore()
        repeat(UnifiedAddPromptHistory.MAX_ENTRIES + 5) { idx ->
            store.record("prompt $idx", now = baseNow - (100 - idx) * 1_000L)
        }

        val entries = store.observeHistory { baseNow }.first()
        assertEquals(UnifiedAddPromptHistory.MAX_ENTRIES, entries.size)
        assertEquals("prompt 54", entries.first().text)
        assertEquals("prompt 5", entries.last().text)
    }

    @Test
    fun delete_removesMatchingEntryCaseInsensitively() = runTest {
        val store = newStore()
        store.record("Metro 40", now = baseNow - 2_000L)
        store.record("Tea 20", now = baseNow - 1_000L)

        store.delete("metro 40", now = baseNow)

        val entries = store.observeHistory { baseNow }.first()
        assertEquals(listOf("Tea 20"), entries.map { it.text })
    }

    @Test
    fun clear_removesAllEntries() = runTest {
        val store = newStore()
        store.record("Tea 20", now = baseNow - 1_000L)
        store.record("Cab 180", now = baseNow)

        store.clear()

        assertTrue(store.observeHistory { baseNow }.first().isEmpty())
    }

    @Test
    fun observeHistory_handlesCorruptJsonGracefully() = runTest {
        val dataStore = FakePreferencesDataStore()
        dataStore.edit { it[stringPreferencesKey("unified_add_prompt_history")] = "{not-valid-json" }

        assertTrue(newStore(dataStore).observeHistory { baseNow }.first().isEmpty())
    }

    @Test
    fun record_roundTripsSpecialCharacters() = runTest {
        val store = newStore()
        val special = "₹250 \"Chai & Snacks\"\nPaid via UPI\t(Office)"
        store.record(special, now = baseNow - 500L)

        val entries = store.observeHistory { baseNow }.first()
        assertEquals(1, entries.size)
        assertEquals(special, entries[0].text)
    }
}
