package com.onelock.vault

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelsTest {
    @Test fun entrySurvivesJsonRoundTrip() {
        val entry = Entry(
            entryID = "id-1", title = "Amazon", category = Category.WEBSITE_APP, accessKind = AccessKind.BOTH, pinned = true,
            createdAt = 10, updatedAt = 20, username = "web-user", password = "web-pass", passwordChangedAt = 15,
            webURL = "amazon.in", appName = "Amazon App", appUsername = "app-user", appPassword = "app-pass", appPasswordChangedAt = 16,
            extras = listOf(Extra("UPI PIN", "123456"), Extra("First school?", "abc", ExtraType.QA)),
            history = listOf(HistoryItem("Password", "old-pass", 12)),
        )
        assertEquals(entry, entryFromJSON(JSONObject(entry.toJSON().toString())))
    }

    @Test fun legacyEntryKeepsEveryValue() {
        val legacy = JSONObject()
            .put("id", "old-1").put("title", "SBI").put("category", "BANKING").put("createdAt", 5L)
            .put("customerID", "CUST99").put("loginPassword", "login-pass").put("transactionPassword", "txn-pass")
            .put("pins", JSONArray().put(JSONObject().put("label", "ATM").put("value", "4321")))
            .put("security", JSONArray().put(JSONObject().put("q", "Pet?").put("a", "Tommy")))
            .put("notes", "branch: MG road")
        val entry = entryFromJSON(legacy)
        assertEquals(Category.BANK, entry.category)
        assertEquals("CUST99", entry.username) // empty username falls back to the customer ID
        assertEquals("login-pass", entry.password)
        assertEquals(
            listOf("Transaction Password" to "txn-pass", "ATM" to "4321", "Pet?" to "Tommy", "Notes" to "branch: MG road"),
            entry.extras.map { it.label to it.value },
        )
        assertEquals(ExtraType.QA, entry.extras.first { it.label == "Pet?" }.type)
    }

    @Test fun oldCategoryNamesMapToCurrentOnes() {
        assertEquals(Category.BANK, Category.fromName("BANKING"))
        assertEquals(Category.INVESTMENT, Category.fromName("INVESTMENTS"))
        assertEquals(Category.WEBSITE_APP, Category.fromName("SOCIAL"))
        assertEquals(Category.OTHER, Category.fromName("CARDS"))
        assertEquals(Category.OTHER, Category.fromName("SOMETHING_UNKNOWN"))
    }

    @Test fun detailRowsNeverContainEmptyValues() {
        val rows = Entry(category = Category.BANK, title = "HDFC", username = "", password = "p").coreRows()
        assertEquals(listOf("Bank Name", "Password"), rows.map { it.label })
    }
}
