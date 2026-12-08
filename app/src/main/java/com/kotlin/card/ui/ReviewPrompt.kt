package com.kotlin.card.ui

import android.app.Activity
import com.google.android.play.core.review.ReviewManagerFactory
import com.kotlin.card.data.RedactPrefs

/**
 * Ask for a Play rating through Play's own in-app sheet, after the user has
 * finished something a few times — the moment they are most likely to think the
 * app worked. 5.2 had no ratings at all, and a listing with none converts worse
 * than one with a handful.
 *
 * Asked twice at most per install, at the [FIRST_ASK]th and [SECOND_ASK]th
 * finished action: Play decides whether the sheet actually shows (it rations
 * it, and never shows it to someone who already rated), and the app is never
 * told, so a second chance covers a first request Play swallowed. No custom
 * "Do you like the app?" gate in front of it — Play's policy forbids steering
 * who gets asked.
 *
 * A request replaces the interstitial that moment would otherwise have shown:
 * one interruption per finished action, never two.
 */
object ReviewPrompt {

    const val FIRST_ASK = 3
    const val SECOND_ASK = 20

    /** True when the [count]th finished action is one to ask at. */
    fun isAskMoment(count: Int): Boolean = count == FIRST_ASK || count == SECOND_ASK

    /** Count one finished action; true when this is the moment to ask. */
    fun countFinished(prefs: RedactPrefs): Boolean {
        val count = prefs.finishedActions + 1
        // Past the last ask the count has done its job; stop writing it.
        if (count > SECOND_ASK) return false
        prefs.finishedActions = count
        return isAskMoment(count)
    }

    /**
     * Request the sheet. Silent on every failure: no Play Store, no network, a
     * sideloaded build, or Play deciding not to show it all end the same way —
     * the user carries on and nothing else waits on this.
     */
    fun ask(activity: Activity) {
        val manager = ReviewManagerFactory.create(activity)
        manager.requestReviewFlow().addOnCompleteListener { request ->
            if (request.isSuccessful && !activity.isFinishing && !activity.isDestroyed) {
                manager.launchReviewFlow(activity, request.result)
            }
        }
    }
}
