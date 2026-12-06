package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import dev.benyamin.lethe.data.db.entity.FolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {

    @Query("SELECT * FROM folders ORDER BY path COLLATE NOCASE")
    fun observeAll(): Flow<List<FolderEntity>>

    @Query(
        "SELECT * FROM folders WHERE instr(path, '/') = 0 " +
            "ORDER BY displayName COLLATE NOCASE",
    )
    fun observeTopLevel(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE path = :path")
    fun observeByPath(path: String): Flow<FolderEntity?>

    @Query(
        """
        SELECT * FROM folders
        WHERE substr(path, 1, length(:parent) + 1) = :parent || '/'
            AND instr(substr(path, length(:parent) + 2), '/') = 0
        ORDER BY displayName COLLATE NOCASE
        """,
    )
    fun observeChildren(parent: String): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY path COLLATE NOCASE")
    suspend fun getAll(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE path = :path")
    suspend fun getByPath(path: String): FolderEntity?

    @Upsert
    suspend fun upsert(folder: FolderEntity)

    @Upsert
    suspend fun upsertAll(folders: List<FolderEntity>)

    @Query("DELETE FROM folders")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(folders: List<FolderEntity>) {
        deleteAll()
        upsertAll(folders)
    }
}
