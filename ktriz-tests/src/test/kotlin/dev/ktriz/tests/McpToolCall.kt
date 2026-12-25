package dev.ktriz.tests

import dev.ktriz.mcp.buildServer
import io.modelcontextprotocol.kotlin.sdk.ExperimentalMcpApi
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.testing.ChannelTransport
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject

/** Calls a tool of a fresh server through the public API, as a client would. */
@OptIn(ExperimentalMcpApi::class)
internal fun callTool(
    name: String,
    arguments: JsonObject,
): CallToolResult =
    runBlocking {
        val (clientTransport, serverTransport) = ChannelTransport.createLinkedPair()
        val server = buildServer()
        server.createSession(serverTransport)
        val client = Client(clientInfo = Implementation(name = "ktriz-test-client", version = "test"))
        client.connect(clientTransport)
        try {
            client.callTool(CallToolRequest(CallToolRequestParams(name = name, arguments = arguments)))
        } finally {
            client.close()
            server.close()
        }
    }
