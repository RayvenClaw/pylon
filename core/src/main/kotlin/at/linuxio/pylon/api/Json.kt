package at.linuxio.pylon.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Proxmox says numbers as numbers or as words, and yes and no as 1 and 0. These read either.

val JsonElement?.obj: JsonObject get() = this as? JsonObject ?: JsonObject(emptyMap())
val JsonElement?.list: List<JsonObject> get() = (this as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
val JsonElement?.text: String? get() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

fun JsonObject.str(name: String): String = this[name].text.orEmpty()
fun JsonObject.opt(name: String): String? = this[name].text?.takeIf { it.isNotEmpty() }
fun JsonObject.num(name: String): Double? = this[name].text?.let { it.toDoubleOrNull() ?: if (it == "true") 1.0 else if (it == "false") 0.0 else null }
fun JsonObject.long(name: String): Long = num(name)?.toLong() ?: 0
fun JsonObject.int(name: String): Int = long(name).toInt()
fun JsonObject.bool(name: String, otherwise: Boolean = false): Boolean = num(name)?.let { it != 0.0 } ?: otherwise
fun JsonObject.child(name: String): JsonObject = this[name].obj
fun JsonObject.children(name: String): List<JsonObject> = this[name].list
