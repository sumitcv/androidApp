package com.onelock.vault

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class Category(val label: String, val shortLabel: String) {
    EMAIL("Email", "Email"),
    BANK("Bank", "Bank"),
    INVESTMENT("Investment", "Investment"),
    WEBSITE_APP("Website / App", "Web / App"),
    OTHER("Other", "Other");

    companion object {
        /** Also understands the category names written by earlier builds. */
        fun fromName(name: String): Category = when (name) {
            "BANKING" -> BANK
            "INVESTMENTS" -> INVESTMENT
            "SOCIAL", "WORK" -> WEBSITE_APP
            "CARDS" -> OTHER
            else -> entries.firstOrNull { it.name == name } ?: OTHER
        }
    }
}

/** For the Website / App category: which logins this entry holds. */
enum class AccessKind(val label: String) {
    WEBSITE("Website"), APP("App"), BOTH("Both (Separate Passwords)");

    companion object {
        fun fromName(name: String): AccessKind = entries.firstOrNull { it.name == name } ?: WEBSITE
    }
}

enum class ExtraType { SECRET, QA }

/** An optional credential added on demand: ATM PIN, MPIN, T-PIN, UPI PIN, Transaction Password, Q&A or Custom. */
data class Extra(
    val label: String,
    val value: String,
    val type: ExtraType = ExtraType.SECRET,
    val uid: String = UUID.randomUUID().toString(),
)

data class HistoryItem(val kind: String, val value: String, val archivedAt: Long)

data class Entry(
    val entryID: String = UUID.randomUUID().toString(),
    val title: String = "",
    val category: Category = Category.OTHER,
    val accessKind: AccessKind = AccessKind.WEBSITE,
    val pinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val username: String = "",
    val password: String = "",
    val passwordChangedAt: Long = 0L,
    // Only used for Website / App with "Both (Separate Passwords)".
    val webURL: String = "",
    val appName: String = "",
    val appUsername: String = "",
    val appPassword: String = "",
    val appPasswordChangedAt: Long = 0L,
    val extras: List<Extra> = emptyList(),
    val history: List<HistoryItem> = emptyList(),
) {
    val isBoth: Boolean get() = category == Category.WEBSITE_APP && accessKind == AccessKind.BOTH
}

/** One saved value shown on the detail screen. Empty values are never produced. */
data class CoreRow(val section: String?, val label: String, val value: String, val secret: Boolean)

/** Labels the form uses for the first fields, per category. */
object FieldLabels {
    fun titleLabel(category: Category, kind: AccessKind): String = when (category) {
        Category.EMAIL -> "Email Address"
        Category.BANK -> "Bank Name"
        Category.INVESTMENT -> "Platform / Broker / AMC Name"
        Category.WEBSITE_APP -> when (kind) {
            AccessKind.WEBSITE -> "Website Name / URL"
            AccessKind.APP -> "App Name"
            AccessKind.BOTH -> "Title"
        }
        Category.OTHER -> "Title"
    }

    fun userLabel(category: Category, kind: AccessKind): String = when (category) {
        Category.EMAIL -> "Email Address"
        Category.BANK -> "User ID"
        Category.INVESTMENT -> "User ID / Client ID / Folio / PRAN"
        Category.WEBSITE_APP -> if (kind == AccessKind.APP) "User ID / Login" else "Username / Email"
        Category.OTHER -> "Username / ID"
    }
}

fun Entry.coreRows(): List<CoreRow> {
    val rows = mutableListOf<CoreRow>()
    fun add(section: String?, label: String, value: String, secret: Boolean) {
        if (value.isNotEmpty()) rows += CoreRow(section, label, value, secret)
    }
    if (category == Category.EMAIL) {
        add(null, "Email Address", username, false)
        add(null, "Password", password, true)
    } else if (isBoth) {
        add("Website", "URL", webURL, false)
        add("Website", "Username", username, false)
        add("Website", "Password", password, true)
        add("App", "App Name", appName, false)
        add("App", "User ID", appUsername, false)
        add("App", "Password", appPassword, true)
    } else {
        add(null, FieldLabels.titleLabel(category, accessKind), title, false)
        add(null, FieldLabels.userLabel(category, accessKind), username, false)
        add(null, "Password", password, true)
    }
    return rows
}

