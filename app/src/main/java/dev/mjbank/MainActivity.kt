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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.YearMonth

class MainActivity : ComponentActivity() {
    private lateinit var portfolio: Portfolio
    private lateinit var updates: UpdateManager
    private var requestedRoute by mutableStateOf<String?>(null)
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
        updates = UpdateManager(applicationContext, lifecycleScope)
        ReminderDelivery.createChannel(this)
        if (savedInstanceState == null) handleRoute(intent)
        val splash = coldStartupWindow(savedInstanceState != null)
        setContent {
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
                        BankApp(portfolio, updates, today, requestedRoute, { requestedRoute = null },
                            notificationsAllowed, ::askNotificationPermission, ::openNotificationSettings)
                        if (splash != null) StartupBanner(waiting = false, windowReady = splash.value) { startupBackdrop = it }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshReminders()
        updates.onResume()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleRoute(intent)
    }

    private fun handleRoute(intent: Intent) {
        requestedRoute = when (intent.action) {
            ReminderDelivery.OPEN_DEPOSIT -> intent.data?.takeIf { it.scheme == "mjbank" && it.host == "deposit" }
                ?.lastPathSegment?.let { "detail/$it" }
            BackgroundUpdateJob.OPEN_UPDATES -> "updates"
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

private val stringListSaver = listSaver<List<String>, String>(save = { it }, restore = { it.toList() })

@Composable
private fun BankApp(portfolio: Portfolio, updates: UpdateManager, today: LocalDate, request: String?, onRequestHandled: () -> Unit,
    allowed: Boolean, askNotifications: () -> Unit, openNotificationSettings: () -> Unit) {
    var page by rememberSaveable { mutableStateOf("home") }
    var stack by rememberSaveable(stateSaver = stringListSaver) { mutableStateOf(emptyList()) }
    val route = stack.lastOrNull()
    var monthId by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var comparison by rememberSaveable(stateSaver = stringListSaver) { mutableStateOf(emptyList()) }
    var closing by rememberSaveable { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val offers = remember { loadOffers(context, portfolio.banks) }
    val holder = rememberSaveableStateHolder()
    val keyboard = LocalSoftwareKeyboardController.current
    fun push(to: String) {
        keyboard?.hide()
        if (route != to) stack = stack + to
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
        page = to
    }
    LaunchedEffect(request) {
        if (request != null) {
            if (request == "updates") {
                selectPage("settings")
                push(request)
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
        val wide = maxWidth >= 600.dp
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val swipeEnabled = !wide && route == null && !imeVisible
        var pendingSwipe by remember(page, swipeEnabled) { mutableStateOf<DestinationSwipe?>(null) }
        var arrival by remember { mutableStateOf<DestinationSwipe?>(null) }
        val entry = remember(page) { arrival?.takeIf { it.destination == page } }
        val swipeOffset = remember(page) { Animatable(-(entry?.direction ?: 0) * .26f) }
        LaunchedEffect(swipeOffset, pendingSwipe) {
            arrival = null
            val swipe = pendingSwipe
            if (swipe == null) {
                if (swipeOffset.value != 0f) swipeOffset.animateTo(0f, tween(180, easing = LinearOutSlowInEasing))
            } else {
                swipeOffset.animateTo(swipe.direction * .18f, tween(90, easing = FastOutLinearInEasing))
                if (route == null) {
                    arrival = swipe
                    selectPage(swipe.destination)
                }
            }
        }
        val gesture = if (swipeEnabled) Modifier.swipeBetweenDestinations(page, page, LocalLayoutDirection.current, WindowInsets.systemGestures) {
            if (!ValueAnimator.areAnimatorsEnabled()) selectPage(it.destination)
            else if (pendingSwipe == null) pendingSwipe = it
        } else Modifier
        val deposit = route?.substringAfter('/')?.let { id -> portfolio.deposits.find { it.id == id } }
        val wideDetail = wide && route?.startsWith("detail/") == true && page in listOf("home", "calendar")

        @Composable fun Root() {
            holder.SaveableStateProvider(page) {
                when (page) {
                    "home" -> PortfolioScreen(portfolio, today, ::addDeposit, { push("detail/${it.id}") },
                        { push("date/$it") }, { selectPage("offers") }, { push("archive") })
                    "calendar" -> CalendarScreen(YearMonth.parse(monthId), today, portfolio.deposits, { monthId = it.toString() },
                        { push("detail/${it.id}") }, { push("date/$it") })
                    "offers" -> OfferSearch(offers, comparison, { id ->
                        comparison = if (id in comparison) comparison - id else (comparison + id).take(2)
                    }, { push("offer/${it.id}") }, { push("compare") })
                    "settings" -> SettingsScreen(portfolio.theme, portfolio::changeTheme, allowed, openNotificationSettings,
                        { push("defaults") }, { push("updates") }, { push("archive") })
                }
            }
        }
        @Composable fun Details(current: String) {
            holder.SaveableStateProvider(current) {
                val destination = current.substringBefore('/')
                when (destination) {
                    "new", "edit", "renew" -> DepositEditor(deposit.takeUnless { destination == "new" }, destination == "renew", portfolio, today, ::back) {
                        val saved = if (destination == "new") portfolio.create(it) else it.also(portfolio::save)
                        holder.removeState(current)
                        stack = if (destination == "new") listOf("detail/${saved.id}") else stack.dropLast(1)
                        if (saved.reminders.enabled && saved.reminders.days.isNotEmpty()) askNotifications()
                    }
                    "detail" -> if (deposit != null) {
                        DepositDetail(deposit, today, ::back, { push("edit/${deposit.id}") }, { push("reminder/${deposit.id}") },
                            { closing = true }, { push("renew/${deposit.id}") })
                        if (closing) CloseDialog(deposit, today, { closing = false }) {
                            closing = false
                            portfolio.save(deposit.copy(closed = it))
                            stack.forEach(holder::removeState)
                            stack = listOf("archive")
                            page = "home"
                        }
                    }
                    "reminder" -> if (deposit != null) ReminderEditor("Вклад", "${deposit.bank.name} · ${deposit.name}",
                        deposit.reminders, deposit, ::back, allowed, openNotificationSettings) { value ->
                        portfolio.save(deposit.copy(reminders = value, scheduleSince = java.time.Instant.now()))
                        if (value.enabled && value.days.isNotEmpty()) askNotifications()
                    }
                    "defaults" -> ReminderEditor("Настройки", "Для новых вкладов", portfolio.defaults, null,
                        ::back, allowed, openNotificationSettings) {
                        portfolio.changeDefaults(it)
                        if (it.enabled && it.days.isNotEmpty()) askNotifications()
                    }
                    "archive" -> DepositListScreen("Архив", portfolio.deposits.filter { it.closed != null }.sortedByDescending { it.closed },
                        today, ::back, { push("detail/${it.id}") })
                    "date" -> LocalDate.parse(current.substringAfter('/')).let { day ->
                        DepositListScreen(day.label("d MMMM yyyy"), activeDeposits(portfolio.deposits).filter { it.terms.due == day },
                            today, ::back, { push("detail/${it.id}") })
                    }
                    "compare" -> Comparison(comparison.mapNotNull { key -> offers.find { it.id == key } }, ::back) { push("offer/${it.id}") }
                    "offer" -> offers.find { it.id == current.substringAfter('/') }?.let {
                        OfferDetail(it, stack.getOrNull(stack.lastIndex - 1) == "compare", ::back)
                    }
                    "updates" -> UpdateScreen(updates, ::back)
                }
            }
        }
        Row(Modifier.fillMaxSize()) {
            if (wide) NavigationRail(containerColor = colors.surface) {
                destinations.forEach { destination ->
                    NavigationRailItem(selected = destination.id == page, onClick = { selectPage(destination.id) },
                        icon = { Icon(destination.icon, destination.title) })
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight().then(gesture)) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (route == null || wideDetail) {
                        Row(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f).fillMaxHeight().graphicsLayer {
                                translationX = size.width * swipeOffset.value
                                alpha = 1f - kotlin.math.abs(swipeOffset.value)
                            }) { Root() }
                            if (wideDetail) {
                                VerticalDivider(color = colors.outline.copy(alpha = .32f))
                                Box(Modifier.weight(1f).fillMaxHeight()) { Details(requireNotNull(route)) }
                            }
                        }
                    } else Box(Modifier.widthIn(max = 720.dp).fillMaxWidth().fillMaxHeight().align(Alignment.TopCenter)) {
                        Details(route)
                    }
                }
                if (!wide && route == null && !imeVisible) {
                    val shape = RoundedCornerShape(22.dp)
                    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 2.dp, bottom = 5.dp)
                        .border(1.dp, colors.outline.copy(alpha = .45f), shape).clip(shape)) {
                        PhoneNavigation(page, pendingSwipe?.destination, true, ::selectPage)
                    }
                }
            }
        }
    }
}
