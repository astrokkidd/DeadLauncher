package com.astrokkidd.deadlauncher.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class Contact(val name: String, val numbers: List<ContactNumber>) {
    /** The number to ring: the one marked default, else a mobile, else the first. */
    val best: ContactNumber get() = numbers.firstOrNull { it.primary } ?: numbers.firstOrNull { it.mobile } ?: numbers.first()
}

data class ContactNumber(val number: String, val label: String, val primary: Boolean, val mobile: Boolean)

/** Phone contacts for the terminal's `call` command. */
object Contacts {
    fun canRead(context: Context) = granted(context, Manifest.permission.READ_CONTACTS)
    fun canCall(context: Context) = granted(context, Manifest.permission.CALL_PHONE)

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** Every contact with at least one phone number, sorted by name. */
    suspend fun all(context: Context): List<Contact> = withContext(Dispatchers.IO) {
        if (!canRead(context)) return@withContext emptyList()
        val byContact = linkedMapOf<Long, Pair<String, MutableList<ContactNumber>>>()
        runCatching {
            context.contentResolver.query(
                Phone.CONTENT_URI,
                arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME_PRIMARY, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_SUPER_PRIMARY),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val name = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    val number = c.getString(2)?.takeIf { it.isNotBlank() } ?: continue
                    val type = c.getInt(3)
                    val label = Phone.getTypeLabel(context.resources, type, c.getString(4)).toString()
                    val entry = byContact.getOrPut(id) { name to mutableListOf() }
                    // The same number is often stored twice (e.g. by two synced accounts).
                    if (entry.second.none { digits(it.number) == digits(number) }) {
                        entry.second += ContactNumber(number, label, primary = c.getInt(5) != 0, mobile = type == Phone.TYPE_MOBILE)
                    }
                }
            }
        }
        byContact.values.map { (name, numbers) -> Contact(name, numbers) }.sortedBy { it.name.lowercase(Locale.getDefault()) }
    }

    private fun digits(s: String) = s.filter { it.isDigit() }

    /** True if [s] looks like a phone number rather than a name. */
    fun isNumber(s: String) = s.isNotBlank() && s.all { it.isDigit() || it in "+-() #*" } && digits(s).length >= 3

    private fun norm(s: String) = s.lowercase(Locale.getDefault()).filter { it.isLetterOrDigit() }

    /** Exact name first, then names (or any word in them) starting with [query], then names containing it. */
    fun match(contacts: List<Contact>, query: String): List<Contact> {
        val q = norm(query)
        if (q.isEmpty()) return emptyList()
        contacts.filter { norm(it.name) == q }.takeIf { it.isNotEmpty() }?.let { return it }
        contacts.filter { c -> norm(c.name).startsWith(q) || c.name.split(' ').any { norm(it).startsWith(q) } }
            .takeIf { it.isNotEmpty() }?.let { return it }
        return contacts.filter { norm(it.name).contains(q) }
    }

    /** Rings [number] straight away if allowed; otherwise opens the dialer with it filled in. */
    fun call(context: Context, number: String) {
        val uri = Uri.fromParts("tel", number, null)
        val intent = if (canCall(context)) Intent(Intent.ACTION_CALL, uri) else Intent(Intent.ACTION_DIAL, uri)
        // The phone app is exempt from the lock, so calls are never gated.
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }
}
