/*
 * Lune Player — remote music player for Android TV.
 * Ported from Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.innertube

import org.json.JSONArray
import org.json.JSONObject

// Tree-walking helpers over org.json, the Kotlin counterparts of Limusic's `find_all`,
// `find_all_shallow`, `find_first_str`, `runs_text` and `last_thumbnail` (models/metadata.rs).

internal fun Any?.obj(key: String): JSONObject? = (this as? JSONObject)?.optJSONObject(key)
internal fun Any?.arr(key: String): JSONArray? = (this as? JSONObject)?.optJSONArray(key)
internal fun Any?.str(key: String): String? = (this as? JSONObject)?.opt(key) as? String
internal fun Any?.bool(key: String): Boolean? = (this as? JSONObject)?.opt(key) as? Boolean

internal fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/** Every value (anywhere under [root]) stored under a key named [key]. */
internal fun findAll(root: Any?, key: String): List<Any> {
    val out = ArrayList<Any>()
    fun walk(v: Any?) {
        when (v) {
            is JSONObject -> {
                val keys = v.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val value = v.opt(k)
                    if (k == key && value != null) out.add(value)
                    walk(value)
                }
            }
            is JSONArray -> for (i in 0 until v.length()) walk(v.opt(i))
        }
    }
    walk(root)
    return out
}

internal fun findAllObjects(root: Any?, key: String): List<JSONObject> =
    findAll(root, key).filterIsInstance<JSONObject>()

/** Like [findAll] but does not descend into a match (an editable playlist row nests a copy of itself). */
internal fun findAllShallow(root: Any?, key: String): List<JSONObject> {
    val out = ArrayList<JSONObject>()
    fun walk(v: Any?) {
        when (v) {
            is JSONObject -> {
                val keys = v.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val value = v.opt(k)
                    if (k == key && value is JSONObject) out.add(value) else walk(value)
                }
            }
            is JSONArray -> for (i in 0 until v.length()) walk(v.opt(i))
        }
    }
    walk(root)
    return out
}

/** First string value under any key named [key]. */
internal fun findFirstStr(root: Any?, key: String): String? {
    when (root) {
        is JSONObject -> {
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = root.opt(k)
                if (k == key && v is String) return v
                findFirstStr(v, key)?.let { return it }
            }
        }
        is JSONArray -> for (i in 0 until root.length()) findFirstStr(root.opt(i), key)?.let { return it }
    }
    return null
}

/** Joined `runs[].text` of a `{ runs: [...] }` object, or null when empty. */
internal fun runsText(v: Any?): String? {
    val runs = v.arr("runs") ?: return null
    val s = runs.objects().joinToString("") { it.str("text") ?: "" }
    return s.ifEmpty { null }
}

/** `{ simpleText }` or `{ runs }`. */
internal fun textOrRuns(v: Any?): String? = v.str("simpleText") ?: runsText(v)

/** The last (largest) url of the first `thumbnails` array found under [node]. */
internal fun lastThumbnail(node: Any?): String? {
    when (node) {
        is JSONObject -> {
            node.optJSONArray("thumbnails")?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.str("url")?.let { return it }
            }
            val keys = node.keys()
            while (keys.hasNext()) lastThumbnail(node.opt(keys.next()))?.let { return it }
        }
        is JSONArray -> for (i in 0 until node.length()) lastThumbnail(node.opt(i))?.let { return it }
    }
    return null
}
