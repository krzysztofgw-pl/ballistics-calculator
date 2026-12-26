package pl.ballistics.app.ui

import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import pl.ballistics.app.MainViewModel
import pl.ballistics.app.R
import pl.ballistics.app.reticle.Reticles
import pl.ballistics.app.data.Stealth
import pl.ballistics.app.data.SyncState
import pl.ballistics.app.data.AmmoProfile
import pl.ballistics.app.data.WeaponProfile

private data class MainTab(@StringRes val title: Int, val icon: @Composable () -> ImageVector)

private val tabs = listOf(
    MainTab(R.string.tab_rifle) { ImageVector.vectorResource(R.drawable.ic_tab_rifle) },
    MainTab(R.string.tab_conditions) { ImageVector.vectorResource(R.drawable.ic_forecast) },
    MainTab(R.string.tab_target) { ImageVector.vectorResource(R.drawable.ic_tab_target) },
    MainTab(R.string.tab_table) { Icons.AutoMirrored.Filled.List },
)

/** What is open on top of the tabs. */
private sealed interface Editor {
    data class Weapon(val profile: WeaponProfile) : Editor
    data class Ammo(val profile: AmmoProfile) : Editor
    data object Settings : Editor
    data object Help : Editor
    data object Profiles : Editor
    data object Map : Editor
    /** [propose]: open Add region on it; [back]: where Back goes (the map or Settings). */
    data class OfflineMaps(val propose: String?, val back: Editor?) : Editor
}

// Conditions and Target sit side by side, the two most switched between; DOPE comes last.
private const val RIFLE_TAB = 0
private const val CONDITIONS_TAB = 1
private const val TARGET_TAB = 2
private const val DOPE_TAB = 3

