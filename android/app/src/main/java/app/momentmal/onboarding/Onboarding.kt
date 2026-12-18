package app.momentmal.onboarding

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import app.momentmal.container
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.onboardingStore by preferencesDataStore("onboarding")

/** The "onboarding_done" flag and the first-run decision. */
object Onboarding {
    private val DONE = booleanPreferencesKey("onboarding_done")
    private val STUDY_ONLY = booleanPreferencesKey("study_only")

    /** "Flashcards only": no blocking wanted, so no nagging about protection being off. Blocking itself still follows the accessibility service. */
    fun studyOnly(context: Context): Flow<Boolean> = context.onboardingStore.data.map { it[STUDY_ONLY] ?: false }
    suspend fun isStudyOnly(context: Context): Boolean = studyOnly(context).first()
    suspend fun setStudyOnly(context: Context, on: Boolean) {
        context.onboardingStore.edit { it[STUDY_ONLY] = on }
    }

    suspend fun flag(context: Context): Boolean? = context.onboardingStore.data.first()[DONE]

    suspend fun setDone(context: Context, done: Boolean) {
        context.onboardingStore.edit { it[DONE] = done }
    }

    /** True if the first-run onboarding should open now. Existing users are marked done silently. */
    suspend fun shouldShow(context: Context): Boolean {
        val c = context.container
        val flag = flag(context)
        val existing = if (flag != null) null else ExistingData(
            blockerKeys = c.blockerPrefs.storedKeys(),
            reviewCount = runCatching { c.db.reviews().observeCountSince(0).first() }.getOrNull(),
            userCardCount = runCatching { c.db.userCards().all().size }.getOrNull(),
        )
        return when (OnboardingRules.decide(flag, existing)) {
            FirstRun.DONE -> false
            FirstRun.MARK_DONE -> { setDone(context, true); false }
            FirstRun.SHOW -> { if (flag == null) setDone(context, false); true }
        }
    }
}
