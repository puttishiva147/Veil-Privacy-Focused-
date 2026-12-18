package com.veil.privacy.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "protected_contact_group_members",
    primaryKeys = ["groupId", "contactId"],
    foreignKeys = [
        ForeignKey(entity = ProtectedContactGroup::class, parentColumns = ["id"], childColumns = ["groupId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ProtectedContact::class, parentColumns = ["id"], childColumns = ["contactId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("contactId")]
)
data class ProtectedContactGroupMember(
    val groupId: Long,
    val contactId: Long
)
