package com.maxtos.zolt.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "'legacy'") val conversationId: String = "legacy"
)

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey val id: String,
    val title: String,
    val content: String,
    val category: String = "general",
    val approvedByUser: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val mimeType: String,
    val importedAt: Long = System.currentTimeMillis(),
    val characterCount: Int = 0
)

@Entity(tableName = "document_chunks")
data class DocumentChunkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: String,
    val chunkIndex: Int,
    val content: String
)


@Entity(tableName = "agent_runs")
data class AgentRunEntity(
    @PrimaryKey val runId: String,
    val task: String,
    val status: String = "queued",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_tasks")
data class AgentTaskEntity(
    @PrimaryKey val taskId: String,
    val runId: String,
    val agentName: String,
    val assignedAgent: String = agentName,
    val assignment: String,
    val dependenciesJson: String = "[]",
    val status: String = "queued",
    val progress: Int = 0,
    val attempt: Int = 0,
    val maxRetries: Int = 2,
    val endpoint: String = "",
    val model: String = "",
    val enabledToolsJson: String = "[]",
    val output: String = "",
    val lastError: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_messages")
data class AgentMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val runId: String,
    val fromAgent: String,
    val toAgent: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_approvals")
data class AgentApprovalEntity(
    @PrimaryKey val approvalId: String,
    val runId: String,
    val taskId: String,
    val agentName: String,
    val pluginId: String,
    val action: String,
    val input: String,
    val status: String = "pending",
    val createdAt: Long = System.currentTimeMillis(),
    val resolvedAt: Long = 0L
)

@Entity(tableName = "agent_audit")
data class AgentAuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val runId: String,
    val taskId: String = "",
    val agentName: String = "",
    val event: String,
    val detail: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages WHERE conversationId = :conversationId ORDER BY id ASC")
    suspend fun getMessages(conversationId: String): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_sessions ORDER BY updatedAt DESC")
    suspend fun getSessions(): List<ChatSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSession(session: ChatSessionEntity)

    @Insert
    suspend fun insert(message: ChatMessageEntity)

    @Query("UPDATE chat_sessions SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateSession(id: String, title: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM chat_messages WHERE conversationId = :conversationId")
    suspend fun deleteMessages(conversationId: String)

    @Query("DELETE FROM chat_sessions WHERE id = :conversationId")
    suspend fun deleteSession(conversationId: String)
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories WHERE approvedByUser = 1 ORDER BY updatedAt DESC")
    suspend fun getApproved(): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE approvedByUser = 1 AND (title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%') ORDER BY updatedAt DESC")
    suspend fun searchApproved(query: String): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(memory: MemoryEntity)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM memories")
    suspend fun clearAll()
}

@Dao
interface DocumentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDocument(document: DocumentEntity)

    @Insert
    suspend fun insertChunks(chunks: List<DocumentChunkEntity>)

    @Query("SELECT * FROM documents ORDER BY importedAt DESC")
    suspend fun getDocuments(): List<DocumentEntity>

    @Query("SELECT * FROM document_chunks ORDER BY id DESC LIMIT :limit")
    suspend fun getRecentChunks(limit: Int): List<DocumentChunkEntity>

    @Query("SELECT * FROM document_chunks WHERE content LIKE '%' || :term || '%' ORDER BY id DESC LIMIT :limit")
    suspend fun searchChunks(term: String, limit: Int): List<DocumentChunkEntity>

    @Query("DELETE FROM document_chunks WHERE documentId = :documentId")
    suspend fun deleteChunks(documentId: String)

    @Query("DELETE FROM documents WHERE id = :documentId")
    suspend fun deleteDocument(documentId: String)

    @Query("SELECT COUNT(*) FROM document_chunks WHERE documentId = :documentId")
    suspend fun chunkCount(documentId: String): Int
}


@Dao
interface AgentTeamDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveRun(run: AgentRunEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveTasks(tasks: List<AgentTaskEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveTask(task: AgentTaskEntity)

    @Insert
    suspend fun addMessage(message: AgentMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveApproval(approval: AgentApprovalEntity)

    @Insert
    suspend fun addAudit(event: AgentAuditEntity)

    @Query("SELECT * FROM agent_runs ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun recentRuns(limit: Int = 20): List<AgentRunEntity>

    @Query("SELECT * FROM agent_tasks WHERE runId = :runId ORDER BY updatedAt ASC")
    suspend fun tasks(runId: String): List<AgentTaskEntity>

    @Query("SELECT * FROM agent_messages WHERE runId = :runId ORDER BY createdAt ASC")
    suspend fun messages(runId: String): List<AgentMessageEntity>

    @Query("SELECT * FROM agent_approvals WHERE runId = :runId ORDER BY createdAt ASC")
    suspend fun approvals(runId: String): List<AgentApprovalEntity>

    @Query("SELECT * FROM agent_approvals WHERE status = 'pending' ORDER BY createdAt ASC")
    suspend fun pendingApprovals(): List<AgentApprovalEntity>

    @Query("SELECT * FROM agent_audit WHERE runId = :runId ORDER BY createdAt DESC LIMIT :limit")
    suspend fun audit(runId: String, limit: Int = 300): List<AgentAuditEntity>

    @Query("UPDATE agent_tasks SET assignedAgent = :assignedAgent, assignment = :assignment, endpoint = :endpoint, model = :model, enabledToolsJson = :toolsJson, maxRetries = :maxRetries, updatedAt = :now WHERE taskId = :taskId")
    suspend fun reassignTask(taskId: String, assignedAgent: String, assignment: String, endpoint: String, model: String, toolsJson: String, maxRetries: Int, now: Long = System.currentTimeMillis())

    @Query("UPDATE agent_tasks SET status = :status, progress = :progress, output = :output, lastError = :error, attempt = :attempt, updatedAt = :now WHERE taskId = :taskId")
    suspend fun updateTask(taskId: String, status: String, progress: Int, output: String, error: String, attempt: Int, now: Long = System.currentTimeMillis())

    @Query("UPDATE agent_approvals SET status = :status, resolvedAt = :now WHERE approvalId = :approvalId")
    suspend fun resolveApproval(approvalId: String, status: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE agent_approvals SET status = 'expired', resolvedAt = :now WHERE status = 'pending' AND runId = :runId")
    suspend fun expirePendingApprovals(runId: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE agent_approvals SET status = 'expired', resolvedAt = :now WHERE status = 'pending' AND runId IN (SELECT runId FROM agent_runs WHERE status = 'interrupted')")
    suspend fun expireInterruptedApprovals(now: Long = System.currentTimeMillis())

    @Query("UPDATE agent_runs SET status = 'interrupted', updatedAt = :now WHERE status IN ('planning', 'running', 'paused')")
    suspend fun markInterruptedRuns(now: Long = System.currentTimeMillis())

    @Query("UPDATE agent_tasks SET status = 'interrupted', lastError = 'App process stopped before task completion.', updatedAt = :now WHERE status IN ('running', 'retrying', 'awaiting_approval')")
    suspend fun markInterruptedTasks(now: Long = System.currentTimeMillis())

    @Query("UPDATE agent_runs SET status = :status, updatedAt = :now WHERE runId = :runId")
    suspend fun updateRunStatus(runId: String, status: String, now: Long = System.currentTimeMillis())
}

@Database(
    entities = [ChatMessageEntity::class, ChatSessionEntity::class, MemoryEntity::class, DocumentEntity::class, DocumentChunkEntity::class,
        AgentRunEntity::class, AgentTaskEntity::class, AgentMessageEntity::class, AgentApprovalEntity::class, AgentAuditEntity::class],
    version = 5,
    exportSchema = false
)
abstract class ZoltDatabase : RoomDatabase() {
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun memoryDao(): MemoryDao
    abstract fun documentDao(): DocumentDao
    abstract fun agentTeamDao(): AgentTeamDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS memories (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, content TEXT NOT NULL, category TEXT NOT NULL, approvedByUser INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)"
                )
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS documents (id TEXT NOT NULL PRIMARY KEY, displayName TEXT NOT NULL, mimeType TEXT NOT NULL, importedAt INTEGER NOT NULL, characterCount INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS document_chunks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, documentId TEXT NOT NULL, chunkIndex INTEGER NOT NULL, content TEXT NOT NULL)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS agent_runs (runId TEXT NOT NULL PRIMARY KEY, task TEXT NOT NULL, status TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS agent_tasks (taskId TEXT NOT NULL PRIMARY KEY, runId TEXT NOT NULL, agentName TEXT NOT NULL, assignedAgent TEXT NOT NULL, assignment TEXT NOT NULL, dependenciesJson TEXT NOT NULL, status TEXT NOT NULL, progress INTEGER NOT NULL, attempt INTEGER NOT NULL, maxRetries INTEGER NOT NULL, endpoint TEXT NOT NULL, model TEXT NOT NULL, enabledToolsJson TEXT NOT NULL, output TEXT NOT NULL, lastError TEXT NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS agent_messages (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, runId TEXT NOT NULL, fromAgent TEXT NOT NULL, toAgent TEXT NOT NULL, content TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS agent_approvals (approvalId TEXT NOT NULL PRIMARY KEY, runId TEXT NOT NULL, taskId TEXT NOT NULL, agentName TEXT NOT NULL, pluginId TEXT NOT NULL, action TEXT NOT NULL, input TEXT NOT NULL, status TEXT NOT NULL, createdAt INTEGER NOT NULL, resolvedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS agent_audit (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, runId TEXT NOT NULL, taskId TEXT NOT NULL, agentName TEXT NOT NULL, event TEXT NOT NULL, detail TEXT NOT NULL, createdAt INTEGER NOT NULL)")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS chat_sessions (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN conversationId TEXT NOT NULL DEFAULT 'legacy'")
                db.execSQL("INSERT OR IGNORE INTO chat_sessions (id, title, createdAt, updatedAt) SELECT 'legacy', 'Previous chat', MIN(createdAt), MAX(createdAt) FROM chat_messages")
                db.execSQL("INSERT OR IGNORE INTO chat_sessions (id, title, createdAt, updatedAt) VALUES ('legacy', 'Previous chat', 0, 0)")
            }
        }

        @Volatile private var INSTANCE: ZoltDatabase? = null

        fun getInstance(context: Context): ZoltDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ZoltDatabase::class.java,
                    "zolt.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().also { INSTANCE = it }
            }
    }
}
