package app.momentmal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.momentmal.session.SessionMode
import app.momentmal.ui.settings.AppsScreen
import app.momentmal.ui.settings.BackupScreen
import app.momentmal.ui.settings.ContentScreen
import app.momentmal.ui.stats.StatsScreen
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import app.momentmal.ui.settings.LimitsScreen
import app.momentmal.ui.settings.PauseScreen
import app.momentmal.ui.settings.SettingsScreen
import app.momentmal.ui.start.StartScreen
import app.momentmal.ui.study.StudyScreen
import app.momentmal.ui.study.studyViewModel
import app.momentmal.ui.theme.setThemedContent

/** Launcher entry: direct study. Never redirects to a blocked app afterwards. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // pick up content edits from GitHub (at most every 6 h)
        lifecycleScope.launch { container.sync.syncIfStale() }
        lifecycleScope.launch { app.momentmal.blocker.Strict.commitDue(this@MainActivity) }
        setThemedContent {
            run {
                val nav = rememberNavController()
                NavHost(nav, startDestination = "start") {
                    composable("start") {
                        StartScreen(
                            onStudy = { deck -> nav.navigate("study/${deck ?: MIXED}") },
                            onSettings = { nav.navigate("settings") },
                            onStats = { nav.navigate("stats") },
                            onMixed = { nav.navigate("mix") },
                            onMyCards = { nav.navigate("cards") },
                        )
                    }
                    composable("mix") {
                        app.momentmal.ui.mix.MixedHubScreen(
                            onBack = { nav.popBackStack() },
                            onStartMixed = { nav.navigate("study/$MIXED") },
                            onApps = { nav.navigate("apps") },
                            onMyCards = { nav.navigate("cards") },
                        )
                    }
                    composable("cards") {
                        app.momentmal.ui.cards.MyCardsScreen(onBack = { nav.popBackStack() }, onStudy = { deck -> nav.navigate("study/$deck") })
                    }
                    composable("study/{deck}") { entry ->
                        val deck = entry.arguments?.getString("deck")?.takeIf { it != MIXED }
                        val vm = studyViewModel(SessionMode.Direct(deck), origin = "direct", key = "study-${entry.id}")
                        StudyScreen(vm, onClose = { nav.popBackStack() })
                    }
                    composable("settings") {
                        SettingsScreen(
                            onBack = { nav.popBackStack() },
                            onApps = { nav.navigate("apps") },
                            onLimits = { nav.navigate("limits") },
                            onPause = { nav.navigate("pause") },
                            onContent = { nav.navigate("content") },
                            onBackup = { nav.navigate("backup") },
                            onQuiz = { nav.navigate("quiz") },
                            onAppearance = { nav.navigate("appearance") },
                        )
                    }
                    composable("apps") { AppsScreen(onBack = { nav.popBackStack() }) }
                    composable("limits") { LimitsScreen(onBack = { nav.popBackStack() }) }
                    composable("pause") { PauseScreen(onBack = { nav.popBackStack() }) }
                    composable("content") { ContentScreen(onBack = { nav.popBackStack() }) }
                    composable("backup") { BackupScreen(onBack = { nav.popBackStack() }) }
                    composable("quiz") { app.momentmal.ui.settings.QuizScreen(onBack = { nav.popBackStack() }) }
                    composable("appearance") { app.momentmal.ui.settings.AppearanceScreen(onBack = { nav.popBackStack() }) }
                    composable("stats") { StatsScreen(onBack = { nav.popBackStack() }) }
                }
            }
        }
    }

    private companion object {
        const val MIXED = "mix"
    }
}
