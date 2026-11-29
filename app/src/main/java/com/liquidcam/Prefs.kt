package com.liquidcam

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.store by preferencesDataStore("liquidcam")

/** Satu pengaturan bertipe Int. key == null berarti tidak disimpan. */
class S(val key: String?, d: Int) { var v by mutableIntStateOf(d) }

/** Semua pengaturan disimpan offline lewat DataStore */
object Prefs {
    suspend fun load(c: Context, l: List<S>) {
        val p = c.store.data.first()
        l.forEach { s -> s.key?.let { k -> p[intPreferencesKey(k)]?.let { s.v = it } } }
    }
    suspend fun save(c: Context, s: S) {
        s.key?.let { k -> c.store.edit { it[intPreferencesKey(k)] = s.v } }
    }
}
