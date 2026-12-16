package com.onev.app.window.i18n

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LocaleManagerTest {

    @Test
    fun indonesianIsDefaultForUnknownValues() {
        assertEquals(LocaleManager.INDONESIAN, LocaleManager.normalize(null))
        assertEquals(LocaleManager.INDONESIAN, LocaleManager.normalize(""))
        assertEquals(LocaleManager.INDONESIAN, LocaleManager.normalize("fr"))
        assertEquals(LocaleManager.INDONESIAN, LocaleManager.normalize("id"))
    }

    @Test
    fun englishIsSelectable() {
        assertEquals(LocaleManager.ENGLISH, LocaleManager.normalize("en"))
    }

    @Test
    fun localesMapToIndonesianAndEnglish() {
        assertEquals(Locale("id", "ID"), LocaleManager.localeFor("id"))
        assertEquals(Locale.ENGLISH, LocaleManager.localeFor("en"))
        assertEquals(Locale("id", "ID"), LocaleManager.localeFor("anything"))
    }
}
