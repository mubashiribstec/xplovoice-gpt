package com.xplovoice.app.util

import android.content.Context
import android.provider.ContactsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class ResolvedContact(val name: String, val phoneNumber: String)

sealed class ContactResult {
    data class Found(val contact: ResolvedContact) : ContactResult()
    data class Multiple(val contacts: List<ResolvedContact>) : ContactResult()
    data class NotFound(val name: String) : ContactResult()
    data class PermissionRequired(val name: String) : ContactResult()
}

@Singleton
class ContactResolver @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /**
     * Look up [name] in the phone's contacts.
     * Returns Found, Multiple, or NotFound — never dials on a guess.
     */
    fun resolve(name: String): ContactResult {
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.READ_CONTACTS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return ContactResult.PermissionRequired(name)
        }

        val results = mutableListOf<ResolvedContact>()
        val nameLower = name.lowercase().trim()

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$name%")

        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection, selection, args,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
            )?.use { cursor ->
                val nameIdx   = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (nameIdx >= 0 && numberIdx >= 0) {
                    while (cursor.moveToNext()) {
                        val displayName = cursor.getString(nameIdx) ?: continue
                        val number      = cursor.getString(numberIdx)?.replace(" ", "") ?: continue
                        results.add(ResolvedContact(displayName, number))
                    }
                }
            }
        } catch (e: Exception) {
            return ContactResult.NotFound(name)
        }

        // De-duplicate by number
        val unique = results.distinctBy { it.phoneNumber }

        return when {
            unique.isEmpty() -> ContactResult.NotFound(name)
            unique.size == 1 -> ContactResult.Found(unique.first())
            else -> {
                // Prefer exact name match if only one exact hit
                val exact = unique.filter { it.name.lowercase() == nameLower }
                when {
                    exact.size == 1 -> ContactResult.Found(exact.first())
                    else -> ContactResult.Multiple(unique.take(5))
                }
            }
        }
    }
}
