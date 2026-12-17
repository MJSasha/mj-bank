package dev.mjbank

import android.Manifest
import android.animation.ValueAnimator
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.mjbase.ui.MjBottomNavigation
import dev.mjbase.ui.MjDefaults
import dev.mjbase.ui.MjDestination
import dev.mjbase.ui.mjColdStartupWindow
import dev.mjbase.ui.mjDestinationSwipe
import dev.mjbase.ui.rememberMjNavigationMotion
import dev.mjbase.ui.updates.MjBackgroundUpdateJob
import dev.mjbase.ui.updates.MjUpdateHost
import dev.mjbase.ui.updates.MjUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private lateinit var portfolio: Portfolio
    private val updateModel by viewModels<BankUpdateModel>()
    private var requestedRoute by mutableStateOf<String?>(null)
    private var sharedStatement by mutableStateOf<Uri?>(null)
    private var notificationsAllowed by mutableStateOf(true)
    private var today by mutableStateOf(LocalDate.now())
    private val requestNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshReminders()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        portfolio = Portfolio(this)
        ReminderDelivery.createChannel(this)
        if (savedInstanceState == null) {
            handleRoute(intent)
        } else if (FreedomInbox(this).enabled) {
            sharedStatement = savedInstanceState.getString("sharedStatement")?.let(Uri::parse)
            if (sharedStatement != null) requestedRoute = "freedom"
        }
        val splash = mjColdStartupWindow(savedInstanceState != null)
        setContent {
            var startupVisible by remember { mutableStateOf(splash != null) }
            var startupBackdrop by remember { mutableStateOf(splash != null) }
            val dark = isBankDark(portfolio.theme)
            val useDarkSystemIcons = !dark && !startupBackdrop
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = useDarkSystemIcons
                    isAppearanceLightNavigationBars = useDarkSystemIcons
                }
            }
            LaunchedEffect(Unit) {
                while (true) { delay(30_000); today = LocalDate.now() }
            }
            BankTheme(portfolio.theme) {
                Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
                    Box(Modifier.fillMaxSize()) {
                        BankApp(portfolio, updateModel.updates, startupVisible, today, requestedRoute, { requestedRoute = null },
                            notificationsAllowed, ::askNotificationPermission, ::openNotificationSettings,
                            sharedStatement, { if (sharedStatement == it) sharedStatement = null })
                        if (splash != null && startupVisible) {
                            BankStartupBanner(
                                windowReady = splash.value,
                                onFinished = { startupVisible = false },
                                onDarkBackdropChanged = { startupBackdrop = it },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshReminders()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleRoute(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("sharedStatement", sharedStatement?.toString())
        super.onSaveInstanceState(outState)
    }

    private fun handleRoute(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND) {
            sharedStatement = if (intent.type == "application/pdf" && FreedomInbox(this).enabled) {
                (IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri)?.takeIf { it.scheme == "content" }
            } else null
        }
        requestedRoute = when (intent.action) {
            ReminderDelivery.OPEN_DEPOSIT -> intent.data?.takeIf { it.scheme == "mjbank" && it.host == "deposit" }
                ?.lastPathSegment?.let { "detail/$it" }
            MjBackgroundUpdateJob.OPEN_UPDATES, "dev.mjbank.action.OPEN_UPDATES" -> "updates"
            Intent.ACTION_SEND -> sharedStatement?.let { "freedom" }
            else -> null
        }
    }

    private fun refreshReminders() {
        today = LocalDate.now()
        notificationsAllowed = ReminderDelivery.enabled(this)
        ReminderDelivery.schedule(this, portfolio)
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED && !portfolio.prefs.getBoolean("permissionAsked", false)) {
            portfolio.prefs.edit().putBoolean("permissionAsked", true).apply()
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun openNotificationSettings() {
        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }
}

class BankUpdateModel(application: android.app.Application) : AndroidViewModel(application) {
    val updates = MjUpdateManager(application, viewModelScope)
}

private val stringListSaver = listSaver<List<String>, String>(
    save = { it },
    restore = { routes -> routes.filterNot { it == "compare" || it.startsWith("offer/") || it.startsWith("date/") } },
)

private fun isReminderRouteFor(detail: String?, reminder: String?): Boolean =
    detail?.startsWith("detail/") == true && reminder == "reminder/${detail.substringAfter('/')}"

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun BankApp(portfolio: Portfolio, updates: MjUpdateManager, startupVisible: Boolean, today: LocalDate, request: String?, onRequestHandled: () -> Unit,
    allowed: Boolean, askNotifications: () -> Unit, openNotificationSettings: () -> Unit,
    sharedStatement: Uri?, onStatementHandled: (Uri) -> Unit) {
    var savedPage by rememberSaveable { mutableStateOf("home") }
    val page = savedPage.takeIf { restored -> destinations.any { it.id == restored } } ?: "home"
    var stack by rememberSaveable(stateSaver = stringListSaver) { mutableStateOf(emptyList()) }
    val route = stack.lastOrNull()
    var carouselDetailRoute by rememberSaveable { mutableStateOf<String?>(null) }
    var closing by rememberSaveable { mutableStateOf(false) }
    val holder = rememberSaveableStateHolder()
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val freedom = remember(context) { FreedomInbox(context) }
    var freedomEnabled by remember(freedom) { mutableStateOf(freedom.enabled) }
    val freedomDraft = remember(freedomEnabled) { FreedomReviewDraft() }
    LaunchedEffect(freedom, today) {
        withContext(Dispatchers.IO) { freedom.pruneHistory(today) }
    }
    fun push(to: String, fromCarousel: Boolean = false) {
        keyboard?.hide()
        if (route != to) {
            if (to.startsWith("detail/")) carouselDetailRoute = to.takeIf { fromCarousel }
            stack = stack + to
        }
    }
    fun addDeposit() = push("new/${java.util.UUID.randomUUID()}")
    fun back() {
        keyboard?.hide()
        route?.let(holder::removeState)
        stack = stack.dropLast(1)
    }
    fun selectPage(to: String) {
        keyboard?.hide()
        stack.forEach(holder::removeState)
        stack = emptyList()
        carouselDetailRoute = null
        savedPage = to
    }
    LaunchedEffect(request) {
        if (request != null) {
            if (request == "freedom" && freedomEnabled) {
                if (page != "zenmoney" || route != null) selectPage("zenmoney")
            } else if (request == "updates") {
                if (page != "settings" || route != request) {
                    selectPage("settings")
                    stack = listOf(request)
                }
            } else if (portfolio.deposits.any { it.id == request.substringAfter('/') }) {
                selectPage("home")
                push(request)
            }
            onRequestHandled()
        }
    }
    BackHandler(route != null || page != "home") {
        if (route != null) back() else selectPage("home")
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()) {
        val wide = maxWidth >= MjDefaults.compactWidth
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val swipeEnabled = !wide && route == null && !imeVisible
        val motion = rememberMjNavigationMotion(page, swipeEnabled, ::selectPage)
        val gesture = if (swipeEnabled) {
            Modifier.mjDestinationSwipe(destinations.map { it.id }, page, LocalLayoutDirection.current,
                WindowInsets.systemGestures, motion.onSwipe)
        } else Modifier
        val wideDetail = wide && route?.startsWith("detail/") == true && page == "home"

        @Composable fun Root(maturityCardModifier: @Composable (Deposit) -> Modifier = { Modifier }) {
            holder.SaveableStateProvider(page) {
                when (page) {
                    "home" -> PortfolioScreen(
                        portfolio, today, ::addDeposit,
                        open = { push("detail/${it.id}") },
                        openMaturity = { push("detail/${it.id}", fromCarousel = true) },
                        archive = { push("archive") },
                        maturityCardModifier = maturityCardModifier,
                    )
                    "zenmoney" -> if (freedomEnabled) {
                        FreedomScreen(sharedStatement, onStatementHandled, freedomDraft, { push("freedom") })
                    } else {
                        ZenmoneyDisabledScreen { push("freedom") }
                    }
                    "settings" -> SettingsScreen(
                        portfolio.theme, { push("theme") }, allowed, openNotificationSettings, updates,
                        { push("defaults") }, { push("updates") }, { push("archive") }, freedomEnabled,
                        zenmoney = { push("freedom") },
                        storage = { push("storage") },
                    )
                }
            }
        }
        @Composable fun Details(current: String, summaryModifier: Modifier = Modifier) {
            holder.SaveableStateProvider(current) {
                val destination = current.substringBefore('/')
                val deposit = portfolio.deposits.find { it.id == current.substringAfter('/') }
                when (destination) {
                    "new", "edit", "renew" -> DepositEditor(deposit.takeUnless { destination == "new" }, destination == "renew", portfolio, today, ::back) {
                        val saved = if (destination == "new") portfolio.create(it) else it.also(portfolio::save)
                        holder.removeState(current)
                        stack = if (destination == "new") listOf("detail/${saved.id}") else stack.dropLast(1)
                        if (saved.reminders.enabled && saved.reminders.days.isNotEmpty()) askNotifications()
                    }
                    "detail" -> if (deposit != null) {
                        DepositDetail(deposit, today, ::back, { push("edit/${deposit.id}") }, { push("reminder/${deposit.id}") },
                            { closing = true }, { push("renew/${deposit.id}") }, summaryModifier)
                        if (closing) CloseDialog(deposit, today, { closing = false }) {
                            closing = false
                            portfolio.save(deposit.copy(closed = it))
                            stack.forEach(holder::removeState)
                            stack = listOf("archive")
                            savedPage = "home"
                            carouselDetailRoute = null
                        }
                    }
                    "reminder" -> if (deposit != null) ReminderEditor(stringResource(R.string.deposit), "${deposit.bank.name} · ${deposit.name}",
                        deposit.reminders, deposit, ::back, allowed, openNotificationSettings) { value ->
                        portfolio.save(deposit.copy(reminders = value, scheduleSince = java.time.Instant.now()))
                        if (value.enabled && value.days.isNotEmpty()) askNotifications()
                    }
                    "defaults" -> ReminderEditor(stringResource(R.string.settings), stringResource(R.string.new_deposit_defaults), portfolio.defaults, null,
                        ::back, allowed, openNotificationSettings) {
                        portfolio.changeDefaults(it)
                        if (it.enabled && it.days.isNotEmpty()) askNotifications()
                    }
                    "archive" -> DepositListScreen(stringResource(R.string.archive), portfolio.deposits.filter { it.closed != null }.sortedByDescending { it.closed },
                        today, ::back, { push("detail/${it.id}") })
                    "theme" -> ThemeSettingsScreen(portfolio.theme, portfolio::changeTheme, ::back)
                    "updates" -> UpdateScreen(updates, ::back)
                    "storage" -> StorageSettingsScreen(::back)
                    "freedom" -> ZenmoneySettingsScreen(
                        parent = stringResource(if (page == "settings") R.string.settings else R.string.review_debits),
                        enabled = freedomEnabled,
                        changeEnabled = {
                            freedom.enabled = it
                            freedomEnabled = it
                        },
                        onAccountChanged = freedomDraft::clearMatches,
                        back = ::back,
                    )
                }
            }
        }
        MjUpdateHost(updates, safeHome = !startupVisible && page == "home" && route == null &&
            !imeVisible && request == null && !closing) { updateInput ->
            Row(Modifier.fillMaxSize().then(updateInput)) {
                if (wide) NavigationRail(containerColor = colors.surface) {
                    destinations.forEach { destination ->
                        NavigationRailItem(selected = destination.id == page, onClick = { selectPage(destination.id) },
                            icon = { Icon(destination.icon, stringResource(destination.title)) })
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().then(gesture)) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (!wide && ValueAnimator.areAnimatorsEnabled()) {
                            val entranceOffset = with(LocalDensity.current) { 8.dp.roundToPx() }
                            SharedTransitionLayout(Modifier.fillMaxSize()) {
                                AnimatedContent(
                                    targetState = route,
                                    modifier = Modifier.fillMaxSize(),
                                    transitionSpec = {
                                        val detail = initialState ?: targetState
                                        val portfolioTransition = page == "home" &&
                                            (initialState == null || targetState == null) &&
                                            detail?.startsWith("detail/") == true
                                        val reminderTransition = isReminderRouteFor(initialState, targetState) ||
                                            isReminderRouteFor(targetState, initialState)
                                        when {
                                            portfolioTransition || reminderTransition -> {
                                                val duration = when {
                                                    !portfolioTransition || detail != carouselDetailRoute -> 170
                                                    targetState == null -> 200
                                                    else -> 300
                                                }
                                                val handoff = duration * 2 / 5
                                                fadeIn(
                                                    tween(duration - handoff, delayMillis = handoff, easing = LinearOutSlowInEasing)
                                                ) togetherWith fadeOut(tween(duration / 2, easing = LinearEasing))
                                            }
                                            targetState != null -> (
                                                fadeIn(tween(220, easing = LinearOutSlowInEasing), initialAlpha = .82f) +
                                                    slideInVertically(tween(220, easing = LinearOutSlowInEasing)) { entranceOffset }
                                                ) togetherWith ExitTransition.None
                                            else -> EnterTransition.None togetherWith ExitTransition.None
                                        }
                                    },
                                    label = "Bank screen",
                                ) { screen ->
                                    val visibility = this
                                    val duration = if (route == null) 200 else 300
                                    val handoff = duration * 2 / 5
                                    @Composable fun sharedSummary(key: String): Modifier = Modifier.sharedBounds(
                                        rememberSharedContentState(key),
                                        animatedVisibilityScope = visibility,
                                        boundsTransform = BoundsTransform { _, _ -> tween(duration, easing = FastOutSlowInEasing) },
                                        enter = fadeIn(tween(duration - handoff, delayMillis = handoff, easing = LinearOutSlowInEasing)),
                                        exit = fadeOut(tween(handoff, delayMillis = duration / 4, easing = LinearEasing)),
                                    )
                                    if (screen == null) {
                                        Box(Modifier.fillMaxSize().then(motion.contentModifier)) {
                                            Root { deposit ->
                                                val key = "detail/${deposit.id}"
                                                if (key == carouselDetailRoute) sharedSummary(key) else Modifier
                                            }
                                        }
                                    } else {
                                        val summary = if (screen == carouselDetailRoute) sharedSummary(screen) else Modifier
                                        Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) { Details(screen, summary) }
                                    }
                                }
                            }
                        } else if (route == null || wideDetail) {
                            Row(Modifier.fillMaxSize()) {
                                Box(Modifier.weight(1f).fillMaxHeight().then(motion.contentModifier)) { Root() }
                                if (wideDetail) {
                                    VerticalDivider(color = colors.outline.copy(alpha = .32f))
                                    Box(Modifier.weight(1f).fillMaxHeight().screenEntrance(route)) { Details(requireNotNull(route)) }
                                }
                            }
                        } else Box(Modifier.widthIn(max = 720.dp).fillMaxWidth().fillMaxHeight().align(Alignment.TopCenter).screenEntrance(route)) {
                            Details(route)
                        }
                    }
                    if (!wide) {
                        MjBottomNavigation(
                            destinations.map { MjDestination(it.id, stringResource(it.title), it.icon) },
                            page,
                            motion.onSelect,
                            swipeTarget = motion.swipeTarget,
                            visible = route == null && !imeVisible,
                        )
                    }
                }
            }
        }
    }
}