/** A tab's icon; while the suppressor is on, the Rifle tab's rifle carries it on the muzzle. */
@Composable
private fun TabIcon(t: MainTab, index: Int, suppressorOn: Boolean) {
    if (index == RIFLE_TAB && suppressorOn) {
        Icon(ImageVector.vectorResource(R.drawable.ic_tab_rifle_suppressed), stringResource(R.string.label_suppressor_on))
    } else {
        Icon(t.icon(), contentDescription = null)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: MainViewModel = viewModel()) {
    val data by vm.data.collectAsStateWithLifecycle()
    val result by vm.result.collectAsStateWithLifecycle()
    val sync by vm.syncState.collectAsStateWithLifecycle()
    var editor by remember { mutableStateOf<Editor?>(null) }
    val context = LocalContext.current
    // The app opens on the tab used last (DOPE the first time); each change is remembered on this phone.
    // A swipe sideways moves between the tabs; the pager is where the open tab is kept.
    val pager = rememberPagerState(initialPage = vm.local.lastTab.takeIf { it in tabs.indices } ?: DOPE_TAB) { tabs.size }
    val tab = pager.currentPage
    val scope = rememberCoroutineScope()
    val openTab: (Int) -> Unit = { index -> scope.launch { pager.animateScrollToPage(index) } }
    LaunchedEffect(pager.settledPage) { vm.local.lastTab = pager.settledPage }
    val refresh by vm.refresh.collectAsStateWithLifecycle()
    val withPermission = rememberWithLocationPermission()
    // The launcher's Cold shot shortcut: straight to the Target tab, refreshing the conditions.
    val coldShot by vm.coldShot.collectAsStateWithLifecycle()
    LaunchedEffect(coldShot) {
        if (coldShot) {
            vm.coldShot.value = false
            editor = null
            pager.scrollToPage(TARGET_TAB)
            withPermission(vm::refreshConditions)
        }
    }
    // Refresh on start (Settings → Data sources) only when the last one is older than allowed, and without
    // asking for location: the Refresh button asks.
    LaunchedEffect(Unit) {
        if (!vm.startRefreshChecked) {
            vm.startRefreshChecked = true
            if (data.ui.refreshOnStart && vm.refreshIsStale() && DeviceSensors.hasLocationPermission(context)) vm.refreshConditions()
        }
    }
    // The DOPE tab's header details; tapping the tab while it is open folds or unfolds them.
    var dopeDetails by rememberSaveable { mutableStateOf(false) }
    // A rifle or load opened from the profile list goes back to the list when closed.
    var fromProfiles by remember { mutableStateOf(false) }
    val closeEditor = { editor = if (fromProfiles) Editor.Profiles else null }
    // The profile list goes back to where it was opened: Settings or the Rifle tab.
    var profilesReturn by remember { mutableStateOf<Editor?>(null) }
    val saved = rememberSaveableStateHolder()
    val updater = rememberAppUpdater()
    // Keyed on the setting, so it still runs when the saved settings load after the first frame.
    LaunchedEffect(data.ui.checkUpdateOnStart) { if (data.ui.checkUpdateOnStart) updater.checkOnStart() }
    AppUpdateDialogs(updater)
    AutoReviewPrompt()
    // A chronograph file can arrive from another app's Share while any screen is open.
    val chronograph by vm.chronograph.collectAsStateWithLifecycle()
    chronograph?.let { state ->
        ChronographDialog(state, data, vm::applyChronograph, vm::closeChronograph)
    }
    var typing by remember { mutableStateOf(false) }
    val stealth by Stealth.state.collectAsStateWithLifecycle()
    val stealthDialog by vm.stealthDialog.collectAsStateWithLifecycle()
    if (stealthDialog) StealthDialog { vm.stealthDialog.value = false }
    if (typing) {
        ManualVelocityDialog(onDone = { typing = false; vm.openTypedSeries(it) }, onDismiss = { typing = false })
    }

    when (val e = editor) {
        is Editor.Weapon -> {
            BackHandler { closeEditor() }
            CompositionLocalProvider(LocalReplaceOnFocus provides false) {
                WeaponEditor(
                    initial = e.profile,
                    ammo = data.ammo,
                    isNew = data.weapons.none { it.id == e.profile.id },
                    onSave = { vm.saveWeapon(it); closeEditor() },
                    onDelete = { vm.deleteWeapon(e.profile.id); closeEditor() },
                    onClose = { closeEditor() },
                )
            }
            return
        }
        is Editor.Ammo -> {
            BackHandler { closeEditor() }
            CompositionLocalProvider(LocalReplaceOnFocus provides false) {
                AmmoEditor(
                    initial = e.profile,
                    weapons = data.weapons,
                    isNew = data.ammo.none { it.id == e.profile.id },
                    onSave = { vm.saveAmmo(it); closeEditor() },
                    onDelete = { vm.deleteAmmo(e.profile.id); closeEditor() },
                    onClose = { closeEditor() },
                    signedIn = sync is SyncState.SignedIn,
                    onSuggest = vm::suggestBullet,
                )
            }
            return
        }
        Editor.Profiles -> {
            BackHandler { fromProfiles = false; editor = profilesReturn }
            ProfilesListScreen(
                data = data,
                onSelectWeapon = vm::selectWeapon,
                onEditWeapon = { fromProfiles = true; editor = Editor.Weapon(it) },
                onEditAmmo = { fromProfiles = true; editor = Editor.Ammo(it) },
                onClose = { fromProfiles = false; editor = profilesReturn },
            )
            return
        }
        Editor.Map -> {
            BackHandler { editor = null }
            MapTargetScreen(
                data.ui, vm::updateUi, vm::updateConditions, vm::addTarget,
                onOpenOffline = { editor = Editor.OfflineMaps(it, Editor.Map) },
                onClose = { editor = null },
            )
            return
        }
        is Editor.OfflineMaps -> {
            BackHandler { editor = e.back }
            OfflineMapsScreen(propose = e.propose, onClose = { editor = e.back })
            return
        }
        Editor.Help -> {
            BackHandler { editor = null }
            HelpScreen(onClose = { editor = null })
            return
        }
        Editor.Settings -> {
            BackHandler { editor = null }
            SettingsScreen(
                ui = data.ui,
                onUi = vm::updateUi,
                pressureIsQnh = data.conditions.pressureIsQnh,
                onPressureIsQnh = { v -> vm.updateConditions { it.copy(pressureIsQnh = v) } },
                conditions = data.conditions,
                onConditions = vm::updateConditions,
                usedReticles = data.weapons.map { Reticles.designKey(Reticles.byId(it.reticleId)) }.toSet(),
                sync = sync,
                onSignIn = vm::signIn,
                onSignOut = vm::signOut,
                onDeleteAccount = vm::deleteAccount,
                onExport = vm::exportData,
                onImport = vm::importData,
                onCheckUpdate = { updater.check(asked = true) },
                stealthOn = stealth.on,
                onOpenStealth = { vm.stealthDialog.value = true },
                onOpenProfiles = { fromProfiles = true; profilesReturn = Editor.Settings; editor = Editor.Profiles },
                onOpenOfflineMaps = { editor = Editor.OfflineMaps(null, Editor.Settings) },
                onClose = { editor = null },
            )
            return
        }
        null -> Unit
    }

    val view = LocalView.current
    DisposableEffect(data.ui.keepScreenOn) {
        view.keepScreenOn = data.ui.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    // While a target chip at the bottom is renamed, the bars ride up on the keyboard so the chip stays in view.
    var renamingTarget by remember { mutableStateOf(false) }
    val targetTabs: @Composable () -> Unit = {
        TargetTabs(
            targets = data.targets,
            activeId = data.activeTargetId,
            onSelect = vm::selectTarget,
            onAdd = vm::addTarget,
            onRename = vm::renameTarget,
            onDelete = vm::deleteTarget,
            actionsAbove = !data.ui.subTabsAtTop,
            onRenaming = { renamingTarget = it },
        )
    }

    val suppressorOn = data.activeWeapon?.let { it.suppressor && it.suppressorMounted } == true
    Scaffold(
        modifier = Modifier.lockDialsOnOutsideTap(),
        // Edge-to-edge: keep content clear of system bars and display cutouts (also in landscape).
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            // No title bar: the tabs name the screen, and help and settings sit on the Rifle tab.
            Column(Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))) {
                Spacer(Modifier.windowInsetsTopHeight(WindowInsets.systemBars.union(WindowInsets.displayCutout)))
                if (stealth.on && stealth.showBar) StealthBar { vm.stealthDialog.value = true }
                if (data.ui.tabsAtTop) {
                    TabRow(selectedTabIndex = tab) {
                        tabs.forEachIndexed { index, t ->
                            Tab(
                                selected = tab == index,
                                onClick = { if (tab == index && index == DOPE_TAB) dopeDetails = !dopeDetails else openTab(index) },
                                text = { Text(stringResource(t.title)) },
                                icon = { TabIcon(t, index, suppressorOn) },
                            )
                        }
                    }
                }
                if (tab == TARGET_TAB && data.ui.subTabsAtTop) targetTabs()
            }
        },
        bottomBar = {
            Column(
                Modifier
                    .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))
                    .then(if (renamingTarget && !data.ui.subTabsAtTop) Modifier.windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars)) else Modifier),
            ) {
                // Sub-tabs sit right above the main tabs, within reach of the thumb.
                if (tab == TARGET_TAB && !data.ui.subTabsAtTop) targetTabs()
                if (!data.ui.tabsAtTop) {
                    ShortNavigationBar {
                        tabs.forEachIndexed { index, t ->
                            ShortNavigationBarItem(
                                selected = tab == index,
                                onClick = { if (tab == index && index == DOPE_TAB) dopeDetails = !dopeDetails else openTab(index) },
                                icon = { TabIcon(t, index, suppressorOn) },
                                label = { Text(stringResource(t.title)) },
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.systemBars.union(WindowInsets.displayCutout)))
                }
            }
        },
    ) { padding ->
        // Each tab keeps its scroll position while another one is open. Only the main tabs swipe: the targets
        // above the Target tab change by tapping their chips, and anything that drags (dials, turrets, sliders,
        // charts) keeps its own gesture.
        HorizontalPager(
            state = pager,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            key = { it },
        ) { page ->
        // The keyboard shrinks the tab to the space above it (less the tab bar it covers), so a focused
        // field scrolls into view instead of staying under the keyboard.
        val modifier = Modifier.fillMaxSize().imePadding()
        saved.SaveableStateProvider(page) {
        // The keyboard's Next stays on this tab: past the last field it closes the keyboard (see nextFieldActions)
        // instead of jumping to a field on the next tab, which would swipe the pager there.
        Box(
            Modifier
                .focusProperties {
                    onExit = {
                        if (requestedFocusDirection == FocusDirection.Next || requestedFocusDirection == FocusDirection.Previous) {
                            cancelFocusChange()
                        }
                    }
                }
                .focusGroup(),
        ) {
        when (page) {
            RIFLE_TAB -> RifleScreen(
                data = data,
                onSelectWeapon = vm::selectWeapon,
                onUpdateWeapon = vm::updateActiveWeapon,
                onEditWeapon = { fromProfiles = false; editor = Editor.Weapon(it) },
                onEditAmmo = { fromProfiles = false; editor = Editor.Ammo(it) },
                onOpenProfiles = { fromProfiles = true; profilesReturn = null; editor = Editor.Profiles },
                onOpenHelp = { editor = Editor.Help },
                onOpenSettings = { editor = Editor.Settings },
                stealthOn = stealth.on,
                onOpenStealth = { vm.stealthDialog.value = true },
                onOpenChronograph = vm::openChronograph,
                onTypeVelocities = { typing = true },
                modifier = modifier,
            )
            CONDITIONS_TAB -> ConditionsScreen(data.conditions, data.ui, vm::updateConditions, vm::updateUi, refresh, vm::refreshConditions, vm::undoRefresh, { editor = Editor.Map }, modifier)
            TARGET_TAB -> TargetScreen(
                result, data.conditions, data.ui, vm::updateConditions, vm::saveAmmo, vm::addAmmoCopy,
                refresh, vm::refreshConditions, vm::undoRefresh, vm.highlightedRefresh, { vm.highlightedRefresh = it }, modifier,
                sightTrial = data.activeWeapon?.id?.let { vm.sightTrials[it] },
                onTrySight = vm::trySight,
            )
            else -> TableScreen(result, data.conditions, vm::updateConditions, modifier, dopeDetails) { dopeDetails = !dopeDetails }
        }
        }
        }
        }
    }
}
