package com.veil.privacy.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.veil.privacy.model.ProtectedContactGroup
import com.veil.privacy.model.ProtectedContactGroupMember
import kotlinx.coroutines.flow.Flow

@Dao
interface ProtectedContactGroupDao {
    @Query("SELECT * FROM protected_contact_groups ORDER BY name COLLATE NOCASE")
    fun getGroupsFlow(): Flow<List<ProtectedContactGroup>>

    @Query("SELECT * FROM protected_contact_groups WHERE id = :groupId LIMIT 1")
    fun getGroup(groupId: Long): ProtectedContactGroup?

    @Query("SELECT c.* FROM protected_contacts c INNER JOIN protected_contact_group_members m ON c.id = m.contactId WHERE m.groupId = :groupId ORDER BY c.displayName COLLATE NOCASE")
    fun getMembers(groupId: Long): List<com.veil.privacy.model.ProtectedContact>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertGroup(group: ProtectedContactGroup): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addMembers(members: List<ProtectedContactGroupMember>)

    @Query("DELETE FROM protected_contact_group_members WHERE groupId = :groupId AND contactId = :contactId")
    fun removeMember(groupId: Long, contactId: Long)

    @Query("DELETE FROM protected_contact_group_members WHERE groupId = :groupId")
    fun clearMembers(groupId: Long)

    @Query("DELETE FROM protected_contact_groups WHERE id = :groupId")
    fun deleteGroup(groupId: Long)

    @Query("SELECT COUNT(*) FROM protected_contact_group_members WHERE groupId = :groupId")
    fun memberCount(groupId: Long): Int
}
