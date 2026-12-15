package com.nikhil.documents

import android.content.Context
import android.content.SharedPreferences

class PreferenceManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("doc_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_LAST_OPENED_PDF = "last_opened_pdf"
    }

    fun saveLastOpenedPdf(path: String) {
        prefs.edit().putString(KEY_LAST_OPENED_PDF, path).apply()
    }

    fun getLastOpenedPdf(): String? {
        return prefs.getString(KEY_LAST_OPENED_PDF, null)
    }
}
