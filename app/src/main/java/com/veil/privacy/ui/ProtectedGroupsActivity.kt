package com.veil.privacy.ui

import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.veil.privacy.R
import com.veil.privacy.databinding.ActivityProtectedGroupsBinding
import com.veil.privacy.model.ProtectedContact
import com.veil.privacy.model.ProtectedContactGroup
import com.veil.privacy.model.ProtectedContactGroupMember
import com.veil.privacy.storage.VeilDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ProtectedGroupsActivity : AppCompatActivity() {
 private lateinit var binding: ActivityProtectedGroupsBinding
 private lateinit var db: VeilDatabase
 private var contacts: List<ProtectedContact> = emptyList()

 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  binding = ActivityProtectedGroupsBinding.inflate(layoutInflater)
  setContentView(binding.root)
  com.veil.privacy.util.InsetsUtils.applySystemBarInsets(binding.root)
  db = VeilDatabase.getInstance(this)
  binding.btnBack.setOnClickListener { finish() }
  binding.btnCreateGroup.setOnClickListener { promptCreateGroup() }
  lifecycleScope.launch { db.protectedContactDao().getAllFlow().collectLatest { contacts = it } }
  lifecycleScope.launch { db.protectedContactGroupDao().getGroupsFlow().collectLatest { renderGroups(it) } }
 }

 private fun promptCreateGroup() {
  val input = EditText(this).apply { hint = "Group name" }
  AlertDialog.Builder(this).setTitle("Create protected group")
   .setMessage("Give this group a name. You can select multiple protected contacts next.")
   .setView(input).setNegativeButton("Cancel", null)
   .setPositiveButton("Continue") { _, _ ->
    val name = input.text.toString().trim()
    if (name.isBlank()) Toast.makeText(this, "Enter a group name", Toast.LENGTH_SHORT).show()
    else lifecycleScope.launch {
     val id = withContext(Dispatchers.IO) { db.protectedContactGroupDao().insertGroup(ProtectedContactGroup(name = name)) }
     chooseMembers(id, name, emptyList())
    }
   }.show()
 }

 private fun chooseMembers(groupId: Long, groupName: String, current: List<ProtectedContact>) {
  if (contacts.isEmpty()) {
   Toast.makeText(this, "Protect at least one number before adding group members", Toast.LENGTH_LONG).show()
   return
  }
  val labels = contacts.map { c -> if (c.selectedPhoneNumber.isBlank()) c.displayName else "${c.displayName} • ${c.selectedPhoneNumber}" }.toTypedArray()
  val selected = BooleanArray(contacts.size) { i -> current.any { it.id == contacts[i].id } }
  AlertDialog.Builder(this).setTitle("Members • $groupName")
   .setMultiChoiceItems(labels, selected) { _, which, checked -> selected[which] = checked }
   .setNegativeButton("Cancel", null)
   .setPositiveButton("Save members") { _, _ ->
    lifecycleScope.launch(Dispatchers.IO) {
     db.protectedContactGroupDao().clearMembers(groupId)
     val members = contacts.filterIndexed { i, _ -> selected[i] }.map { ProtectedContactGroupMember(groupId, it.id) }
     db.protectedContactGroupDao().addMembers(members)
     withContext(Dispatchers.Main) { Toast.makeText(this@ProtectedGroupsActivity, "Group members saved", Toast.LENGTH_SHORT).show() }
    }
   }.show()
 }

 private fun renderGroups(groups: List<ProtectedContactGroup>) {
  binding.layoutGroups.removeAllViews()
  binding.tvGroupCount.text = "${groups.size} group${if (groups.size == 1) "" else "s"}"
  if (groups.isEmpty()) binding.layoutGroups.addView(TextView(this).apply {
   text = "No groups yet\nCreate a group to organize multiple protected numbers."
   textSize = 14f; setTextColor(getColor(R.color.veil_text_medium)); setPadding(18, 28, 18, 28)
  })
  groups.forEach { group ->
   val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16,14,16,12); setBackgroundResource(R.drawable.bg_circle_icon) }
   val title = TextView(this).apply { text = group.name; textSize = 16f; setTextColor(getColor(R.color.veil_text_high)); setTypeface(typeface, android.graphics.Typeface.BOLD) }
   val count = TextView(this).apply { textSize = 12f; setTextColor(getColor(R.color.veil_text_medium)) }
   val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
   val edit = MaterialButton(this).apply {
    text = "Manage members"
    setOnClickListener { lifecycleScope.launch {
     val members = withContext(Dispatchers.IO) { db.protectedContactGroupDao().getMembers(group.id) }
     chooseMembers(group.id, group.name, members)
    } }
   }
   val delete = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
    text = "Delete"
    setOnClickListener { AlertDialog.Builder(this@ProtectedGroupsActivity).setTitle("Delete ${group.name}?")
     .setMessage("This removes the group only. Protected contacts and their protection rules stay intact.")
     .setNegativeButton("Cancel", null).setPositiveButton("Delete") { _, _ ->
      lifecycleScope.launch(Dispatchers.IO) { db.protectedContactGroupDao().deleteGroup(group.id) }
     }.show()
    }
   }
   actions.addView(edit); actions.addView(delete); card.addView(title); card.addView(count); card.addView(actions)
   binding.layoutGroups.addView(card, LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = 12 })
   lifecycleScope.launch {
    val members = withContext(Dispatchers.IO) { db.protectedContactGroupDao().getMembers(group.id) }
    count.text = "${members.size} protected contact${if (members.size == 1) "" else "s"}"
   }
  }
 }
}