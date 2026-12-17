package com.stickerforge.app.data

import android.content.Context
import android.content.SharedPreferences
import com.stickerforge.app.model.AppLanguage
import com.stickerforge.app.model.PackSortOption

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getPackSortOption(): PackSortOption {
        val name = prefs.getString(KEY_PACK_SORT_OPTION, null) ?: return PackSortOption.CREATED_DESC
        return PackSortOption.entries.firstOrNull { it.name == name } ?: PackSortOption.CREATED_DESC
    }

    fun setPackSortOption(option: PackSortOption) {
        prefs.edit().putString(KEY_PACK_SORT_OPTION, option.name).apply()
    }

    fun isSkipDeleteStickerConfirm(): Boolean {
        return prefs.getBoolean(KEY_SKIP_DELETE_STICKER_CONFIRM, false)
    }

    fun setSkipDeleteStickerConfirm(skip: Boolean) {
        prefs.edit().putBoolean(KEY_SKIP_DELETE_STICKER_CONFIRM, skip).apply()
    }

    fun getAppLanguage(): AppLanguage {
        val name = prefs.getString(KEY_APP_LANGUAGE, null) ?: return AppLanguage.AUTO
        return AppLanguage.entries.firstOrNull { it.name == name } ?: AppLanguage.AUTO
    }

    fun setAppLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_APP_LANGUAGE, language.name).apply()
    }

    fun isDisclaimerAccepted(): Boolean {
        return prefs.getBoolean(KEY_DISCLAIMER_ACCEPTED, false)
    }

    fun setDisclaimerAccepted(accepted: Boolean) {
        prefs.edit().putBoolean(KEY_DISCLAIMER_ACCEPTED, accepted).apply()
    }

    companion object {
        private const val PREFS_NAME = "zinko_app_prefs"
        private const val KEY_PACK_SORT_OPTION = "pack_sort_option"
        private const val KEY_SKIP_DELETE_STICKER_CONFIRM = "skip_delete_sticker_confirm"
        private const val KEY_APP_LANGUAGE = "app_language"
        private const val KEY_DISCLAIMER_ACCEPTED = "legal_disclaimer_accepted"
    }
}
