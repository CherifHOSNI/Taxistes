package tn.taxistes.android.ui

import android.net.Uri
import tn.taxistes.android.ui.theme.taxiButton
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalTaxi
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import tn.taxistes.android.R
import tn.taxistes.android.ui.about.AboutScreen
import tn.taxistes.android.ui.help.EmergencyScreen
import tn.taxistes.android.ui.help.RightsScreen
import tn.taxistes.android.ui.stats.StatsScreen
import tn.taxistes.android.ui.account.AccountScreen
import tn.taxistes.android.ui.account.languageName
import tn.taxistes.android.ui.card.ReportCardSheet
import tn.taxistes.android.ui.taxi.ReportFilter
import tn.taxistes.android.ui.taxi.TaxiReportsScreen
import tn.taxistes.android.ui.taxi.title
import tn.taxistes.android.ui.home.HomeScreen
import tn.taxistes.android.ui.map.MapScreen
import tn.taxistes.android.ui.report.ReportScreen
import tn.taxistes.android.ui.taxi.TaxiScreen
import tn.taxistes.android.ui.theme.TaxistesTheme
import java.util.UUID

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TaxistesTheme {
                var chosen by remember { mutableStateOf(AppLanguage.chosen()) }
                if (chosen) App() else LanguageChooser { tag -> AppLanguage.set(tag); chosen = true }
            }
        }
    }
}

private enum class Tab(val route: String, val label: Int, val icon: ImageVector) {
    HOME("home", R.string.nav_home, Icons.Default.Home),
    MAP("map", R.string.nav_map, Icons.Default.Map),
    REPORT("report", R.string.nav_report, Icons.Default.AddCircle),
    TAXI("taxi", R.string.nav_taxi, Icons.Default.LocalTaxi),
    ACCOUNT("account", R.string.nav_account, Icons.Default.AccountCircle),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun App() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    var openReport by remember { mutableStateOf<UUID?>(null) }
    fun go(route: String) = nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    // the keyboard needs the room more than the tabs do (area search, plate input)
    val keyboardOpen = WindowInsets.isImeVisible
    Scaffold(
        bottomBar = {
            if (!keyboardOpen) NavigationBar {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = entry?.destination?.route?.substringBefore('?') == tab.route,
                        // a screen opened on top of this tab (stats, emergency, rights) closes back to it
                        onClick = { if (!nav.popBackStack(tab.route, inclusive = false)) go(tab.route) },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(stringResource(tab.label)) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = Tab.HOME.route, modifier = Modifier.padding(padding)) {
            composable(Tab.HOME.route) {
                HomeScreen(
                    onReportProblem = { go(Tab.REPORT.route) },
                    onPraise = { go("${Tab.REPORT.route}?kind=positive") },
                    onEmergency = { nav.navigate("emergency") },
                    onRights = { nav.navigate("rights") },
                    onStats = { nav.navigate("stats") },
                )
            }
            composable(Tab.MAP.route) {
                MapScreen(onSearch = { go(Tab.TAXI.route) }, onReport = { go(Tab.REPORT.route) }, onOpenReport = { openReport = it },
                    onStats = { area -> nav.navigate("stats?area=$area") })
            }
            composable(
                "${Tab.REPORT.route}?kind={kind}&plate={plate}&number={number}&vehicle={vehicle}",
                arguments = listOf("kind", "plate", "number", "vehicle").map { name ->
                    navArgument(name) { type = NavType.StringType; nullable = true; defaultValue = null }
                },
            ) { e ->
                ReportScreen(
                    startPositive = e.arguments?.getString("kind") == "positive",
                    plate = e.arguments?.getString("plate"),
                    taxiNumber = e.arguments?.getString("number"),
                    vehicle = e.arguments?.getString("vehicle"),
                    onDoneToMap = { go(Tab.MAP.route) },
                    onDoneToHome = { go(Tab.HOME.route) },
                    onEmergency = { nav.navigate("emergency") },
                    onRights = { nav.navigate("rights") },
                )
            }
            composable(Tab.TAXI.route) {
                TaxiScreen(
                    onOpenList = { taxi, filter ->
                        nav.navigate("taxi/${taxi.id}/reports?polarity=${filter.name}&title=${Uri.encode(taxi.title())}")
                    },
                    // a fresh form for this taxi, not the draft kept under the report tab
                    onReport = { taxi, positive ->
                        val who = taxi.plate?.let { "plate=${Uri.encode(it)}" } ?: "number=${Uri.encode(taxi.taxiNumber.orEmpty())}"
                        val vehicle = taxi.vehicleKind?.value ?: "TAXI"
                        nav.navigate("${Tab.REPORT.route}?kind=${if (positive) "positive" else "negative"}&$who&vehicle=$vehicle")
                    },
                )
            }
            composable(
                "taxi/{id}/reports?polarity={polarity}&title={title}",
                arguments = listOf(
                    navArgument("id") { type = NavType.StringType },
                    navArgument("polarity") { type = NavType.StringType; defaultValue = ReportFilter.ALL.name },
                    navArgument("title") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { e ->
                TaxiReportsScreen(
                    taxiId = UUID.fromString(e.arguments?.getString("id")),
                    title = e.arguments?.getString("title").orEmpty(),
                    initial = ReportFilter.valueOf(e.arguments?.getString("polarity") ?: ReportFilter.ALL.name),
                    onBack = { nav.popBackStack() },
                    onOpenReport = { openReport = it },
                )
            }
            composable(Tab.ACCOUNT.route) { AccountScreen(onAbout = { nav.navigate("about") }, onRights = { nav.navigate("rights") }) }
            composable("about") { AboutScreen(onBack = { nav.popBackStack() }) }
            composable(
                "stats?area={area}",
                arguments = listOf(navArgument("area") { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) { e ->
                StatsScreen(initialArea = e.arguments?.getString("area"), onBack = { nav.popBackStack() })
            }
            composable("emergency") {
                EmergencyScreen(onBack = { nav.popBackStack() }, onRights = { nav.navigate("rights") }, onReport = { go(Tab.REPORT.route) })
            }
            composable("rights") {
                RightsScreen(onBack = { nav.popBackStack() }, onEmergency = { nav.navigate("emergency") { launchSingleTop = true } })
            }
        }
    }
    openReport?.let { id ->
        ReportCardSheet(id, onDismiss = { openReport = null }, onStats = { area -> openReport = null; nav.navigate("stats?area=$area") },
            onAccount = { openReport = null; go(Tab.ACCOUNT.route) })
    }
}

@Composable
private fun LanguageChooser(onChoose: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall)
        Text(stringResource(R.string.lang_title), style = MaterialTheme.typography.titleLarge)
        AppLanguage.ALL.forEach { tag ->
            Button(colors = taxiButton(), onClick = { onChoose(tag) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(languageName(tag))) }
        }
        Text(stringResource(R.string.lang_lead), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
