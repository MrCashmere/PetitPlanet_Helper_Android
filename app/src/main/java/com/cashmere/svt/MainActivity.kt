package com.cashmere.svt

import android.app.Application
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.*
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cashmere.svt.miyoushe.*
import com.cashmere.svt.model.*
import com.cashmere.svt.store.*
import com.cashmere.svt.ui.*
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal class ValleyViewModel(application: Application) : AndroidViewModel(application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store = ValleyStore(application)
    val historyStore = NeighborGiftHistoryStore(application)
    val accountStore = AccountStore(application)
    val http = MiyousheHttp(accountStore)
    val authRepository = AuthRepository(accountStore, http)
    val recordRepository = PlanetRecordRepository(accountStore, authRepository, http)
    val cdkRepository = CdkRepository(accountStore, authRepository, http)
    val actions = Actions(store, historyStore, scope) { message ->
        Toast.makeText(application, message, Toast.LENGTH_SHORT).show()
    }
    val cdkSession = CdkRedeemSession(
        scope = scope,
        redeemCode = cdkRepository::redeem,
        bundledCodes = codes.map { it.code }.toSet(),
        onMarkUsed = actions::markUsed
    )

    init {
        scope.launch(Dispatchers.IO) { historyStore.retryLegacyCleanup(application.preferences) }
    }

    override fun onCleared() {
        cdkSession.clear()
        scope.cancel()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val transparent = SystemBarStyle.auto(Color.TRANSPARENT,Color.TRANSPARENT)
        enableEdgeToEdge(transparent,transparent)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced=false
        GuidebookRepository.preload(applicationContext)
        val vm = ViewModelProvider(
            this,
            ViewModelProvider.AndroidViewModelFactory.getInstance(application)
        )[ValleyViewModel::class.java]
        setContent {
            LaunchedEffect(vm.accountStore) { vm.accountStore.ensureReady() }
            val persisted by vm.store.records.collectAsStateWithLifecycle(initialValue = null)
            val records = persisted ?: remember { Records() }
            val guides by GuidebookRepository.state.collectAsStateWithLifecycle()
            val accountSnapshot by vm.accountStore.snapshot.collectAsStateWithLifecycle()
            ValleyTheme(records.accent, preferencesLoaded = persisted != null) {
                ValleyApp(
                    guides, records, persisted != null, vm.historyStore, accountSnapshot,
                    vm.authRepository, vm.recordRepository, vm.cdkSession, vm.actions
                ) { GuidebookRepository.preload(applicationContext) }
            }
        }
    }
}

class Actions(
    private val store: ValleyStore,
    private val historyStore: NeighborGiftHistoryStore,
    private val scope: CoroutineScope,
    private val reportFailure: (String) -> Unit
) {
    // 仅记录本次运行中已收到成功或已使用回执的内置码。即使本地标记失败，也不能自动再次填入。
    private val redeemed = mutableSetOf<String>()
    fun usedForExport(used: Set<String>?): Set<String>? = used?.plus(redeemed)

    private fun save(
        message: String = "保存失败，请重试",
        complete: (Boolean) -> Unit = {},
        write: suspend () -> Unit
    ) {
        scope.launch {
            val saved = try {
                write()
                true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                reportFailure(message)
                false
            }
            complete(saved)
        }
    }

    fun accent(complete: (Boolean) -> Unit = {}, update: (Accent) -> Accent) {
        save(complete = complete) { store.setAccent(update) }
    }

    fun mark(code: PlanetCode, marked: Boolean) {
        save {
            store.setCodeUsed(code.code, marked)
            if (!marked) redeemed.remove(code.code)
        }
    }

    fun markUsed(code: String) {
        redeemed.add(code)
        save("已用标记保存失败，请手动标记") { store.setCodeUsed(code, true) }
    }

    fun mark(person: PlanetNeighbor, item: String, marked: Boolean) {
        save { store.setGiftMarked(person, item, marked) }
    }

    fun thickness(value: Thickness) {
        save { store.thickness(value) }
    }
    suspend fun addGift(neighborId: String, sentOn: String, giftName: String, ref: GiftCatalogRef?): NeighborGiftRecord =
        historyStore.create(neighborId, sentOn, giftName, ref)
    suspend fun editGift(id: String, sentOn: String, giftName: String, ref: GiftCatalogRef?): NeighborGiftRecord =
        historyStore.update(id, sentOn, giftName, ref)
    suspend fun deleteGift(id: String): NeighborGiftRecord = historyStore.delete(id)
    suspend fun restoreGift(snapshot: NeighborGiftRecord): NeighborGiftRecord = historyStore.restore(snapshot)
}

private data class Destination(val tab: Int = 0, val subpage: Page? = null, val lookup: String = "",
                               val appliance: String = ALL, val visit: Long = 0) : java.io.Serializable {
    val page get() = subpage ?: listOf(Page.HOME, Page.CODES, Page.ME)[tab]
    val stateKey get() = if (subpage == null) "tab-$tab" else "sub-$visit"
}

private fun <T> screenExit() = tween<T>(150, easing = CubicBezierEasing(0.3f, 0f, 1f, 1f))