fun Entry.toJSON(): JSONObject = JSONObject()
    .put("id", entryID)
    .put("title", title)
    .put("category", category.name)
    .put("kind", accessKind.name)
    .put("pinned", pinned)
    .put("createdAt", createdAt)
    .put("updatedAt", updatedAt)
    .put("username", username)
    .put("password", password)
    .put("passwordChangedAt", passwordChangedAt)
    .put("webURL", webURL)
    .put("appName", appName)
    .put("appUsername", appUsername)
    .put("appPassword", appPassword)
    .put("appPasswordChangedAt", appPasswordChangedAt)
    .put("extras", JSONArray().also { a ->
        extras.forEach {
            a.put(JSONObject().put("uid", it.uid).put("label", it.label).put("value", it.value).put("type", it.type.name))
        }
    })
    .put("history", JSONArray().also { a ->
        history.forEach { a.put(JSONObject().put("kind", it.kind).put("value", it.value).put("at", it.archivedAt)) }
    })

private inline fun <T> JSONArray?.mapObjects(block: (JSONObject) -> T): List<T> {
    if (this == null) return emptyList()
    return (0 until length()).map { block(getJSONObject(it)) }
}

private fun historyFrom(o: JSONObject): List<HistoryItem> =
    o.optJSONArray("history").mapObjects { HistoryItem(it.optString("kind"), it.optString("value"), it.optLong("at")) }

fun entryFromJSON(o: JSONObject): Entry {
    val created = o.optLong("createdAt", System.currentTimeMillis())
    if (o.has("loginPassword")) return legacyEntryFromJSON(o, created)
    return Entry(
        entryID = o.getString("id"),
        title = o.optString("title"),
        category = Category.fromName(o.optString("category")),
        accessKind = AccessKind.fromName(o.optString("kind")),
        pinned = o.optBoolean("pinned"),
        createdAt = created,
        updatedAt = o.optLong("updatedAt", created),
        username = o.optString("username"),
        password = o.optString("password"),
        passwordChangedAt = o.optLong("passwordChangedAt"),
        webURL = o.optString("webURL"),
        appName = o.optString("appName"),
        appUsername = o.optString("appUsername"),
        appPassword = o.optString("appPassword"),
        appPasswordChangedAt = o.optLong("appPasswordChangedAt"),
        extras = o.optJSONArray("extras").mapObjects {
            Extra(
                label = it.optString("label"), value = it.optString("value"),
                type = if (it.optString("type") == ExtraType.QA.name) ExtraType.QA else ExtraType.SECRET,
                uid = it.optString("uid").ifEmpty { UUID.randomUUID().toString() },
            )
        },
        history = historyFrom(o),
    )
}

/** Entries saved by the previous build (customer ID, PIN list, Q&A list, 2FA, notes) keep every value. */
private fun legacyEntryFromJSON(o: JSONObject, created: Long): Entry {
    val extras = mutableListOf<Extra>()
    fun addExtra(label: String, value: String, type: ExtraType = ExtraType.SECRET) {
        if (value.isNotEmpty()) extras += Extra(label, value, type)
    }
    val customerID = o.optString("customerID")
    var username = o.optString("username")
    if (username.isEmpty()) username = customerID else addExtra("Customer ID", customerID)
    addExtra("Transaction Password", o.optString("transactionPassword"))
    o.optJSONArray("pins").mapObjects { addExtra(it.optString("label").ifBlank { "PIN" }, it.optString("value")) }
    o.optJSONArray("security").mapObjects { addExtra(it.optString("q"), it.optString("a"), ExtraType.QA) }
    addExtra("2FA / recovery codes", o.optString("twoFA"))
    addExtra("Notes", o.optString("notes"))
    return Entry(
        entryID = o.getString("id"),
        title = o.optString("title"),
        category = Category.fromName(o.optString("category")),
        pinned = o.optBoolean("pinned"),
        createdAt = created,
        updatedAt = o.optLong("updatedAt", created),
        username = username,
        password = o.optString("loginPassword"),
        passwordChangedAt = o.optLong("loginChangedAt"),
        extras = extras,
        history = historyFrom(o),
    )
}
