package com.example.protocol

import com.example.data.model.AuthType
import com.example.data.model.CapabilityKind
import com.example.data.model.HubScope
import com.example.data.model.ManifestCapability
import com.example.data.model.ParsedPluginManifest
import com.example.data.model.TransportType
import org.json.JSONObject

/**
 * Converts OpenAPI 3.x / Swagger 2.x JSON specifications into a REST_ADAPTER plugin manifest
 * with typed JSON-Schema MCP tools for every operation.
 */
object OpenApiImporter {
    fun parseOpenApiSpec(rawJson: String, fallbackUrl: String = ""): Result<ParsedPluginManifest> =
        runCatching {
            val root = JSONObject(rawJson.trim())
            val info = root.optJSONObject("info")
            val title = info?.optString("title")?.takeIf { it.isNotBlank() } ?: "OpenAPI Service"
            val version = info?.optString("version")?.takeIf { it.isNotBlank() } ?: "1.0.0"
            val desc = info?.optString("description")?.takeIf { it.isNotBlank() }
                ?: "Imported from OpenAPI/Swagger specification"

            val servers = root.optJSONArray("servers")
            val serverUrl = when {
                servers != null && servers.length() > 0 -> servers.optJSONObject(0)?.optString("url").orEmpty()
                root.has("host") -> {
                    val scheme = root.optJSONArray("schemes")?.optString(0)?.ifBlank { "https" } ?: "https"
                    val host = root.optString("host")
                    val basePath = root.optString("basePath", "")
                    "$scheme://$host$basePath"
                }
                else -> fallbackUrl.substringBeforeLast("/openapi").substringBeforeLast("/swagger")
            }.trimEnd('/')

            val paths = root.optJSONObject("paths") ?: error("OpenAPI JSON is missing a 'paths' object.")
            val capabilities = mutableListOf<ManifestCapability>()
            val httpMethods = listOf("get", "post", "put", "patch", "delete")

            paths.keys().forEach { path ->
                val pathItem = paths.optJSONObject(path) ?: return@forEach
                httpMethods.forEach { method ->
                    val op = pathItem.optJSONObject(method) ?: return@forEach
                    val opId = op.optString("operationId").trim().ifEmpty {
                        val slug = path.trim('/').replace(Regex("[^a-zA-Z0-9]+"), "_").trim('_').ifEmpty { "root" }
                        "${method}_$slug"
                    }.lowercase().replace(Regex("[^a-z0-9_]+"), "_")

                    val summary = op.optString("summary", op.optString("description", "${method.uppercase()} $path")).take(160)
                    val props = JSONObject()

                    // Extract query/path parameters
                    val paramsArr = op.optJSONArray("parameters")
                    if (paramsArr != null) {
                        for (i in 0 until paramsArr.length()) {
                            val p = paramsArr.optJSONObject(i) ?: continue
                            val pName = p.optString("name").trim()
                            if (pName.isEmpty()) continue
                            val schemaObj = p.optJSONObject("schema")
                            val type = schemaObj?.optString("type") ?: p.optString("type", "string")
                            props.put(
                                pName,
                                JSONObject().apply {
                                    put("type", type)
                                    put("description", p.optString("description", "${p.optString("in", "query")} parameter"))
                                },
                            )
                        }
                    }

                    // Extract requestBody JSON properties (OpenAPI 3.x)
                    val reqSchema = op.optJSONObject("requestBody")
                        ?.optJSONObject("content")
                        ?.optJSONObject("application/json")
                        ?.optJSONObject("schema")
                    val bodyProps = reqSchema?.optJSONObject("properties")
                    if (bodyProps != null) {
                        bodyProps.keys().forEach { k ->
                            val propDef = bodyProps.optJSONObject(k) ?: JSONObject().put("type", "string")
                            props.put(k, propDef)
                        }
                    }

                    val inputSchema = JSONObject().apply {
                        put("type", "object")
                        put("properties", props)
                    }.toString()

                    capabilities.add(
                        ManifestCapability(
                            kind = CapabilityKind.TOOL,
                            name = opId,
                            description = summary,
                            inputSchemaJson = inputSchema,
                            httpMethod = method.uppercase(),
                            pathSuffix = path,
                        ),
                    )
                    if (capabilities.size >= 40) return@forEach
                }
            }

            require(capabilities.isNotEmpty()) { "No callable operations found in OpenAPI spec." }

            val id = title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "openapi_plugin" }
            ParsedPluginManifest(
                id = id,
                name = title,
                version = version,
                description = desc,
                vendor = "OpenAPI Import",
                transport = TransportType.REST_ADAPTER,
                endpointUrl = serverUrl,
                authType = AuthType.BEARER,
                authHeaderName = "Authorization",
                protocolVersion = "2025-03-26",
                requestedScopes = listOf(HubScope.HTTP_RELAY.id, HubScope.HUB_STATUS.id),
                capabilities = capabilities,
                enrollmentSource = "OpenAPI Spec",
            )
        }
}