@Composable
private fun ValleyApp(
    guides: GuidebookState,
    records: Records,
    recordsLoaded: Boolean,
    historyStore: NeighborGiftHistoryStore,
    accountSnapshot: AccountSnapshot,
    authRepository: AuthRepository,
    recordRepository: PlanetRecordRepository,
    cdkSession: CdkRedeemSession,
    actions: Actions,
    retry: () -> Unit
) {
    var destination by rememberSaveable { mutableStateOf(Destination()) }
    var visit by rememberSaveable { mutableLongStateOf(0L) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val holder = rememberSaveableStateHolder()
    val neighborsUiState = rememberSaveable(saver = NeighborsUiStateSaver) { NeighborsUiState() }
    val open: (Page, String, String) -> Unit = { page, lookup, appliance ->
        visit++
        destination = Destination(destination.tab, page, lookup, appliance, visit)
        searching = false
    }
    val back: () -> Unit = {
        holder.removeState(destination.stateKey)
        destination = Destination(destination.tab)
    }
    LaunchedEffect(destination.page) {
        if (destination.page != Page.CODES) {
            cdkSession.onPaneDisposed(changingConfigurations = false)
        }
    }
    BackHandler(destination.subpage != null && !searching, onBack = back)
    val homeStates = listOf(rememberLazyListState(), rememberLazyListState(), rememberLazyListState())
    val background = palette.pageBackground.c
    val homeSource = rememberLayerBackdrop { drawRect(background); drawContent() }
    var dockVisible by remember(destination) { mutableStateOf(true) }
    fun homeChrome(d: Destination) = Chrome(d.page, homeStates[d.tab], homeTab = d.tab,
        selectTab = { destination = Destination(it) }, globalSearch = { searching = true }, captureBackdrop = d == destination)
    Box(Modifier.fillMaxSize().background(background)) {
        val transition = updateTransition(destination, label = "navigation")
        transition.AnimatedContent(Modifier.fillMaxSize(), contentKey = { it.stateKey },
            transitionSpec = {
                val motion = M3EMotion
                when {
                    initialState.subpage == null && targetState.subpage == null -> {
                        val dir = if (targetState.tab > initialState.tab) 1 else -1
                        (slideInHorizontally(motion.defaultSpatial()) { it / 10 * dir } +
                            fadeIn(motion.defaultEffects()) + scaleIn(motion.defaultSpatial(), .985f)) togetherWith
                            (slideOutHorizontally(screenExit()) { -it / 12 * dir } + fadeOut(screenExit()))
                    }
                    targetState.subpage != null ->
                        (scaleIn(motion.defaultSpatial(), .93f) + slideInVertically(motion.defaultSpatial()) { it / 16 } +
                            fadeIn(motion.defaultEffects())) togetherWith
                            (scaleOut(screenExit(), 1.04f) + fadeOut(screenExit()))
                    else ->
                        (scaleIn(motion.defaultSpatial(), 1.03f) + fadeIn(motion.defaultEffects())) togetherWith
                            (scaleOut(screenExit(), .93f) + slideOutVertically(screenExit()) { it / 18 } +
                                fadeOut(screenExit()))
                }.apply { targetContentZIndex = 1f }
            }) { screen ->
            CompositionLocalProvider(
                LocalHomeBackdrop provides homeSource,
                LocalCanvasActive provides (!searching && screen == destination && !transition.isRunning && transition.currentState == transition.targetState),
                LocalDockVisibility provides { if (screen == destination) dockVisible = it }) {
                holder.SaveableStateProvider(screen.stateKey) {
                    val chrome = if (screen.subpage == null) homeChrome(screen) else Chrome(screen.page, rememberLazyListState(), back)
                    when (screen.page) {
                        Page.HOME -> Dashboard(chrome, guides.book, guides.ready, records, accountSnapshot, open)
                        Page.ME -> ThemeSettingsPane(
                            chrome, records.accent, accountSnapshot, actions,
                            openLogin = { open(Page.LOGIN, "", ALL) },
                            openRecord = { open(Page.RECORD, "", ALL) },
                            about = { open(Page.ABOUT, "", ALL) }
                        )
                        Page.ABOUT -> AboutScreen(chrome, guides.book, guides.ready, records)
                        Page.CODES -> PlanetCodesPane(
                            chrome, records.used.takeIf { recordsLoaded }, screen.lookup, actions,
                            accountSnapshot, authRepository, cdkSession
                        ) { open(Page.LOGIN, "", ALL) }
                        Page.FLOWERS -> FlowersScreen(chrome, screen.lookup)
                        Page.NEIGHBORS -> {
                            val history by historyStore.state.collectAsStateWithLifecycle(initialValue = GiftHistoryState.Loading)
                            NeighborsScreen(chrome, screen.lookup, records.takeIf { recordsLoaded }, guides, history, actions, neighborsUiState)
                        }
                        Page.CATALOG, Page.RECIPES -> GuideScreen(chrome, guides, screen.appliance, screen.lookup, records.thickness, actions, retry)
                        Page.LOGIN -> LoginScreen(chrome, accountSnapshot, authRepository) { open(Page.RECORD, "", ALL) }
                        Page.RECORD -> RecordScreen(chrome, accountSnapshot, authRepository, recordRepository) { open(Page.LOGIN, "", ALL) }
                    }
                }
            }
        }
        if (destination.subpage == null && !searching && dockVisible) PrimaryNavigation(homeSource, homeChrome(destination))
        SearchContainer(searching) {
            SearchOverlay("搜索谷地", "搜索谷地", debounce = true, domains = listOf(ALL, "菜谱", "图鉴", "花卉", "友邻", "兑换码"),
                close = { searching = false }, results = { query, domain -> globalHits(guides.book, query, domain) },
                pick = { open(it.page, it.key, ALL) })
        }
    }
}
