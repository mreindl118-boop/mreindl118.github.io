package com.mattlabs.planlab.core

import java.time.LocalDate
import org.json.JSONObject

/**
 * Matt's log: small documents by path, such as days/2026-12-24, intake/<id>, sessions/<id> and courses/2026-07-15.
 * Every document has "updated" (ms). A cleared field is kept as null and a removed document as a marker, so that merging
 * two copies never brings back something Matt took out. Documents are never changed in place.
 */
class LogBook(val docs: Map<String, JSONObject> = emptyMap()) {
    fun get(path: String): JSONObject? = docs[path]?.takeIf { !it.optBoolean("deleted") }
    fun day(date: LocalDate): JSONObject? = get("days/$date")

    /** Documents of one kind, each with its "id". */
    fun list(kind: String): List<JSONObject> = docs.filter { (k, v) -> k.startsWith("$kind/") && !v.optBoolean("deleted") }
        .map { (k, v) -> copy(v).put("id", k.substringAfter('/')) }

    fun on(kind: String, date: LocalDate): List<JSONObject> = list(kind).filter { it.str("date") == date.toString() }

    fun set(path: String, fields: Map<String, Any?>, now: Long): LogBook {
        val doc = get(path)?.let(::copy) ?: JSONObject()
        for ((k, v) in fields) doc.put(k, v ?: JSONObject.NULL)
        return LogBook(docs + (path to doc.put("updated", now)))
    }

    fun remove(path: String, now: Long): LogBook = LogBook(docs + (path to JSONObject().put("deleted", true).put("updated", now)))

    /** Both copies together. Where they disagree on a field, the copy changed last wins. */
    fun merge(other: LogBook): LogBook = LogBook((docs.keys + other.docs.keys).associateWith { path ->
        val a = docs[path]; val b = other.docs[path]
        if (a == null) b!! else if (b == null) a else {
            val (old, new) = if (a.optLong("updated") >= b.optLong("updated")) b to a else a to b
            if (old.optBoolean("deleted") || new.optBoolean("deleted")) new
            else copy(old).also { o -> new.keys().forEach { k -> o.put(k, new.get(k)) } }
        }
    })

    fun same(other: LogBook): Boolean = docs.mapValues { plain(it.value) } == other.docs.mapValues { plain(it.value) }

    fun toJson(): JSONObject = JSONObject().put("v", 1).put("docs", JSONObject().also { o -> for (k in docs.keys.sorted()) o.put(k, docs.getValue(k)) })

    companion object {
        private fun copy(o: JSONObject) = JSONObject().also { c -> o.keys().forEach { k -> c.put(k, o.get(k)) } }
        private fun plain(o: JSONObject): Map<String, String> = o.keys().asSequence().associateWith { o.get(it).toString() }

        /** Throws when [doc] is not a log, so a file that can't be read is never mistaken for an empty one. */
        fun parse(doc: JSONObject): LogBook {
            val d = doc.getJSONObject("docs")
            return LogBook(d.keys().asSequence().associateWith { d.getJSONObject(it) })
        }
    }
}
