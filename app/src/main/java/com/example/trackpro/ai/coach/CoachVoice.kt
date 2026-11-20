package com.example.trackpro.ai.coach

import android.content.Context
import android.content.res.Resources
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.util.Log
import com.example.trackpro.R
import com.example.trackpro.managerClasses.utilities.AppLanguage
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the coach says, in the driver's language and units. Pure apart from reading strings. */
object CoachPhrases {
    private const val FEET_PER_METER = 3.28084

    /** A distance as the number spoken: metres to the nearest [meterStep], or feet to [feetStep]. */
    fun spoken(meters: Double, metric: Boolean, meterStep: Int, feetStep: Int): Int {
        val value = abs(meters)
        return if (metric) {
            ((value / meterStep).roundToInt() * meterStep).coerceAtLeast(meterStep)
        } else {
            ((value * FEET_PER_METER / feetStep).roundToInt() * feetStep).coerceAtLeast(feetStep)
        }
    }

    /** The sentence for a cue, or null when there is nothing worth saying. */
    fun text(res: Resources, cue: CoachCue, metric: Boolean): String? = when (cue) {
        is CoachCue.BrakeNow -> res.getString(R.string.coach_brake_now)
        is CoachCue.BrakeSoon -> res.getString(
            if (metric) R.string.coach_brake_soon_m else R.string.coach_brake_soon_ft,
            spoken(cue.meters.toDouble(), metric, meterStep = 10, feetStep = 50)
        )
        is CoachCue.Corner -> when {
            abs(cue.brakeDeltaM) >= BRAKE_WORTH_SAYING_M -> res.getString(
                when {
                    cue.brakeDeltaM > 0 && metric -> R.string.coach_corner_later_m
                    cue.brakeDeltaM > 0 -> R.string.coach_corner_later_ft
                    metric -> R.string.coach_corner_earlier_m
                    else -> R.string.coach_corner_earlier_ft
                },
                spoken(cue.brakeDeltaM, metric, meterStep = 5, feetStep = 10)
            )
            cue.apexDeltaKmh <= -APEX_WORTH_SAYING_KMH -> res.getString(R.string.coach_apex_slower)
            cue.apexDeltaKmh >= APEX_WORTH_SAYING_KMH -> res.getString(R.string.coach_apex_faster)
            else -> null
        }
        is CoachCue.OffLine -> res.getString(
            when {
                cue.side == Side.LEFT && metric -> R.string.coach_line_left_m
                cue.side == Side.LEFT -> R.string.coach_line_left_ft
                metric -> R.string.coach_line_right_m
                else -> R.string.coach_line_right_ft
            },
            spoken(cue.meters.toDouble(), metric, meterStep = 1, feetStep = 5)
        )
    }

    private const val BRAKE_WORTH_SAYING_M = 10.0
    private const val APEX_WORTH_SAYING_KMH = 5.0
}

/**
 * Speaks the coach's cues through the phone's text-to-speech.
 *
 * A call to brake interrupts whatever is being said, since it is only any use now; anything
 * else is dropped if the coach is already talking, since by the time it was said it would be
 * about the last corner. Say nothing rather than say it late.
 */
class CoachVoice(context: Context, private val metric: () -> Boolean) {
    private val localized = AppLanguage.wrap(context.applicationContext)
    private var ready = false
    private var engine: TextToSpeech? = null

    init {
        engine = TextToSpeech(localized) { status ->
            val tts = engine
            if (status == TextToSpeech.SUCCESS && tts != null) {
                val locale = localized.resources.configuration.locales[0]
                val result = tts.setLanguage(locale)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.w(TAG, "No speech voice for $locale; using the engine's default")
                }
                tts.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                ready = true
            } else {
                Log.w(TAG, "Text-to-speech unavailable (status $status)")
            }
        }
    }

    fun say(cue: CoachCue) {
        val tts = engine ?: return
        if (!ready) return
        val text = CoachPhrases.text(localized.resources, cue, metric()) ?: return
        if (cue is CoachCue.BrakeNow) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "coach-brake")
        } else if (!tts.isSpeaking) {
            tts.speak(text, TextToSpeech.QUEUE_ADD, null, "coach")
        }
    }

    fun shutdown() {
        engine?.stop()
        engine?.shutdown()
        engine = null
        ready = false
    }

    private companion object {
        const val TAG = "CoachVoice"
    }
}
