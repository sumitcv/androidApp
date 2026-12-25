package com.onelock.vault

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Data layer for the vault: turns [Entry] objects into encrypted [EntryRecord] rows and back.
 *
 * All database work runs on one serial dispatcher, so writes land in the order they were made and a
 * read never overtakes a pending write. Single saves and deletes run on [writeScope], which lives as
 * long as the app process: closing the screen right after tapping Save no longer cancels the write.
 */
class VaultRepository(
    private val dao: EntryDao,
    private val dbDispatcher: CoroutineDispatcher = DB_DISPATCHER,
    private val writeScope: CoroutineScope = WRITE_SCOPE,
) {
    class LoadResult(val entries: List<Entry>, val damaged: Int)

    suspend fun loadAll(key: ByteArray): LoadResult {
        val records = withContext(dbDispatcher) { dao.getAll() }
        return withContext(Dispatchers.Default) {
            var damaged = 0
            val entries = records.mapNotNull { record ->
                try {
                    decrypt(key, record)
                } catch (e: Exception) {
                    damaged++
                    null
                }
            }
            LoadResult(entries, damaged)
        }
    }

    /** Encrypts and stores [entry] in the background. [onError] runs on the main thread if the write fails. */
    fun save(key: ByteArray, entry: Entry, onError: () -> Unit) {
        val record = encrypt(key, entry)
        writeScope.launch {
            try {
                withContext(dbDispatcher) { dao.upsert(record) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onError() }
            }
        }
    }

    fun delete(entryID: String, onError: () -> Unit) {
        writeScope.launch {
            try {
                withContext(dbDispatcher) { dao.delete(entryID) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onError() }
            }
        }
    }

    /** Writes restored entries; REPLACE swaps the whole table in one transaction. Throws on failure. */
    suspend fun storeRestored(key: ByteArray, entries: List<Entry>, mode: RestoreMode) {
        val records = withContext(Dispatchers.Default) { entries.map { encrypt(key, it) } }
        withContext(dbDispatcher) {
            if (mode == RestoreMode.REPLACE) dao.replaceAll(records) else dao.upsertAll(records)
        }
    }

    suspend fun wipe() = withContext(dbDispatcher) { dao.deleteAll() }

    companion object {
        @OptIn(ExperimentalCoroutinesApi::class)
        private val DB_DISPATCHER: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
        private val WRITE_SCOPE = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** The entry ID is the AAD, so a record cannot be moved under another ID. */
        fun encrypt(key: ByteArray, entry: Entry): EntryRecord = EntryRecord(
            entry.entryID, entry.updatedAt,
            CryptoManager.seal(key, entry.toJSON().toString().toByteArray(Charsets.UTF_8), entry.entryID.toByteArray(Charsets.UTF_8)),
        )

        fun decrypt(key: ByteArray, record: EntryRecord): Entry = entryFromJSON(
            JSONObject(String(CryptoManager.open(key, record.payload, record.entryID.toByteArray(Charsets.UTF_8)), Charsets.UTF_8)),
        )
    }
}
