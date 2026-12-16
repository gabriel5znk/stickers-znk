package com.stickerforge.app.util

import com.stickerforge.app.model.AppLanguage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AppLocaleTest {

    @Test
    fun `auto language defaults to English for non-Spanish locales`() {
        assertTrue(AppLocale.resolveIsEnglish(AppLanguage.AUTO, Locale.ENGLISH))
        assertTrue(AppLocale.resolveIsEnglish(AppLanguage.AUTO, Locale.US))
        assertTrue(AppLocale.resolveIsEnglish(AppLanguage.AUTO, Locale.FRENCH))
        assertTrue(AppLocale.resolveIsEnglish(AppLanguage.AUTO, Locale.GERMAN))
        assertTrue(AppLocale.resolveIsEnglish(AppLanguage.AUTO, Locale.JAPANESE))
        assertTrue(AppLocale.resolveIsEnglish(AppLanguage.AUTO, Locale("pt", "BR")))
        assertTrue(AppLocale.resolveIsEnglish(AppLanguage.AUTO, Locale("ru", "RU")))
    }

    @Test
    fun `auto language resolves Spanish for Spanish locales`() {
        assertFalse(AppLocale.resolveIsEnglish(AppLanguage.AUTO, Locale("es")))
        assertFalse(AppLocale.resolveIsEnglish(AppLanguage.AUTO, Locale("es", "MX")))
        assertFalse(AppLocale.resolveIsEnglish(AppLanguage.AUTO, Locale("es", "ES")))
    }

    @Test
    fun `manual language overrides system locale`() {
        assertTrue(AppLocale.resolveIsEnglish(AppLanguage.ENGLISH, Locale("es", "ES")))
        assertFalse(AppLocale.resolveIsEnglish(AppLanguage.SPANISH, Locale.US))
        assertFalse(AppLocale.resolveIsEnglish(AppLanguage.SPANISH, Locale.FRENCH))
    }
}
