package com.lityum.ai.tools.mcp

import kotlinx.serialization.Serializable

@Serializable
enum class McpApprovalPolicy {
    ALWAYS_ASK,
    TRUSTED
}

@Serializable
data class McpToolInfo(
    val name: String,
    val description: String = "",
    val inputSchemaJson: String = "{}"
)

@Serializable
data class McpServerConfig(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val allowLocalNetwork: Boolean = false,
    val approvalPolicy: McpApprovalPolicy = McpApprovalPolicy.ALWAYS_ASK,
    val hasAuthToken: Boolean = false,
    val cachedTools: List<McpToolInfo> = emptyList(),
    val lastConnectedAtMs: Long? = null
)

data class McpApprovalRequest(
    val requestId: String,
    val serverId: String,
    val serverName: String,
    val toolName: String,
    val argumentsPreview: String
)
