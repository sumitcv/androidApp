package com.onelock.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupManagerTest {
    private val password = "backup-pass-123"
    private val salt = CryptoManager.newSalt()
    private val iterations = CryptoManager.MIN_ITERATIONS
    private val key = CryptoManager.deriveKey(password.toCharArray(), salt, iterations)
    private val entries = listOf(
        Entry(entryID = "a", title = "HDFC Bank", category = Category.BANK, username = "user1", password = "Pass#1234",
            extras = listOf(Extra("ATM PIN", "1234"))),
        Entry(entryID = "b", title = "mail@example.com", category = Category.EMAIL, username = "mail@example.com", password = "x"),
    )

    @Test fun backupOpensWithTheSamePassword() {
        val blob = BackupManager.build(entries, key, salt, iterations)
        assertEquals(entries, BackupManager.read(blob, password.toCharArray()))
    }

    @Test fun wrongPasswordIsRejected() {
        val blob = BackupManager.build(entries, key, salt, iterations)
        val error = assertThrows(VaultException::class.java) { BackupManager.read(blob, "wrong-password".toCharArray()) }
        assertEquals("Wrong master password, or the backup is damaged", error.message)
    }

    @Test fun otherFilesAreRejected() {
        val notBackup = ByteArray(200) { 7 }
        assertEquals("Not a OneLock backup file", assertThrows(VaultException::class.java) { BackupManager.read(notBackup, password.toCharArray()) }.message)
        assertEquals("File is too small to be a backup", assertThrows(VaultException::class.java) { BackupManager.read(ByteArray(5), password.toCharArray()) }.message)
    }

    @Test fun editedHeaderIsRejected() {
        val blob = BackupManager.build(entries, key, salt, iterations)
        blob[12] = (blob[12].toInt() xor 1).toByte() // first salt byte: authenticated as AAD
        assertThrows(VaultException::class.java) { BackupManager.read(blob, password.toCharArray()) }
    }

    @Test fun absurdIterationCountIsRejectedBeforeDerivingAKey() {
        val blob = BackupManager.build(entries, key, salt, iterations)
        blob[8] = 0x7F // iterations become > MAX_ITERATIONS
        assertEquals("Corrupt backup header", assertThrows(VaultException::class.java) { BackupManager.read(blob, password.toCharArray()) }.message)
    }

    @Test fun mergeKeepsOnlyNewAndNewerEntries() {
        val current = listOf(Entry(entryID = "a", updatedAt = 100), Entry(entryID = "b", updatedAt = 300))
        val incoming = listOf(
            Entry(entryID = "a", updatedAt = 200), // newer -> taken
            Entry(entryID = "b", updatedAt = 100), // older -> skipped
            Entry(entryID = "c", updatedAt = 50),  // new -> taken
        )
        assertEquals(listOf("a", "c"), BackupManager.newerOnly(current, incoming).map { it.entryID })
    }
}
