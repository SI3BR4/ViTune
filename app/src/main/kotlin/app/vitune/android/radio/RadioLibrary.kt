package app.vitune.android.radio

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/** The stations the user saved ("Minhas rádios"). Kept apart from the song database on purpose. */
object RadioLibrary {
    private const val PREFS = "radio_library"
    private const val KEY_SAVED = "saved_stations"

    private var preferences: SharedPreferences? = null
    private val mutableSaved = MutableStateFlow<List<RadioStation>>(emptyList())
    val saved: StateFlow<List<RadioStation>> = mutableSaved.asStateFlow()

    fun init(context: Context) {
        if (preferences != null) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        preferences = prefs
        mutableSaved.value = runCatching {
            val array = JSONArray(prefs.getString(KEY_SAVED, "[]"))
            (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(RadioStation::fromJson) }
        }.getOrDefault(emptyList())
    }

    fun isSaved(id: String) = mutableSaved.value.any { it.id == id }

    fun toggle(station: RadioStation) {
        val current = mutableSaved.value
        mutableSaved.value = if (current.any { it.id == station.id }) current.filterNot { it.id == station.id }
        else listOf(station) + current
        persist()
    }

    private fun persist() {
        val array = JSONArray()
        mutableSaved.value.forEach { array.put(it.toJson()) }
        preferences?.edit { putString(KEY_SAVED, array.toString()) }
    }
}
