package app.momentmal.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.momentmal.R
import app.momentmal.ui.stats.StatsViewModel
import app.momentmal.ui.theme.MM

private enum class Tab(val label: Int, val icon: ImageVector) {
    HOME(R.string.nav_home, Icons.Rounded.Home),
    EXPLORE(R.string.nav_explore, Icons.Rounded.Explore),
    PROFILE(R.string.nav_profile, Icons.Rounded.Person),
}

/**
 * The app's top level: Home (the start screen), Explore (marketplace, pending) and Profile
 * (stats, own cards, settings) behind a bottom bar. The selected tab survives opening a
 * screen on top (settings, stats …) and coming back; Back on another tab returns to Home.
 */
@Composable
fun MainTabs(
    home: @Composable () -> Unit,
    onStats: () -> Unit,
    onMyCards: () -> Unit,
    onSettings: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(Tab.HOME.ordinal) }
    BackHandler(enabled = tab != Tab.HOME.ordinal) { tab = Tab.HOME.ordinal }

    Column(Modifier.fillMaxSize().background(MM.Bg)) {
        Box(Modifier.weight(1f)) {
            when (Tab.entries[tab]) {
                Tab.HOME -> home()
                Tab.EXPLORE -> ExploreScreen()
                Tab.PROFILE -> ProfileScreen(onStats, onMyCards, onSettings)
            }
        }
        NavigationBar(containerColor = MM.Surface, tonalElevation = 0.dp) {
            Tab.entries.forEach { t ->
                NavigationBarItem(
                    selected = tab == t.ordinal,
                    onClick = { tab = t.ordinal },
                    icon = { Icon(t.icon, null) },
                    label = { Text(stringResource(t.label)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MM.Sage,
                        selectedTextColor = MM.Sage,
                        indicatorColor = MM.Sage.copy(alpha = 0.16f),
                        unselectedIconColor = MM.Muted,
                        unselectedTextColor = MM.Muted,
                    ),
                )
            }
        }
    }
}

@Composable
private fun TabPage(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MM.Text)
        content()
    }
}

// ------------------------------------------------------------------ explore

/** Placeholder until the deck marketplace (backend) exists. */
@Composable
private fun ExploreScreen() = TabPage(stringResource(R.string.nav_explore)) {
    val c = MM.Accent4
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(c.copy(alpha = 0.12f))
            .border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.Explore, null, tint = c, modifier = Modifier.size(28.dp))
        Text(stringResource(R.string.explore_soon_title), style = MaterialTheme.typography.titleMedium, color = MM.Text)
        Text(stringResource(R.string.explore_soon_text), style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
    }
}

// ------------------------------------------------------------------ profile

@Composable
private fun ProfileScreen(onStats: () -> Unit, onMyCards: () -> Unit, onSettings: () -> Unit, vm: StatsViewModel = viewModel()) =
    TabPage(stringResource(R.string.nav_profile)) {
        val ui by vm.ui.collectAsStateWithLifecycle()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(MM.gradient), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Person, null, tint = MM.Bg, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(14.dp))
            Text(stringResource(R.string.profile_local), style = MaterialTheme.typography.bodyMedium, color = MM.Muted, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniTile(Modifier.weight(1f), MM.Accent3, stringResource(R.string.main_streak), if (ui.loading) "–" else "${ui.streak}",
                pluralStringResource(R.plurals.main_days, ui.streak))
            MiniTile(Modifier.weight(1f), MM.Sage, stringResource(R.string.profile_today), if (ui.loading) "–" else "${ui.answeredToday}",
                pluralStringResource(R.plurals.profile_answers, ui.answeredToday))
        }
        ProfileRow(Icons.Rounded.BarChart, MM.Accent4, stringResource(R.string.main_stats), stringResource(R.string.profile_stats_sub), onStats)
        ProfileRow(Icons.Rounded.Edit, MM.Accent3, stringResource(R.string.cards_title), stringResource(R.string.profile_cards_sub), onMyCards)
        ProfileRow(Icons.Rounded.Tune, MM.Sage, stringResource(R.string.main_settings), stringResource(R.string.profile_settings_sub), onSettings)
    }

@Composable
private fun MiniTile(modifier: Modifier, color: Color, label: String, value: String, unit: String) {
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MM.Text)
            Spacer(Modifier.width(6.dp))
            Text(unit, style = MaterialTheme.typography.bodySmall, color = MM.Muted, modifier = Modifier.padding(bottom = 5.dp))
        }
    }
}

@Composable
private fun ProfileRow(icon: ImageVector, color: Color, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MM.Text)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MM.Muted)
    }
}
