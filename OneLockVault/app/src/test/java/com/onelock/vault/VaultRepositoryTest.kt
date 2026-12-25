package com.onelock.vault

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** In-memory stand-in for the Room DAO. */
private class FakeEntryDao : EntryDao() {
    val rows = linkedMapOf<String, EntryRecord>()
    override suspend fun getAll(): List<EntryRecord> = rows.values.toList()
    override suspend fun upsert(record: EntryRecord) { rows[record.entryID] = record }
    override suspend fun upsertAll(records: List<EntryRecord>) { records.forEach { rows[it.entryID] = it } }
    override suspend fun delete(entryID: String) { rows.remove(entryID) }
    override suspend fun deleteAll() { rows.clear() }
}

class VaultRepositoryTest {
    private val key = CryptoManager.randomBytes(32)
    private val dao = FakeEntryDao()
    // Unconfined runs the background writes immediately, so the test can check the result right away.
    private val repository = VaultRepository(dao, Dispatchers.Unconfined, CoroutineScope(Dispatchers.Unconfined))

    @Test fun savedEntriesLoadBack() = runBlocking {
        val a = Entry(entryID = "a", title = "One", password = "p1")
        val b = Entry(entryID = "b", title = "Two", password = "p2")
        repository.save(key, a) {}
        repository.save(key, b) {}
        val loaded = repository.loadAll(key)
        assertEquals(listOf(a, b), loaded.entries)
        assertEquals(0, loaded.damaged)
    }

    @Test fun storedRowsAreEncrypted() {
        repository.save(key, Entry(entryID = "a", title = "One", password = "super-secret-password")) {}
        val stored = String(dao.rows.getValue("a").payload, Charsets.ISO_8859_1)
        assertFalse(stored.contains("super-secret-password"))
        assertFalse(stored.contains("One"))
    }

    @Test fun unreadableRowsAreCountedNotLoaded() = runBlocking {
        repository.save(key, Entry(entryID = "good", title = "Good")) {}
        dao.rows["bad"] = VaultRepository.encrypt(CryptoManager.randomBytes(32), Entry(entryID = "bad"))
        // A row copied under another ID fails its AAD check.
        dao.rows["moved"] = EntryRecord("moved", 0, dao.rows.getValue("good").payload)
        val loaded = repository.loadAll(key)
        assertEquals(listOf("good"), loaded.entries.map { it.entryID })
        assertEquals(2, loaded.damaged)
    }

    @Test fun deleteRemovesTheRow() {
        repository.save(key, Entry(entryID = "a")) {}
        repository.delete("a") {}
        assertEquals(emptyMap<String, EntryRecord>(), dao.rows)
    }

    @Test fun restoreReplaceSwapsEverything() = runBlocking {
        repository.save(key, Entry(entryID = "old")) {}
        repository.storeRestored(key, listOf(Entry(entryID = "new1"), Entry(entryID = "new2")), RestoreMode.REPLACE)
        assertEquals(listOf("new1", "new2"), repository.loadAll(key).entries.map { it.entryID })
    }

    @Test fun passwordChangeReencryptsEveryRecord() = runBlocking {
        val entries = listOf(Entry(entryID = "a", password = "p1"), Entry(entryID = "b", password = "p2"))
        entries.forEach { repository.save(key, it) {} }
        val newKey = CryptoManager.deriveKey("new-master-pass".toCharArray(), CryptoManager.newSalt(), CryptoManager.MIN_ITERATIONS)
        repository.storeRestored(newKey, repository.loadAll(key).entries, RestoreMode.REPLACE)
        assertEquals(entries, repository.loadAll(newKey).entries)
        assertEquals(2, repository.loadAll(key).damaged) // the old key opens nothing any more
    }

    @Test fun restoreMergeKeepsExisting() = runBlocking {
        repository.save(key, Entry(entryID = "old")) {}
        repository.storeRestored(key, listOf(Entry(entryID = "new")), RestoreMode.MERGE)
        assertEquals(setOf("old", "new"), repository.loadAll(key).entries.map { it.entryID }.toSet())
    }
}
