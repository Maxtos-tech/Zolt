package com.maxtos.zolt.memory

import com.maxtos.zolt.data.MemoryDao
import com.maxtos.zolt.data.MemoryEntity
import java.util.UUID

/**
 * Local memory API. Call save only after the user explicitly approves a memory.
 * Search is restricted to approved entries.
 */
class MemoryRepository(private val dao: MemoryDao) {
    suspend fun saveApproved(
        title: String,
        content: String,
        category: String = "general",
        userApproved: Boolean
    ): String {
        require(userApproved) { "Ask the user to approve this memory before saving it." }
        require(title.isNotBlank() && content.isNotBlank()) { "Memory title and content are required." }
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        dao.save(
            MemoryEntity(
                id = id,
                title = title.take(160),
                content = content.take(20_000),
                category = category.take(60),
                approvedByUser = true,
                createdAt = now,
                updatedAt = now
            )
        )
        return id
    }

    suspend fun search(query: String): List<MemoryEntity> {
        if (query.isBlank()) return dao.getApproved()
        return dao.searchApproved(query.trim().take(120))
    }

    suspend fun delete(id: String) = dao.delete(id)

    suspend fun clearAll() = dao.clearAll()
}
