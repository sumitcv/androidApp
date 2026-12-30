package com.local.monthlyexpense.Data

import com.local.monthlyexpense.Domain.Book
import com.local.monthlyexpense.Domain.Category
import com.local.monthlyexpense.Domain.EXTRA_COLORS
import com.local.monthlyexpense.Domain.Entry
import com.local.monthlyexpense.Domain.Part
import com.local.monthlyexpense.Domain.newId
import com.local.monthlyexpense.Domain.parseAmount
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.math.BigDecimal
import java.time.YearMonth

/** The backup format. It is the same one the HTML sample writes, so its backups open here too. */
object BookCodec {
    fun encode(book: Book): String = JSONObject().apply {
        put("categories", JSONArray(book.categories.map { cat ->
            JSONObject().put("id", cat.id).put("name", cat.name).put("color", "#%06x".format(cat.color and 0xFFFFFF)).apply {
                cat.hiddenFrom?.let { put("hiddenFrom", it.toString()) }
            }
        }))
        put("months", JSONObject().apply {
            for ((month, box) in book.months.toSortedMap()) put(month.toString(), JSONObject().apply {
                for ((catId, entries) in box) put(catId, JSONArray(entries.map(::encodeEntry)))
            })
        })
        put("salaries", encodeAmounts(book.salaries.mapKeys { it.key.toString() }))
        put("goals", encodeAmounts(book.goals))
        put("budgets", encodeAmounts(book.limits))
        put("autoCopy", book.autoCopy)
        put("autoCopied", book.autoCopied?.toString().orEmpty())
    }.toString(1)

    private fun encodeAmounts(amounts: Map<String, Long>) = JSONObject().apply { amounts.forEach { (key, value) -> put(key, rupees(value)) } }

    private fun encodeEntry(entry: Entry) = JSONObject().put("id", entry.id).put("trackId", entry.trackId).put("name", entry.name)
        .put("amt", rupees(entry.amt)).put("paidTo", entry.paidTo).put("dueDay", entry.dueDay).put("dueNext", entry.isDueNext).put("paid", entry.paid)
        .put("subtopics", JSONArray(entry.parts.map { JSONObject().put("id", it.id).put("name", it.name).put("amt", rupees(it.amt)) }))

    private fun rupees(paise: Long): Number = if (paise % 100 == 0L) paise / 100 else BigDecimal(paise).movePointLeft(2).toDouble()

    /** Rebuilds everything field by field, so a damaged file cannot break the app. Throws [JSONException] if it is not a backup. */
    fun decode(text: String): Book {
        val raw = JSONObject(text)
        val rawMonths = raw.getJSONObject("months")
        val categories = raw.getJSONArray("categories").objects().mapNotNull { cat ->
            val id = cat.optString("id")
            val name = cat.optString("name")
            if (id.isEmpty() || name.isEmpty()) null else Category(id, name, parseColor(cat.optString("color")), parseMonth(cat.optString("hiddenFrom")))
        }.distinctBy { it.id }
        if (categories.isEmpty()) throw JSONException("No categories")

        // Older backups have no trackId: link those entries by category and name.
        val linked = HashMap<String, String>()
        val usedIds = HashSet<String>()
        val months = rawMonths.keys().asSequence().toList().sorted().mapNotNull { key ->
            val month = parseMonth(key) ?: return@mapNotNull null
            val box = rawMonths.optJSONObject(key) ?: return@mapNotNull null
            month to categories.associate { cat ->
                cat.id to box.optJSONArray(cat.id).objects().map { item ->
                    val name = item.optString("name").ifEmpty { "Item" }
                    val label = cat.id + "|" + name.lowercase()
                    val trackId = item.optString("trackId").ifEmpty { linked[label] ?: newId() }
                    linked.putIfAbsent(label, trackId)
                    val id = item.optString("id").takeIf { it.isNotEmpty() && usedIds.add(it) } ?: newId()
                    Entry(id, trackId, name, amount(item), item.optString("paidTo"), item.optInt("dueDay").coerceIn(0, 31), item.optBoolean("dueNext"), item.optBoolean("paid"),
                        item.optJSONArray("subtopics").objects().map { Part(newId(), it.optString("name").ifEmpty { "Part" }, amount(it)) })
                }
            }
        }.toMap()
        return Book(
            categories = categories,
            months = months,
            salaries = amounts(raw, "salaries").mapNotNull { (key, value) -> parseMonth(key)?.let { it to value } }.toMap(),
            goals = amounts(raw, "goals").filterValues { it > 0 },
            limits = amounts(raw, "budgets").filterValues { it > 0 },
            autoCopy = raw.optBoolean("autoCopy", true),
            autoCopied = parseMonth(raw.optString("autoCopied")),
        )
    }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    private fun amount(item: JSONObject, key: String = "amt") = parseAmount(item.optString(key)) ?: 0L
    private fun amounts(raw: JSONObject, name: String): Map<String, Long> {
        val box = raw.optJSONObject(name) ?: return emptyMap()
        return box.keys().asSequence().associateWith { amount(box, it) }
    }
    private fun parseMonth(text: String) = if (Regex("\\d{4}-(0[1-9]|1[0-2])").matches(text)) YearMonth.parse(text) else null
    private fun parseColor(text: String) = if (Regex("#[0-9a-fA-F]{6}").matches(text)) 0xFF000000 or text.drop(1).toLong(16) else EXTRA_COLORS[0]
}
