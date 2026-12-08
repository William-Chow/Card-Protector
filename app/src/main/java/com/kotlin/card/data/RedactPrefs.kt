package com.kotlin.card.data

import android.content.Context
import android.content.SharedPreferences
import com.kotlin.card.filter.MAX_REVEALED_DIGITS
import com.kotlin.card.filter.MaskMode
import com.kotlin.card.filter.MaskPolicy
import com.kotlin.card.filter.keepCounts
import com.kotlin.card.photo.CoverStyle
import com.kotlin.card.ui.theme.ThemeMode

/** The mask glyphs the picker offers, in the order it shows them. */
val MASK_SYMBOLS = listOf('*', '•', '#', 'x', '$', '!', '@', '%', '^', '&')

/**
 * Five presentation toggles — theme, mask glyph, reveal mode, reveal count, and
 * how the photo screen covers things — so the redaction sheet and the photo
 * screen honour the choices made on the main screen, and so the theme stops
 * resetting on every cold start. One counter rides along: how many things the
 * user has finished, which times the rating request and says nothing about
 * what they redacted.
 *
 * **No input or output text is ever written here, and none ever should be.**
 * This file is the one thing `xml/backup_rules.xml` and
 * `xml/data_extraction_rules.xml` allow off the device, by name — a glyph
 * preference is not sensitive, a card number is, and putting one here would
 * quietly break the "On-device" badge the app shows in its own header.
 *
 * Those two files used to be the commented-out scaffolding template, which under
 * `android:allowBackup="true"` meant everything the app wrote went to the user's
 * cloud backup and this paragraph was the only thing standing in the way. They
 * are allowlists now, so the rule is enforced rather than described.
 *
 * Plain [SharedPreferences] on purpose: `androidx.preference` and DataStore
 * would each be a new dependency for four integers.
 */
class RedactPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = ThemeMode.entries.getOrElse(prefs.getInt(KEY_THEME_MODE, 0)) { ThemeMode.System }
        set(value) = prefs.edit().putInt(KEY_THEME_MODE, value.ordinal).apply()

    var maskSymbolIndex: Int
        get() = prefs.getInt(KEY_MASK_SYMBOL, 0).coerceIn(MASK_SYMBOLS.indices)
        set(value) = prefs.edit().putInt(KEY_MASK_SYMBOL, value).apply()

    var maskMode: MaskMode
        get() = MaskMode.entries.getOrElse(prefs.getInt(KEY_MASK_MODE, 0)) { MaskMode.LAST }
        set(value) = prefs.edit().putInt(KEY_MASK_MODE, value.ordinal).apply()

    var keepN: Int
        get() = prefs.getInt(KEY_KEEP_N, 4).coerceIn(0, MAX_REVEALED_DIGITS)
        set(value) = prefs.edit().putInt(KEY_KEEP_N, value).apply()

    var coverStyle: CoverStyle
        get() = CoverStyle.entries.getOrElse(prefs.getInt(KEY_COVER_STYLE, 0)) { CoverStyle.Solid }
        set(value) = prefs.edit().putInt(KEY_COVER_STYLE, value.ordinal).apply()

    /**
     * How many things the user has finished — a copy from the main button, a
     * picture shared or saved — counted only to time the rating request.
     */
    var finishedActions: Int
        get() = prefs.getInt(KEY_FINISHED_ACTIONS, 0)
        set(value) = prefs.edit().putInt(KEY_FINISHED_ACTIONS, value).apply()

    /** The stored choices as the redactor sees them. */
    fun maskPolicy(): MaskPolicy {
        val (leading, trailing) = keepCounts(maskMode, keepN)
        return MaskPolicy(MASK_SYMBOLS[maskSymbolIndex], leading, trailing)
    }

    private companion object {
        const val NAME = "cardpro"
        const val KEY_THEME_MODE = "themeMode"
        const val KEY_MASK_SYMBOL = "maskSymbolIndex"
        const val KEY_MASK_MODE = "maskMode"
        const val KEY_KEEP_N = "keepN"
        const val KEY_COVER_STYLE = "coverStyle"
        const val KEY_FINISHED_ACTIONS = "finishedActions"
    }
}
