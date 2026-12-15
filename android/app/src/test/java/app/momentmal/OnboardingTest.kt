package app.momentmal

import app.momentmal.blocker.AppDomains
import app.momentmal.blocker.BlockerPrefs
import app.momentmal.blocker.WebRules
import app.momentmal.onboarding.ExistingData
import app.momentmal.onboarding.FirstRun
import app.momentmal.onboarding.OnboardingRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingTest {
    private val fresh = ExistingData(blockerKeys = emptySet(), reviewCount = 0, userCardCount = 0)

    // ---------------------------------------------------------------- first-run decision

    @Test fun freshInstallShowsOnboarding() {
        assertEquals(FirstRun.SHOW, OnboardingRules.decide(null, fresh))
    }

    @Test fun storedFlagWins() {
        assertEquals(FirstRun.DONE, OnboardingRules.decide(true, fresh))
        // started but not finished: keep showing it, even though the onboarding itself already saved settings
        assertEquals(FirstRun.SHOW, OnboardingRules.decide(false, fresh.copy(blockerKeys = setOf("blocked"), reviewCount = 3)))
        assertEquals(FirstRun.DONE, OnboardingRules.decide(true, null))
    }

    @Test fun existingUserWithBlockedAppsIsMarkedDone() {
        assertEquals(FirstRun.MARK_DONE, OnboardingRules.decide(null, fresh.copy(blockerKeys = setOf("blocked"))))
        assertEquals(FirstRun.MARK_DONE, OnboardingRules.decide(null, fresh.copy(blockerKeys = setOf("domains"))))
        assertEquals(FirstRun.MARK_DONE, OnboardingRules.decide(null, fresh.copy(blockerKeys = setOf("freemin_com.instagram.android"))))
        assertEquals(FirstRun.MARK_DONE, OnboardingRules.decide(null, fresh.copy(blockerKeys = setOf("base_questions"))))
    }

    @Test fun existingUserWithReviewsOrOwnCardsIsMarkedDone() {
        assertEquals(FirstRun.MARK_DONE, OnboardingRules.decide(null, fresh.copy(reviewCount = 1)))
        assertEquals(FirstRun.MARK_DONE, OnboardingRules.decide(null, fresh.copy(userCardCount = 2)))
    }

    @Test fun unreadableDataCountsAsExistingUser() {
        assertEquals(FirstRun.MARK_DONE, OnboardingRules.decide(null, fresh.copy(reviewCount = null)))
        assertEquals(FirstRun.MARK_DONE, OnboardingRules.decide(null, fresh.copy(userCardCount = null)))
        assertEquals(FirstRun.MARK_DONE, OnboardingRules.decide(null, null))
    }

    @Test fun watchdogBookkeepingIsNotSetup() {
        // the watchdog may run before the first launch and record that protection is off
        assertFalse(OnboardingRules.hasSetup(setOf("protection_off_days")))
        assertEquals(FirstRun.SHOW, OnboardingRules.decide(null, fresh.copy(blockerKeys = setOf("protection_off_days"))))
    }

    // ---------------------------------------------------------------- app → website mapping

    @Test fun wellKnownAppsMapToTheirWebsites() {
        assertEquals(listOf("instagram.com"), AppDomains.of("com.instagram.android"))
        assertEquals(listOf("facebook.com"), AppDomains.of("com.facebook.katana"))
        assertEquals(listOf("tiktok.com"), AppDomains.of("com.zhiliaoapp.musically"))
        assertEquals(listOf("youtube.com"), AppDomains.of("com.google.android.youtube"))
        assertEquals(setOf("x.com", "twitter.com"), AppDomains.of("com.twitter.android").toSet())
        assertEquals(listOf("reddit.com"), AppDomains.of("com.reddit.frontpage"))
        assertEquals(listOf("twitch.tv"), AppDomains.of("tv.twitch.android.app"))
        assertEquals(listOf("9gag.com"), AppDomains.of("com.ninegag.android.app"))
        assertEquals(emptyList<String>(), AppDomains.of("com.example.calculator"))
    }

    @Test fun everyMappedDomainIsAValidBlockedDomain() {
        for (d in AppDomains.BY_PACKAGE.values.flatten()) assertEquals(d, WebRules.normalizeDomain(d))
    }

    @Test fun defaultAppsCoverDefaultWebsites() {
        assertEquals(BlockerPrefs.DEFAULT_DOMAINS, AppDomains.forApps(BlockerPrefs.DEFAULT_BLOCKED))
        assertTrue(AppDomains.allBlocked(BlockerPrefs.DEFAULT_BLOCKED, BlockerPrefs.DEFAULT_DOMAINS))
        assertFalse(AppDomains.allBlocked(BlockerPrefs.DEFAULT_BLOCKED, BlockerPrefs.DEFAULT_DOMAINS - "x.com"))
    }

    @Test fun togglingAnAppAddsAndRemovesItsWebsites() {
        assertEquals(setOf("x.com", "twitter.com"), AppDomains.forToggle("com.twitter.android", true, setOf("com.twitter.android")).add)
        val off = AppDomains.forToggle("com.twitter.android", false, setOf("com.instagram.android"))
        assertEquals(setOf("x.com", "twitter.com"), off.remove)
        assertTrue(off.add.isEmpty())
    }

    @Test fun sharedWebsiteStaysWhileAnotherAppNeedsIt() {
        // two TikTok packages share tiktok.com
        val off = AppDomains.forToggle("com.zhiliaoapp.musically", false, setOf("com.ss.android.ugc.trill"))
        assertTrue(off.remove.isEmpty())
        val last = AppDomains.forToggle("com.ss.android.ugc.trill", false, emptySet())
        assertEquals(setOf("tiktok.com"), last.remove)
    }

    @Test fun switchAddsOrRemovesWebsitesOfBlockedApps() {
        val apps = setOf("com.reddit.frontpage", "com.example.notes")
        assertEquals(setOf("reddit.com"), AppDomains.forSwitch(true, apps).add)
        assertEquals(setOf("reddit.com"), AppDomains.forSwitch(false, apps).remove)
    }
}
