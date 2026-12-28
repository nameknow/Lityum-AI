package com.lityum.ai.data

import kotlinx.serialization.Serializable

@Serializable
data class WorkspaceInfo(
    val id: String,
    val name: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class WorkspaceSnapshot(
    val id: String,
    val label: String,
    val createdAtMs: Long,
    val fileCount: Int,
    val targetPath: String? = null
)

data class WorkspaceFileEntry(
    val relativePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lineCount: Int
)

data class GrepMatch(
    val relativePath: String,
    val lineNumber: Int,
    val lineText: String
)

data class SymbolEntry(
    val relativePath: String,
    val lineNumber: Int,
    val kind: String,
    val signature: String
)

data class PatchResult(
    val ok: Boolean,
    val updatedContent: String = "",
    val summary: String = "",
    val diffText: String = "",
    val error: String? = null
)

@Serializable
data class VerifyIssue(
    val path: String,
    val line: Int? = null,
    val message: String,
    val isWarning: Boolean = false
)

@Serializable
data class VerifyReport(
    val ok: Boolean,
    val checkedFiles: Int,
    val jsTestsRun: Int = 0,
    val summary: String,
    val issues: List<VerifyIssue> = emptyList(),
    val runtimeOutput: String? = null
)
