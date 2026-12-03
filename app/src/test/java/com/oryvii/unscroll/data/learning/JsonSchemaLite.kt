package com.oryvii.unscroll.data.learning

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive

/**
 * A small JSON Schema (draft 2020-12) validator for the subset the learning schemas use. It is
 * deliberately strict about the schema itself: a keyword it does not implement throws instead of being
 * ignored, so a schema can never look stricter than it is checked to be.
 */
internal class JsonSchemaLite(private val root: JsonObject) {
    fun validate(instance: JsonElement): List<String> = validate(root, instance, "$")

    private fun validate(schema: JsonObject, value: JsonElement, path: String): List<String> {
        val problems = mutableListOf<String>()
        for ((keyword, argument) in schema.entrySet()) {
            when (keyword) {
                in ANNOTATIONS -> Unit
                "\$ref" -> problems += validate(resolve(argument.asString), value, path)
                "type" -> if (!matchesType(argument, value)) problems += "$path: expected type $argument"
                "const" -> if (argument != value) problems += "$path: expected $argument"
                "enum" -> if (argument.asJsonArray.none { it == value }) problems += "$path: $value is not one of $argument"
                "pattern" -> if (value.isString() && !Regex(argument.asString).containsMatchIn(value.asString)) {
                    problems += "$path: '${value.asString}' does not match ${argument.asString}"
                }
                "minLength" -> if (value.isString() && value.asString.length < argument.asInt) problems += "$path: shorter than ${argument.asInt}"
                "minimum" -> if (value.isNumber() && value.asDouble < argument.asDouble) problems += "$path: below ${argument.asDouble}"
                "maximum" -> if (value.isNumber() && value.asDouble > argument.asDouble) problems += "$path: above ${argument.asDouble}"
                "minItems" -> if (value.isJsonArray && value.asJsonArray.size() < argument.asInt) problems += "$path: fewer than ${argument.asInt} items"
                "maxItems" -> if (value.isJsonArray && value.asJsonArray.size() > argument.asInt) problems += "$path: more than ${argument.asInt} items"
                "uniqueItems" -> if (argument.asBoolean && value.isJsonArray && value.asJsonArray.toSet().size != value.asJsonArray.size()) {
                    problems += "$path: repeated items"
                }
                "items" -> if (value.isJsonArray) {
                    value.asJsonArray.forEachIndexed { i, element -> problems += validate(argument.asJsonObject, element, "$path[$i]") }
                }
                "required" -> if (value.isJsonObject) {
                    argument.asJsonArray.forEach { if (!value.asJsonObject.has(it.asString)) problems += "$path: missing '${it.asString}'" }
                }
                "properties" -> if (value.isJsonObject) {
                    for ((name, sub) in argument.asJsonObject.entrySet()) {
                        value.asJsonObject.get(name)?.let { problems += validate(sub.asJsonObject, it, "$path.$name") }
                    }
                }
                "additionalProperties" -> if (value.isJsonObject) problems += additionalProperties(schema, argument, value.asJsonObject, path)
                "propertyNames" -> if (value.isJsonObject) {
                    value.asJsonObject.keySet().forEach { name -> problems += validate(argument.asJsonObject, JsonPrimitive(name), "$path.<$name>") }
                }
                "minProperties" -> if (value.isJsonObject && value.asJsonObject.size() < argument.asInt) problems += "$path: fewer than ${argument.asInt} properties"
                "maxProperties" -> if (value.isJsonObject && value.asJsonObject.size() > argument.asInt) problems += "$path: more than ${argument.asInt} properties"
                else -> throw UnsupportedOperationException("JsonSchemaLite does not implement '$keyword'")
            }
        }
        return problems
    }

    private fun additionalProperties(schema: JsonObject, argument: JsonElement, value: JsonObject, path: String): List<String> {
        val declared = schema.getAsJsonObject("properties")?.keySet().orEmpty()
        val extras = value.keySet() - declared
        return when {
            argument.isJsonPrimitive && argument.asJsonPrimitive.isBoolean ->
                if (argument.asBoolean) emptyList() else extras.map { "$path: unknown property '$it'" }
            argument.isJsonObject -> extras.flatMap { validate(argument.asJsonObject, value.get(it), "$path.$it") }
            else -> throw UnsupportedOperationException("additionalProperties must be a boolean or a schema")
        }
    }

    private fun resolve(ref: String): JsonObject {
        require(ref.startsWith("#/\$defs/")) { "Only local \$defs references are supported: $ref" }
        return root.getAsJsonObject("\$defs").getAsJsonObject(ref.removePrefix("#/\$defs/"))
    }

    private fun matchesType(argument: JsonElement, value: JsonElement): Boolean {
        val names = if (argument is JsonArray) argument.map { it.asString } else listOf(argument.asString)
        return names.any { name ->
            when (name) {
                "object" -> value.isJsonObject
                "array" -> value.isJsonArray
                "string" -> value.isString()
                "boolean" -> value.isJsonPrimitive && value.asJsonPrimitive.isBoolean
                "integer" -> value.isNumber() && value.asDouble % 1.0 == 0.0
                "number" -> value.isNumber()
                "null" -> value.isJsonNull
                else -> throw UnsupportedOperationException("Unknown type '$name'")
            }
        }
    }

    private fun JsonElement.isString() = isJsonPrimitive && asJsonPrimitive.isString
    private fun JsonElement.isNumber() = isJsonPrimitive && asJsonPrimitive.isNumber

    private companion object {
        val ANNOTATIONS = setOf("\$schema", "\$id", "\$defs", "\$comment", "title", "description", "examples", "default")
    }
}
