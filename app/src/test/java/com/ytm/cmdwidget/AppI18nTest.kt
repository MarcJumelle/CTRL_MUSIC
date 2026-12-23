package com.ytm.cmdwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AppI18nTest {

    @Test
    fun resolveSystemLanguage_supportsFourLanguagesAndFallsBackToEnglish() {
        assertEquals(AppLanguage.FR, AppI18n.resolveSystemLanguage(Locale.FRANCE))
        assertEquals(AppLanguage.FR, AppI18n.resolveSystemLanguage(Locale("fr", "CA")))
        assertEquals(AppLanguage.EN, AppI18n.resolveSystemLanguage(Locale.US))
        assertEquals(AppLanguage.EN, AppI18n.resolveSystemLanguage(Locale.UK))
        assertEquals(AppLanguage.ES, AppI18n.resolveSystemLanguage(Locale("es", "ES")))
        assertEquals(AppLanguage.ES, AppI18n.resolveSystemLanguage(Locale("es", "MX")))
        assertEquals(AppLanguage.ZH, AppI18n.resolveSystemLanguage(Locale.SIMPLIFIED_CHINESE))
        assertEquals(AppLanguage.ZH, AppI18n.resolveSystemLanguage(Locale("zh", "CN")))

        // Unsupported locales must fall back to English
        assertEquals(AppLanguage.EN, AppI18n.resolveSystemLanguage(Locale.GERMANY))
        assertEquals(AppLanguage.EN, AppI18n.resolveSystemLanguage(Locale.ITALY))
        assertEquals(AppLanguage.EN, AppI18n.resolveSystemLanguage(Locale.JAPAN))
        assertEquals(AppLanguage.EN, AppI18n.resolveSystemLanguage(Locale("pt", "BR")))
        assertEquals(AppLanguage.EN, AppI18n.resolveSystemLanguage(Locale("ru", "RU")))
        assertEquals(AppLanguage.EN, AppI18n.resolveSystemLanguage(Locale("ar", "EG")))
    }

    @Test
    fun fromCode_parsesVariantsAndRejectsUnknownCodes() {
        assertEquals(AppLanguage.FR, AppI18n.fromCode("fr"))
        assertEquals(AppLanguage.FR, AppI18n.fromCode("FR_CA"))
        assertEquals(AppLanguage.EN, AppI18n.fromCode("en-US"))
        assertEquals(AppLanguage.ES, AppI18n.fromCode("es"))
        assertEquals(AppLanguage.ZH, AppI18n.fromCode("zh-CN"))
        assertNull(AppI18n.fromCode("de"))
        assertNull(AppLanguage.values().let { AppI18n.fromCode("") })
        assertNull(AppI18n.fromCode(null))
    }

    @Test
    fun allStringFields_areNonBlankAcrossEveryLanguage() {
        val fields = AppStrings::class.java.declaredFields.filter { it.type == String::class.java }
        assertTrue("Expected AppStrings fields to be inspected", fields.size > 150)
        AppLanguage.values().forEach { lang ->
            val bundle = AppI18n.strings(lang)
            fields.forEach { field ->
                field.isAccessible = true
                val value = field.get(bundle) as? String
                assertTrue(
                    "Blank string ${field.name} in language ${lang.name}",
                    !value.isNullOrBlank()
                )
            }
        }
    }

    @Test
    fun frenchStrings_neverContainForbiddenSeedOrGraineTerms() {
        val fr = AppI18n.strings(AppLanguage.FR)
        val forbidden = Regex("\\b(seeds?|graines?)\\b", RegexOption.IGNORE_CASE)
        AppStrings::class.java.declaredFields
            .filter { it.type == String::class.java }
            .forEach { field ->
                field.isAccessible = true
                val value = field.get(fr) as String
                assertFalse(
                    "Forbidden term found in FR.${field.name}: $value",
                    forbidden.containsMatchIn(value)
                )
            }
    }

    @Test
    fun formatStrings_matchExpectedArgumentTypesAcrossAllLanguages() {
        val specPattern = Regex("%(?:\\d+\\$)?([sd])")
        val en = AppI18n.strings(AppLanguage.EN)
        val fmtFields = AppStrings::class.java.declaredFields
            .filter { it.type == String::class.java && it.name.endsWith("Fmt") }
        assertTrue("Expected *Fmt fields", fmtFields.isNotEmpty())

        fmtFields.forEach { field ->
            field.isAccessible = true
            val enTemplate = field.get(en) as String
            val expectedArgs = buildSampleArgs(enTemplate, specPattern)

            AppLanguage.values().forEach { lang ->
                val template = field.get(AppI18n.strings(lang)) as String
                val formatted = String.format(Locale.ROOT, template, *expectedArgs)
                assertTrue(
                    "Empty formatted result for ${lang.name}.${field.name}",
                    formatted.isNotBlank()
                )
            }
        }
    }

    @Test
    fun keyLabels_areDistinctAcrossLanguages() {
        val fr = AppI18n.strings(AppLanguage.FR)
        val en = AppI18n.strings(AppLanguage.EN)
        val es = AppI18n.strings(AppLanguage.ES)
        val zh = AppI18n.strings(AppLanguage.ZH)

        assertNotEquals(fr.howItWorks, en.howItWorks)
        assertNotEquals(en.howItWorks, es.howItWorks)
        assertNotEquals(es.howItWorks, zh.howItWorks)
        assertNotEquals(fr.welcomeBanner, en.welcomeBanner)
        assertNotEquals(fr.languageTitle, en.languageTitle)
        assertNotEquals(en.languageTitle, es.languageTitle)
        assertNotEquals(es.languageTitle, zh.languageTitle)

        // Helpers should map every enum value cleanly
        AppLanguage.values().forEach { lang ->
            val s = AppI18n.strings(lang)
            ThemePreset.values().forEach { assertTrue(AppI18n.themeLabel(it, s).isNotBlank()) }
            DotDensity.values().forEach { assertTrue(AppI18n.densityLabel(it, s).isNotBlank()) }
            PlayerSourceMode.values().forEach { assertTrue(AppI18n.playerModeLabel(it, s).isNotBlank()) }
        }
    }

    private fun buildSampleArgs(template: String, pattern: Regex): Array<Any> {
        val ordered = mutableMapOf<Int, String>()
        var implicitIdx = 1
        pattern.findAll(template).forEach { match ->
            val raw = match.value
            val explicit = Regex("%(\\d+)\\$").find(raw)?.groupValues?.get(1)?.toIntOrNull()
            val idx = explicit ?: implicitIdx++
            ordered[idx] = match.groupValues[1]
        }
        val maxIdx = ordered.keys.maxOrNull() ?: 0
        return Array(maxIdx) { pos ->
            when (ordered[pos + 1]) {
                "d" -> 3
                else -> "SAMPLE"
            }
        }
    }
}
