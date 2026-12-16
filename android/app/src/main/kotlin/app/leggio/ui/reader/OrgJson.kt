package app.leggio.ui.reader

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** [BridgeJson] on Android's org.json. */
object OrgJson : BridgeJson {
    override fun parse(text: String): Any? = fromOrg(JSONTokener(text).nextValue())

    override fun stringify(value: Any?): String = toOrg(value).let { if (it === JSONObject.NULL) "null" else it.toString() }

    private fun fromOrg(v: Any?): Any? =
        when (v) {
            null, JSONObject.NULL -> null
            is JSONObject -> v.keys().asSequence().associateWithTo(LinkedHashMap()) { fromOrg(v.get(it)) }
            is JSONArray -> (0 until v.length()).map { fromOrg(v.get(it)) }
            else -> v
        }

    private fun toOrg(v: Any?): Any =
        when (v) {
            null -> JSONObject.NULL
            is Map<*, *> -> JSONObject().also { o -> v.forEach { (k, x) -> o.put(k as String, toOrg(x)) } }
            is List<*> -> JSONArray().also { a -> v.forEach { a.put(toOrg(it)) } }
            else -> v
        }
}
