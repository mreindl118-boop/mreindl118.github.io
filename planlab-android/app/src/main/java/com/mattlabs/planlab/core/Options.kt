package com.mattlabs.planlab.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * The personal choices on the "Take anything?" card, read from the options/intake document in the log itself.
 * This code is public and those choices are private, so none of them may be written here.
 */
class Options(
    /** Each choice, with its quick amounts. */
    val taken: Map<String, List<String>> = emptyMap(),
    /** Something that is either on or off for a long time, or null. */
    val course: String? = null,
    val mixes: List<Mix> = emptyList(),
    val during: List<During> = emptyList(),
    val notes: List<String> = emptyList(),
    val links: List<Pair<String, String>> = emptyList(),
) {
    /** Two or more of [names] within a day of each other. */
    class Mix(val names: List<String>, val say: String)
    /** This much of [name] while the course is on. */
    class During(val name: String, val amount: String, val say: String)

    companion object {
        const val PATH = "options/intake"

        fun of(book: LogBook): Options {
            val d = book.get(PATH) ?: return Options()
            return Options(
                taken = d.items("taken").associate { it.getString("name") to it.texts("amounts") },
                course = d.str("course"),
                mixes = d.items("mixes").map { Mix(it.texts("names"), it.getString("say")) },
                during = d.items("during").map { During(it.getString("name"), it.getString("amount"), it.getString("say")) },
                notes = d.texts("notes"),
                links = d.items("links").map { it.getString("name") to it.getString("url") },
            )
        }

        private fun JSONObject.array(name: String): JSONArray = optJSONArray(name) ?: JSONArray()
        private fun JSONObject.items(name: String) = array(name).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        private fun JSONObject.texts(name: String) = array(name).let { a -> (0 until a.length()).map { a.getString(it) } }
    }
}
