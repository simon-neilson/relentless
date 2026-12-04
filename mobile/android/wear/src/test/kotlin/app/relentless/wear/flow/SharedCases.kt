package app.relentless.wear.flow

import app.relentless.wear.link.Protocol
import java.io.File
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The cases in mobile/test/fixtures/set_flow, shared with the phone's Dart tests (SPEC §8.9). */
object SharedCases {
    fun load(file: String): List<JsonObject> {
        val dir = System.getProperty("setFlowCases") ?: error("setFlowCases isn't set")
        val root = Protocol.json.parseToJsonElement(File(dir, file).readText()).jsonObject
        val cases = root.getValue("cases").jsonArray.map { it.jsonObject }
        check(cases.isNotEmpty()) { "No cases in $file" }
        return cases
    }

    val JsonObject.name: String get() = getValue("name").jsonPrimitive.content

    inline fun <reified T> JsonElement.decode(): T = Protocol.json.decodeFromJsonElement(this)
}
