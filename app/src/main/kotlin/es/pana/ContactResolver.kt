package es.pana

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telephony.PhoneNumberUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun Context.readFavorite(): Favorite = with(getSharedPreferences("private", Context.MODE_PRIVATE)) {
    Favorite(getString("alias", "").orEmpty(), getString("phone", "").orEmpty(), getString("user", "").orEmpty())
}

internal class ContactResolver(private val context: Context) {
    // Null means the agenda is unavailable. An empty list means no match.
    suspend fun agenda(name: String, forVoiceCall: Boolean = false): List<PhoneMatch>? = withContext(Dispatchers.IO) {
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return@withContext null
        }
        try {
            val fields = arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.NORMALIZED_NUMBER, Phone.CONTACT_ID)
            context.contentResolver.query(Phone.CONTENT_URI, fields, null, null, null)?.use { rows ->
                buildSet {
                    while (rows.moveToNext()) {
                        val display = rows.getString(0) ?: continue
                        val raw = rows.getString(1)
                        val normalized = rows.getString(2) ?: raw ?: continue
                        if (forVoiceCall) {
                            // Keep ambiguous and special destinations for review even if the ordinary
                            // picker filters them. A normalized column can omit post-dial codes.
                            val number = if (raw != null && raw.matches(plainNumber)) {
                                PhoneNumberUtils.stripSeparators(normalized)
                            } else raw.orEmpty()
                            val match = PhoneMatch(display, number)
                            if (match.matchesName(name)) add(rows.getLong(3) to match)
                        } else {
                            val match = PhoneMatch(display, PhoneNumberUtils.stripSeparators(normalized))
                            if (match.matches(name)) add(0L to match)
                        }
                    }
                }.map { it.second }.sortedBy { it.name }
            }
        } catch (_: RuntimeException) {
            null
        }
    }

    suspend fun phone(command: Command): List<PhoneMatch>? {
        val favorite = context.readFavorite()
        if (favorite.matches(command)) return listOf(PhoneMatch(favorite.alias, favorite.phone))
        return agenda(command.value, forVoiceCall = true)
    }

    private companion object {
        val plainNumber = Regex("\\+?[0-9(). -]+")
    }
}
