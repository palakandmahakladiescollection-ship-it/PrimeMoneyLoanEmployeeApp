package com.primemoneyloan.employee

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.telecom.TelecomManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {

    // ---------------------------------------------------------
    // COLORS
    // ---------------------------------------------------------

    private val Navy = Color(0xFF10233F)
    private val NavyLight = Color(0xFF193B60)
    private val Teal = Color(0xFF13A89E)
    private val ScreenBg = Color(0xFFF3F6FA)
    private val TextDark = Color(0xFF172B45)
    private val Muted = Color(0xFF748399)
    private val White = Color.White
    private val Orange = Color(0xFFF59E0B)
    private val Red = Color(0xFFDC4C4C)
    private val Green = Color(0xFF15966D)

    private enum class AppPage(val label: String) {
        HOME("Home"),
        LEADS("Leads"),
        FOLLOWUPS("Follow-ups"),
        DIALER("Dialer"),
        PERFORMANCE("Performance"),
        PROFILE("Profile")
    }

    private data class LeadItem(
        val id: String,
        val name: String,
        val mobile: String,
        val city: String,
        val loanType: String,
        val amount: String,
        val status: String
    )

    // ---------------------------------------------------------
    // APP VARIABLES
    // ---------------------------------------------------------

    private val executor = Executors.newSingleThreadExecutor()

    private val prefs by lazy {
        getSharedPreferences("prime_money_loan", Context.MODE_PRIVATE)
    }

    private val supabaseUrl by lazy {
        BuildConfig.SUPABASE_URL.trimEnd('/')
    }

    private val supabaseKey by lazy {
        BuildConfig.SUPABASE_ANON_KEY
    }

    private var accessToken by mutableStateOf("")
    private var employeeId by mutableStateOf("")
    private var employeeName by mutableStateOf("")

    private var currentPage by mutableStateOf(AppPage.HOME)
    private var isLoggedIn by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var message by mutableStateOf("")

    private var attendanceId by mutableStateOf("")
    private var checkInTime by mutableStateOf("")
    private var checkOutTime by mutableStateOf("")

    private var workLocationStatus by mutableStateOf("Not registered")
    private var workLatitude by mutableStateOf<Double?>(null)
    private var workLongitude by mutableStateOf<Double?>(null)
    private var workLocationApproved by mutableStateOf(false)
    private var workLocationLocked by mutableStateOf(false)

    private var selfieBitmap by mutableStateOf<Bitmap?>(null)

    private var leads by mutableStateOf<List<LeadItem>>(emptyList())
    private var selectedLead by mutableStateOf<LeadItem?>(null)
    private var leadSearch by mutableStateOf("")
    private var disposition by mutableStateOf("Interested")
    private var remarks by mutableStateOf("")

    private var callLogs by mutableStateOf(JSONArray())
    private var selectedSimIndex by mutableIntStateOf(0)

    private var simAccounts by mutableStateOf(
        emptyList<android.telecom.PhoneAccountHandle>()
    )

    private var simLabels by mutableStateOf(listOf("Default SIM"))

    private var callCount by mutableIntStateOf(0)
    private var todayCallBackCount by mutableIntStateOf(0)

    private val geofenceMeters = 100f
    private val selfieBucket = "attendance-selfies"

    private val dateToday: String
        get() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private val dateTimeNow: String
        get() = SimpleDateFormat(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            Locale.US
        ).format(Date())

    // ---------------------------------------------------------
    // ACTIVITY
    // ---------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        accessToken = prefs.getString("access_token", "").orEmpty()
        employeeId = prefs.getString("employee_id", "").orEmpty()
        employeeName = prefs.getString("employee_name", "").orEmpty()

        if (supabaseUrl.isBlank() || supabaseKey.isBlank()) {
            message = "SUPABASE_URL ya SUPABASE_ANON_KEY missing hai."
        } else if (accessToken.isNotBlank() && employeeId.isNotBlank()) {
            verifySavedSession()
        }

        setContent {
            PrimeMoneyLoanApp()
        }
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }

    // ---------------------------------------------------------
    // APP UI
    // ---------------------------------------------------------

    @Composable
    private fun PrimeMoneyLoanApp() {
        MaterialTheme(
            colorScheme = lightColorScheme(
                primary = Navy,
                secondary = Teal,
                background = ScreenBg,
                surface = White
            )
        ) {
            if (!isLoggedIn) {
                LoginScreen()
            } else {
                MainAppScreen()
            }
        }
    }

    @Composable
    private fun LoginScreen() {
        var email by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Navy)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(White, RoundedCornerShape(28.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .background(Teal, RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.AccountBalance,
                        contentDescription = null,
                        tint = White,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Text(
                    "PRIME MONEY LOAN",
                    color = Navy,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold
                )

                Text("Employee Portal", color = Muted)

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Registered email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        if (email.isBlank() || password.isBlank()) {
                            message = "Email aur password enter karein."
                        } else {
                            login(email.trim(), password)
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Navy
                    )
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = White,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("LOGIN", fontWeight = FontWeight.Bold)
                    }
                }

                if (message.isNotBlank()) {
                    Text(message, color = Red, fontSize = 13.sp)
                }

                Text(
                    "Secure employee access",
                    color = Muted,
                    fontSize = 12.sp
                )
            }
        }
    }

    @Composable
    private fun MainAppScreen() {
        Scaffold(
            containerColor = ScreenBg,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                "Prime Money Loan",
                                color = White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                employeeName,
                                color = Color(0xFFD5E2F0),
                                fontSize = 12.sp
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                message = "You are online in the employee app."
                            }
                        ) {
                            Icon(
                                Icons.Default.Notifications,
                                contentDescription = "Notifications",
                                tint = White
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Navy
                    )
                )
            },
            bottomBar = {
                NavigationBar(
                    containerColor = White,
                    contentColor = Navy
                ) {
                    val pages = listOf(
                        AppPage.HOME,
                        AppPage.LEADS,
                        AppPage.FOLLOWUPS,
                        AppPage.DIALER,
                        AppPage.PERFORMANCE,
                        AppPage.PROFILE
                    )

                    pages.forEach { page ->
                        NavigationBarItem(
                            selected = currentPage == page,
                            onClick = {
                                currentPage = page
                                message = ""

                                when (page) {
                                    AppPage.LEADS -> loadAssignedLeads()
                                    AppPage.FOLLOWUPS -> loadCallLogs()
                                    AppPage.PERFORMANCE -> loadCallLogs()
                                    AppPage.DIALER -> loadSimOptions()
                                    else -> Unit
                                }
                            },
                            icon = {
                                Icon(
                                    pageIcon(page),
                                    contentDescription = page.label
                                )
                            },
                            label = {
                                Text(page.label, fontSize = 9.sp)
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Teal,
                                selectedTextColor = Navy,
                                indicatorColor = Color(0xFFE4F5F3),
                                unselectedIconColor = Muted,
                                unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (message.isNotBlank()) {
                    MessageBanner(message) {
                        message = ""
                    }
                }

                when (currentPage) {
                    AppPage.HOME -> HomeScreen()
                    AppPage.LEADS -> LeadsScreen()
                    AppPage.FOLLOWUPS -> FollowUpsScreen()
                    AppPage.DIALER -> DialerScreen()
                    AppPage.PERFORMANCE -> PerformanceScreen()
                    AppPage.PROFILE -> ProfileScreen()
                }
            }
        }
    }

    private fun pageIcon(page: AppPage) = when (page) {
        AppPage.HOME -> Icons.Default.Home
        AppPage.LEADS -> Icons.Default.People
        AppPage.FOLLOWUPS -> Icons.Default.Event
        AppPage.DIALER -> Icons.Default.Call
        AppPage.PERFORMANCE -> Icons.Default.Insights
        AppPage.PROFILE -> Icons.Default.Person
    }

    @Composable
    private fun MessageBanner(text: String, onClose: () -> Unit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFE8F1F8))
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text,
                modifier = Modifier.weight(1f),
                color = Navy,
                fontSize = 12.sp
            )

            IconButton(
                onClick = onClose,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Navy
                )
            }
        }
    }

    @Composable
    private fun PageHeading(title: String, subtitle: String) {
        Column(modifier = Modifier.padding(bottom = 14.dp)) {
            Text(
                title,
                fontSize = 23.sp,
                color = Navy,
                fontWeight = FontWeight.Bold
            )
            Text(subtitle, fontSize = 13.sp, color = Muted)
        }
    }

    @Composable
    private fun AppCard(content: @Composable ColumnScope.() -> Unit) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier.padding(17.dp),
                content = content
            )
        }
    }

    @Composable
    private fun PrimaryButton(
        text: String,
        enabled: Boolean = true,
        onClick: () -> Unit
    ) {
        Button(
            onClick = onClick,
            enabled = enabled && !busy,
            modifier = Modifier
                .fillMaxWidth()
                .height(49.dp),
            shape = RoundedCornerShape(13.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Navy,
                disabledContainerColor = Color(0xFFB8C2CF)
            )
        ) {
            Text(text, fontWeight = FontWeight.SemiBold)
        }
    }

    @Composable
    private fun SecondaryButton(text: String, onClick: () -> Unit) {
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(47.dp),
            shape = RoundedCornerShape(13.dp)
        ) {
            Text(text, color = Navy)
        }
    }

    @Composable
    private fun StatCard(
        title: String,
        value: String,
        icon: androidx.compose.ui.graphics.vector.ImageVector,
        tint: Color = Teal
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp),
            shape = RoundedCornerShape(17.dp),
            colors = CardDefaults.cardColors(containerColor = White)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Icon(icon, contentDescription = null, tint = tint)
                Text(
                    value,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Navy
                )
                Text(title, fontSize = 11.sp, color = Muted)
            }
        }
    }

    // ---------------------------------------------------------
    // HOME
    // ---------------------------------------------------------

    @Composable
    private fun HomeScreen() {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                PageHeading(
                    "Good day, ${employeeName.ifBlank { "Employee" }}",
                    "Your work overview"
                )
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Navy)
                ) {
                    Column(modifier = Modifier.padding(19.dp)) {
                        Text(
                            "TODAY'S ATTENDANCE",
                            color = Color(0xFFB8CDE1),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(10.dp))

                        Text(
                            attendanceStatus(),
                            color = White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Punch In", color = Color(0xFFB8CDE1), fontSize = 12.sp)
                                Text(
                                    checkInTime.ifBlank { "--" },
                                    color = White,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            Column {
                                Text("Punch Out", color = Color(0xFFB8CDE1), fontSize = 12.sp)
                                Text(
                                    checkOutTime.ifBlank { "--" },
                                    color = White,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Spacer(Modifier.height(15.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { punchAttendance(true) },
                                enabled = checkInTime.isBlank() && !busy,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Teal
                                )
                            ) {
                                Text("PUNCH IN")
                            }

                            Button(
                                onClick = { punchAttendance(false) },
                                enabled = checkInTime.isNotBlank() &&
                                    checkOutTime.isBlank() && !busy,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = White,
                                    contentColor = Navy
                                )
                            ) {
                                Text("PUNCH OUT")
                            }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(1f)) {
                        StatCard(
                            "Assigned leads",
                            leads.size.toString(),
                            Icons.Default.People
                        )
                    }

                    Box(Modifier.weight(1f)) {
                        StatCard(
                            "Calls logged today",
                            callCount.toString(),
                            Icons.Default.Call
                        )
                    }
                }
            }

            item {
                AppCard {
                    Text("WORKING LOCATION", color = Navy, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(7.dp))
                    Text(workLocationStatus, color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))

                    PrimaryButton("REGISTER WORK LOCATION") {
                        registerWorkingLocation()
                    }

                    SecondaryButton("REFRESH LOCATION STATUS") {
                        loadWorkingLocation()
                    }

                    SecondaryButton("CHECK CURRENT GPS") {
                        checkCurrentLocation()
                    }
                }
            }

            item {
                AppCard {
                    Text("LIVE SELFIE VERIFICATION", color = Navy, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(7.dp))

                    Text(
                        if (selfieBitmap != null) {
                            "Selfie captured. Ready for attendance verification."
                        } else {
                            "Fresh camera selfie is required for punch-in and punch-out."
                        },
                        color = Muted,
                        fontSize = 13.sp
                    )

                    Spacer(Modifier.height(12.dp))

                    PrimaryButton("OPEN CAMERA — TAKE SELFIE") {
                        requestCameraAndCapture()
                    }
                }
            }

            item {
                AppCard {
                    Text("QUICK ACTIONS", color = Navy, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))

                    SecondaryButton("VIEW MY LEADS") {
                        currentPage = AppPage.LEADS
                        loadAssignedLeads()
                    }

                    SecondaryButton("OPEN SMART DIALER") {
                        currentPage = AppPage.DIALER
                        loadSimOptions()
                    }

                    SecondaryButton("VIEW FOLLOW-UPS") {
                        currentPage = AppPage.FOLLOWUPS
                        loadCallLogs()
                    }
                }
            }
        }
    }

    private fun attendanceStatus(): String = when {
        checkOutTime.isNotBlank() -> "Attendance Completed"
        checkInTime.isNotBlank() -> "You are Checked In"
        else -> "Not Checked In"
    }

    // ---------------------------------------------------------
    // LEADS
    // ---------------------------------------------------------

    @Composable
    private fun LeadsScreen() {
        val filtered = leads.filter {
            it.name.contains(leadSearch, true) ||
                it.mobile.contains(leadSearch, true) ||
                it.city.contains(leadSearch, true)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(15.dp))
            PageHeading("My Leads", "Customers assigned to your account")

            OutlinedTextField(
                value = leadSearch,
                onValueChange = { leadSearch = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search name, mobile or city") },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null)
                }
            )

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${filtered.size} leads loaded", color = Muted, fontSize = 12.sp)

                TextButton(onClick = { loadAssignedLeads() }) {
                    Text("Refresh")
                }
            }

            if (filtered.isEmpty()) {
                EmptyState(
                    if (leads.isEmpty()) "No assigned leads loaded" else "No matching leads",
                    "Refresh your assigned leads or change your search."
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    items(filtered) { lead ->
                        AppCard {
                            Text(
                                lead.name.ifBlank { "Customer" },
                                color = Navy,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            )

                            Spacer(Modifier.height(5.dp))

                            Text(
                                lead.mobile,
                                color = Teal,
                                fontWeight = FontWeight.SemiBold
                            )

                            Text(
                                "${lead.city} • ${lead.loanType}",
                                color = Muted,
                                fontSize = 12.sp
                            )

                            Text(
                                "Loan amount: ${lead.amount.ifBlank { "Not specified" }}",
                                color = TextDark,
                                fontSize = 13.sp
                            )

                            Text(
                                "Status: ${lead.status}",
                                color = Muted,
                                fontSize = 12.sp
                            )

                            Spacer(Modifier.height(9.dp))

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        selectedLead = lead
                                        currentPage = AppPage.DIALER
                                        loadSimOptions()
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Navy
                                    )
                                ) {
                                    Icon(Icons.Default.Call, null)
                                    Spacer(Modifier.width(5.dp))
                                    Text("Call")
                                }

                                OutlinedButton(
                                    onClick = { selectedLead = lead },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Select")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------
    // FOLLOW-UPS
    // ---------------------------------------------------------

    @Composable
    private fun FollowUpsScreen() {
        val callbacks = remember(callLogs) {
            val result = mutableListOf<JSONObject>()

            for (i in 0 until callLogs.length()) {
                val item = callLogs.optJSONObject(i) ?: continue

                if (item.optString("call_status").equals("Call Back", true)) {
                    result.add(item)
                }
            }

            result
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            PageHeading("Follow-ups", "Customers marked for a callback")

            AppCard {
                Text("Callback records", color = Navy, fontWeight = FontWeight.Bold)

                Text(
                    "${callbacks.size} callback dispositions found in your call logs.",
                    color = Muted,
                    fontSize = 13.sp
                )

                Spacer(Modifier.height(10.dp))

                SecondaryButton("REFRESH CALL LOGS") {
                    loadCallLogs()
                }
            }

            Spacer(Modifier.height(12.dp))

            if (callbacks.isEmpty()) {
                EmptyState(
                    "No callback records",
                    "When you save a call disposition as Call Back, it will appear here."
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(callbacks) { item ->
                        AppCard {
                            Text(
                                "Call Back",
                                color = Orange,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                item.optString("remarks").ifBlank { "No remarks" },
                                color = TextDark
                            )

                            Text(
                                "Called at: ${item.optString("called_at")}",
                                color = Muted,
                                fontSize = 11.sp
                            )

                            Text(
                                "Lead ID: ${item.optString("lead_id")}",
                                color = Muted,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------
    // DIALER
    // ---------------------------------------------------------

    @Composable
    private fun DialerScreen() {
        var expanded by remember { mutableStateOf(false) }

        val dispositions = listOf(
            "Interested",
            "Not Interested",
            "No Answer",
            "Busy",
            "Switched Off",
            "Call Back",
            "Wrong Number",
            "Not Eligible",
            "Documents Required"
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            item {
                PageHeading("Smart Dialer", "Call your assigned customers")
            }

            item {
                AppCard {
                    Text("CURRENT CUSTOMER", color = Muted, fontSize = 11.sp)

                    Spacer(Modifier.height(8.dp))

                    Text(
                        selectedLead?.name ?: "No customer selected",
                        color = Navy,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp
                    )

                    Text(
                        selectedLead?.mobile ?: "Load a lead to begin",
                        color = Teal,
                        fontSize = 15.sp
                    )

                    Spacer(Modifier.height(10.dp))

                    PrimaryButton("LOAD MY ASSIGNED LEADS") {
                        loadAssignedLeads()
                    }

                    if (leads.isNotEmpty()) {
                        Text(
                            "Select a customer from the Leads tab.",
                            color = Muted,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            item {
                AppCard {
                    Text("SIM SELECTION", color = Navy, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))

                    ExposedDropdownMenuBox(
                        expanded = expanded,
                        onExpandedChange = { expanded = !expanded }
                    ) {
                        OutlinedTextField(
                            value = simLabels.getOrNull(selectedSimIndex) ?: "Default SIM",
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(),
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded)
                            }
                        )

                        ExposedDropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false }
                        ) {
                            simLabels.forEachIndexed { index, label ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        selectedSimIndex = index
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    PrimaryButton("CALL CUSTOMER") {
                        makeCustomerCall()
                    }
                }
            }

            item {
                AppCard {
                    Text("CALL DISPOSITION", color = Navy, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))

                    var dispositionExpanded by remember {
                        mutableStateOf(false)
                    }

                    ExposedDropdownMenuBox(
                        expanded = dispositionExpanded,
                        onExpandedChange = {
                            dispositionExpanded = !dispositionExpanded
                        }
                    ) {
                        OutlinedTextField(
                            value = disposition,
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(),
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(
                                    dispositionExpanded
                                )
                            }
                        )

                        ExposedDropdownMenu(
                            expanded = dispositionExpanded,
                            onDismissRequest = {
                                dispositionExpanded = false
                            }
                        ) {
                            dispositions.forEach { item ->
                                DropdownMenuItem(
                                    text = { Text(item) },
                                    onClick = {
                                        disposition = item
                                        dispositionExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = remarks,
                        onValueChange = { remarks = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Call remarks") },
                        minLines = 3
                    )

                    Spacer(Modifier.height(10.dp))

                    PrimaryButton("SAVE CALL DISPOSITION") {
                        saveCallDisposition()
                    }
                }
            }

            item {
                AppCard {
                    Text(
                        "CALL HISTORY SUMMARY",
                        color = Navy,
                        fontWeight = FontWeight.Bold
                    )

                    Text("Today's saved call records: $callCount", color = Muted)
                    Text("Callback records: $todayCallBackCount", color = Muted)

                    SecondaryButton("REFRESH CALL HISTORY") {
                        loadCallLogs()
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------
    // PERFORMANCE
    // ---------------------------------------------------------

    @Composable
    private fun PerformanceScreen() {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            PageHeading("My Performance", "Based on saved call records")

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) {
                    StatCard(
                        "Saved call records",
                        callCount.toString(),
                        Icons.Default.Call
                    )
                }

                Box(Modifier.weight(1f)) {
                    StatCard(
                        "Callback records",
                        todayCallBackCount.toString(),
                        Icons.Default.Event
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            AppCard {
                Text("Performance data", color = Navy, fontWeight = FontWeight.Bold)

                Spacer(Modifier.height(7.dp))

                Text(
                    "This screen currently displays call-log totals available to your employee account. Login, disbursement, revenue and target figures will be connected after their database tables and columns are confirmed.",
                    color = Muted,
                    fontSize = 13.sp
                )

                Spacer(Modifier.height(12.dp))

                PrimaryButton("REFRESH PERFORMANCE") {
                    loadCallLogs()
                }
            }
        }
    }

    // ---------------------------------------------------------
    // PROFILE
    // ---------------------------------------------------------

    @Composable
    private fun ProfileScreen() {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            PageHeading("My Profile", "Employee account and app settings")

            AppCard {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(Color(0xFFE5F4F3), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Person,
                        contentDescription = null,
                        tint = Teal,
                        modifier = Modifier.size(35.dp)
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    employeeName,
                    color = Navy,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )

                Text("Employee", color = Teal, fontWeight = FontWeight.SemiBold)

                Spacer(Modifier.height(8.dp))

                Text("Employee ID", color = Muted, fontSize = 11.sp)
                Text(employeeId, color = TextDark, fontSize = 12.sp)
            }

            AppCard {
                Text("ACCOUNT", color = Navy, fontWeight = FontWeight.Bold)
                Text("Company: Prime Money Loan", color = TextDark)
                Text(
                    "Login: Supabase authenticated employee",
                    color = Muted,
                    fontSize = 12.sp
                )
            }

            AppCard {
                Text("APP INFORMATION", color = Navy, fontWeight = FontWeight.Bold)
                Text("Version 2.0", color = Muted)
                Text("Secure employee access", color = Muted)
            }

            Button(
                onClick = { logout() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(51.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red),
                shape = RoundedCornerShape(13.dp)
            ) {
                Icon(Icons.Default.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("LOGOUT")
            }
        }
    }

    @Composable
    private fun EmptyState(title: String, subtitle: String) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 35.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Default.Inbox,
                contentDescription = null,
                tint = Muted,
                modifier = Modifier.size(45.dp)
            )

            Spacer(Modifier.height(10.dp))

            Text(title, color = Navy, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Muted, fontSize = 12.sp)
        }
    }

    // ---------------------------------------------------------
    // LOGIN / SESSION
    // ---------------------------------------------------------

    private fun verifySavedSession() {
        busy = true

        lifecycleScope.launch {
            try {
                val profiles = withContext(Dispatchers.IO) {
                    apiGetArray(
                        "/rest/v1/profiles?select=id,full_name,role,active&id=eq.${encode(employeeId)}",
                        accessToken
                    )
                }

                if (profiles.length() == 0) {
                    throw Exception("Employee profile not found. Please login again.")
                }

                val profile = profiles.getJSONObject(0)

                if (
                    profile.optString("role").lowercase() != "employee" ||
                    !profile.optBoolean("active", false)
                ) {
                    throw Exception("Only active employees can login.")
                }

                employeeName = profile.optString("full_name", "Employee")
                isLoggedIn = true
                message = "Welcome back, $employeeName"

                loadInitialData()

            } catch (e: Exception) {
                prefs.edit().clear().apply()
                accessToken = ""
                employeeId = ""
                employeeName = ""
                isLoggedIn = false
                message = e.message ?: "Session expired. Please login."
            } finally {
                busy = false
            }
        }
    }

    private fun login(email: String, password: String) {
        lifecycleScope.launch {
            busy = true
            message = "Signing in..."

            try {
                val result = withContext(Dispatchers.IO) {
                    val body = JSONObject().apply {
                        put("email", email)
                        put("password", password)
                    }

                    val response = JSONObject(
                        apiRequest(
                            "/auth/v1/token?grant_type=password",
                            "POST",
                            body,
                            ""
                        )
                    )

                    val token = response.optString("access_token")
                    val userId = response.optJSONObject("user")
                        ?.optString("id").orEmpty()

                    if (token.isBlank() || userId.isBlank()) {
                        throw Exception("Invalid login response.")
                    }

                    val profiles = apiGetArray(
                        "/rest/v1/profiles?select=id,full_name,role,active&id=eq.${encode(userId)}",
                        token
                    )

                    if (profiles.length() == 0) {
                        throw Exception("Employee profile not found.")
                    }

                    val profile = profiles.getJSONObject(0)

                    if (
                        profile.optString("role").lowercase() != "employee" ||
                        !profile.optBoolean("active", false)
                    ) {
                        throw Exception("Only active employees can login.")
                    }

                    Triple(
                        token,
                        userId,
                        profile.optString("full_name", "Employee")
                    )
                }

                accessToken = result.first
                employeeId = result.second
                employeeName = result.third

                prefs.edit()
                    .putString("access_token", accessToken)
                    .putString("employee_id", employeeId)
                    .putString("employee_name", employeeName)
                    .apply()

                isLoggedIn = true
                message = "Login successful. Welcome $employeeName"

                loadInitialData()

            } catch (e: Exception) {
                message = e.message ?: "Login failed."
            } finally {
                busy = false
            }
        }
    }

    private fun logout() {
        prefs.edit().clear().apply()

        accessToken = ""
        employeeId = ""
        employeeName = ""
        attendanceId = ""
        checkInTime = ""
        checkOutTime = ""
        selfieBitmap = null
        leads = emptyList()
        selectedLead = null
        callLogs = JSONArray()
        isLoggedIn = false
        currentPage = AppPage.HOME
        message = "You have been logged out."
    }

    private fun loadInitialData() {
        loadAttendance()
        loadWorkingLocation()
        loadAssignedLeads()
        loadCallLogs()
        loadSimOptions()
    }

    // ---------------------------------------------------------
    // WORK LOCATION
    // ---------------------------------------------------------

    private fun loadWorkingLocation() {
        if (employeeId.isBlank()) return

        lifecycleScope.launch {
            try {
                val rows = withContext(Dispatchers.IO) {
                    apiGetArray(
                        "/rest/v1/employee_work_locations" +
                            "?select=id,latitude,longitude,accuracy_meters,approval_status,is_locked" +
                            "&employee_id=eq.${encode(employeeId)}",
                        accessToken
                    )
                }

                if (rows.length() == 0) {
                    workLocationStatus = "No work location registered."
                    workLocationApproved = false
                    workLocationLocked = false
                    workLatitude = null
                    workLongitude = null
                    return@launch
                }

                val row = rows.getJSONObject(0)

                workLatitude = row.optDouble("latitude")
                workLongitude = row.optDouble("longitude")

                val approval = row.optString("approval_status")
                workLocationApproved = approval == "approved"
                workLocationLocked = row.optBoolean("is_locked")

                workLocationStatus =
                    "Approval: $approval\n" +
                    "Location lock: ${if (workLocationLocked) "Locked" else "Not locked"}\n" +
                    "Latitude: $workLatitude\nLongitude: $workLongitude"

            } catch (e: Exception) {
                message = "Location load error: ${e.message}"
            }
        }
    }

    private fun registerWorkingLocation() {
        if (!hasLocationPermission()) {
            requestLocationPermission()
            return
        }

        getFreshLocation { location ->
            if (location == null) {
                message = "GPS location unavailable. Turn on location and try again."
                return@getFreshLocation
            }

            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val existing = apiGetArray(
                            "/rest/v1/employee_work_locations" +
                                "?select=id,approval_status&employee_id=eq.${encode(employeeId)}",
                            accessToken
                        )

                        if (existing.length() > 0) {
                            val old = existing.getJSONObject(0)

                            throw Exception(
                                "Location already registered. Status: ${old.optString("approval_status")}. Contact Admin for reset."
                            )
                        }

                        val body = JSONObject().apply {
                            put("employee_id", employeeId)
                            put("latitude", location.latitude)
                            put("longitude", location.longitude)
                            put("accuracy_meters", location.accuracy.toDouble())
                            put("approval_status", "pending")
                            put("is_locked", false)
                        }

                        apiRequest(
                            "/rest/v1/employee_work_locations",
                            "POST",
                            body
                        )
                    }

                    message = "Work location registered. Waiting for Admin approval."
                    loadWorkingLocation()

                } catch (e: Exception) {
                    message = "Location registration error: ${e.message}"
                }
            }
        }
    }

    // ---------------------------------------------------------
    // GPS AND PERMISSIONS
    // ---------------------------------------------------------

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestLocationPermission() {
        requestPermissions(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ),
            101
        )
    }

    private fun getFreshLocation(callback: (Location?) -> Unit) {
        if (!hasLocationPermission()) {
            callback(null)
            return
        }

        try {
            val manager = getSystemService(LOCATION_SERVICE) as LocationManager

            val provider = when {
                manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ->
                    LocationManager.GPS_PROVIDER

                manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ->
                    LocationManager.NETWORK_PROVIDER

                else -> null
            }

            if (provider == null) {
                callback(null)
                return
            }

            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    callback(location)

                    try {
                        manager.removeUpdates(this)
                    } catch (_: Exception) {
                    }
                }

                @Deprecated("Deprecated")
                override fun onStatusChanged(
                    provider: String?,
                    status: Int,
                    extras: Bundle?
                ) {
                }

                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }

            manager.requestSingleUpdate(
                provider,
                listener,
                Looper.getMainLooper()
            )

        } catch (e: Exception) {
            callback(null)
        }
    }

    private fun distanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val results = FloatArray(1)

        Location.distanceBetween(
            lat1,
            lon1,
            lat2,
            lon2,
            results
        )

        return results[0].toDouble()
    }

    private fun checkCurrentLocation() {
        if (!hasLocationPermission()) {
            requestLocationPermission()
            return
        }

        getFreshLocation { location ->
            if (location == null) {
                message = "GPS location unavailable."
                return@getFreshLocation
            }

            lifecycleScope.launch {
                try {
                    val rows = withContext(Dispatchers.IO) {
                        apiGetArray(
                            "/rest/v1/employee_work_locations" +
                                "?select=latitude,longitude,approval_status,is_locked" +
                                "&employee_id=eq.${encode(employeeId)}",
                            accessToken
                        )
                    }

                    if (rows.length() == 0) {
                        throw Exception("Register work location first.")
                    }

                    val row = rows.getJSONObject(0)

                    if (
                        row.optString("approval_status") != "approved" ||
                        !row.optBoolean("is_locked")
                    ) {
                        throw Exception("Work location is not approved and locked.")
                    }

                    val distance = distanceMeters(
                        location.latitude,
                        location.longitude,
                        row.getDouble("latitude"),
                        row.getDouble("longitude")
                    )

                    message =
                        "GPS accuracy: ${location.accuracy.toInt()} m\n" +
                        "Distance from work location: ${distance.toInt()} m\n" +
                        if (
                            distance <= geofenceMeters &&
                            location.accuracy <= 100f
                        ) {
                            "Inside 100-meter geofence."
                        } else {
                            "Outside allowed GPS verification limits."
                        }

                } catch (e: Exception) {
                    message = e.message ?: "GPS verification failed."
                }
            }
        }
    }

    // ---------------------------------------------------------
    // CAMERA
    // ---------------------------------------------------------

    private fun requestCameraAndCapture() {
        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.CAMERA),
                102
            )
            return
        }

        message = "Camera permission granted. Camera capture module is not implemented yet."
    }

    // ---------------------------------------------------------
    // ATTENDANCE
    // ---------------------------------------------------------

    private fun loadAttendance() {
        if (employeeId.isBlank()) return

        lifecycleScope.launch {
            try {
                val rows = withContext(Dispatchers.IO) {
                    apiGetArray(
                        "/rest/v1/attendance" +
                            "?select=id,work_date,check_in,check_out" +
                            "&employee_id=eq.${encode(employeeId)}" +
                            "&work_date=eq.$dateToday",
                        accessToken
                    )
                }

                if (rows.length() > 0) {
                    val row = rows.getJSONObject(0)

                    attendanceId = row.optString("id")

                    checkInTime = row.optString("check_in")
                        .takeUnless { it == "null" }.orEmpty()

                    checkOutTime = row.optString("check_out")
                        .takeUnless { it == "null" }.orEmpty()

                } else {
                    attendanceId = ""
                    checkInTime = ""
                    checkOutTime = ""
                }

            } catch (e: Exception) {
                message = "Attendance load error: ${e.message}"
            }
        }
    }

    private fun punchAttendance(isPunchIn: Boolean) {
        if (selfieBitmap == null) {
            message = "Punch se pehle fresh live selfie capture karein."
            return
        }

        if (!hasLocationPermission()) {
            requestLocationPermission()
            return
        }

        if (!workLocationApproved || !workLocationLocked) {
            message = "Admin-approved and locked work location required."
            loadWorkingLocation()
            return
        }

        if (isPunchIn && checkInTime.isNotBlank()) {
            message = "Punch In already completed."
            return
        }

        if (!isPunchIn && checkInTime.isBlank()) {
            message = "Pehle Punch In karein."
            return
        }

        if (!isPunchIn && checkOutTime.isNotBlank()) {
            message = "Punch Out already completed."
            return
        }

        getFreshLocation { location ->
            if (location == null) {
                message = "GPS verification failed."
                return@getFreshLocation
            }

            val bitmap = selfieBitmap ?: return@getFreshLocation

            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val locationRows = apiGetArray(
                            "/rest/v1/employee_work_locations" +
                                "?select=latitude,longitude,approval_status,is_locked" +
                                "&employee_id=eq.${encode(employeeId)}",
                            accessToken
                        )

                        if (locationRows.length() == 0) {
                            throw Exception("Working location not registered.")
                        }

                        val work = locationRows.getJSONObject(0)

                        if (
                            work.optString("approval_status") != "approved" ||
                            !work.optBoolean("is_locked")
                        ) {
                            throw Exception(
                                "Admin has not approved and locked your working location."
                            )
                        }

                        val distance = distanceMeters(
                            location.latitude,
                            location.longitude,
                            work.getDouble("latitude"),
                            work.getDouble("longitude")
                        )

                        if (distance > geofenceMeters) {
                            throw Exception(
                                "Punch rejected. Distance is ${distance.toInt()} m; limit is 100 m."
                            )
                        }

                        if (location.accuracy > 100f) {
                            throw Exception(
                                "GPS accuracy is too low. Try again outdoors."
                            )
                        }

                        val punchType = if (isPunchIn) "punch_in" else "punch_out"
                        val selfiePath = uploadSelfie(bitmap, punchType)

                        if (isPunchIn) {
                            val body = JSONObject().apply {
                                put("employee_id", employeeId)
                                put("work_date", dateToday)
                                put("check_in", dateTimeNow)
                                put("check_in_latitude", location.latitude)
                                put("check_in_longitude", location.longitude)
                                put("check_in_accuracy_meters", location.accuracy.toDouble())
                                put("check_in_location_verified", true)
                                put("check_in_selfie_path", selfiePath)
                            }

                            apiRequest(
                                "/rest/v1/attendance",
                                "POST",
                                body
                            )

                        } else {
                            if (attendanceId.isBlank()) {
                                throw Exception(
                                    "Attendance record not found. Refresh attendance."
                                )
                            }

                            val body = JSONObject().apply {
                                put("check_out", dateTimeNow)
                                put("check_out_latitude", location.latitude)
                                put("check_out_longitude", location.longitude)
                                put("check_out_accuracy_meters", location.accuracy.toDouble())
                                put("check_out_location_verified", true)
                                put("check_out_selfie_path", selfiePath)
                            }

                            apiRequest(
                                "/rest/v1/attendance?id=eq.${encode(attendanceId)}",
                                "PATCH",
                                body
                            )
                        }
                    }

                    selfieBitmap = null

                    message = if (isPunchIn) {
                        "Punch In saved successfully."
                    } else {
                        "Punch Out saved successfully."
                    }

                    loadAttendance()

                } catch (e: Exception) {
                    message = "Attendance error: ${e.message}"
                }
            }
        }
    }

    private fun uploadSelfie(bitmap: Bitmap, punchType: String): String {
        val timestamp = System.currentTimeMillis()

        val path = "$employeeId/$dateToday/${punchType}_$timestamp.jpg"

        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)

        val bytes = output.toByteArray()

        val encodedPath = path.split("/")
            .joinToString("/") { encode(it) }

        val connection = URL(
            "$supabaseUrl/storage/v1/object/$selfieBucket/$encodedPath"
        ).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 30000
            connection.readTimeout = 30000
            connection.doOutput = true

            connection.setRequestProperty("apikey", supabaseKey)
            connection.setRequestProperty("Authorization", "Bearer $accessToken")
            connection.setRequestProperty("Content-Type", "image/jpeg")
            connection.setRequestProperty("x-upsert", "false")

            connection.outputStream.use {
                it.write(bytes)
            }

            val code = connection.responseCode

            if (code !in 200..299) {
                val error = connection.errorStream
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    .orEmpty()

                throw Exception("Selfie upload failed ($code): $error")
            }

            return path

        } finally {
            connection.disconnect()
        }
    }

    // ---------------------------------------------------------
    // LEAD ASSIGNMENTS
    // ---------------------------------------------------------

    private fun loadAssignedLeads() {
        if (employeeId.isBlank()) return

        lifecycleScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val assignments = apiGetArray(
                        "/rest/v1/lead_assignments" +
                            "?select=lead_id" +
                            "&employee_id=eq.${encode(employeeId)}" +
                            "&is_active=eq.true",
                        accessToken
                    )

                    if (assignments.length() == 0) {
                        return@withContext emptyList()
                    }

                    val ids = mutableListOf<String>()

                    for (i in 0 until assignments.length()) {
                        val id = assignments.getJSONObject(i)
                            .optString("lead_id")

                        if (id.isNotBlank()) {
                            ids.add(id)
                        }
                    }

                    if (ids.isEmpty()) {
                        return@withContext emptyList()
                    }

                    val idFilter = ids.joinToString(",") {
                        encode(it)
                    }

                    val leadRows = apiGetArray(
                        "/rest/v1/leads" +
                            "?select=id,customer_name,mobile,city,loan_type,loan_amount,status" +
                            "&id=in.($idFilter)" +
                            "&limit=200",
                        accessToken
                    )

                    val result = mutableListOf<LeadItem>()

                    for (i in 0 until leadRows.length()) {
                        val row = leadRows.getJSONObject(i)

                        result.add(
                            LeadItem(
                                id = row.optString("id"),
                                name = row.optString("customer_name"),
                                mobile = row.optString("mobile"),
                                city = row.optString("city"),
                                loanType = row.optString("loan_type"),
                                amount = row.optString("loan_amount"),
                                status = row.optString("status")
                            )
                        )
                    }

                    result
                }

                leads = loaded

                if (selectedLead == null && loaded.isNotEmpty()) {
                    selectedLead = loaded.first()
                }

                if (loaded.isEmpty()) {
                    message = "No active leads assigned."
                }

            } catch (e: Exception) {
                message = "Lead error: ${e.message}"
            }
        }
    }

    // ---------------------------------------------------------
    // SIM AND CALLING
    // ---------------------------------------------------------

    private fun loadSimOptions() {
        try {
            val telecom = getSystemService(TELECOM_SERVICE) as TelecomManager

            simAccounts = telecom.callCapablePhoneAccounts

            val labels = mutableListOf("Default SIM")

            simAccounts.forEachIndexed { index, account ->
                val label = telecom.getPhoneAccount(account)
                    ?.label
                    ?.toString()
                    ?: "SIM ${index + 1}"

                labels.add(label)
            }

            simLabels = labels

            if (selectedSimIndex >= labels.size) {
                selectedSimIndex = 0
            }

        } catch (e: Exception) {
            simLabels = listOf("Default SIM")
            selectedSimIndex = 0
            message = "SIM selection unavailable: ${e.message}"
        }
    }

    private fun makeCustomerCall() {
        val lead = selectedLead

        if (lead == null || lead.mobile.isBlank()) {
            message = "Pehle Leads tab se customer select karein."
            return
        }

        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CALL_PHONE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.CALL_PHONE),
                103
            )
            return
        }

        try {
            val telecom = getSystemService(TELECOM_SERVICE) as TelecomManager
            val extras = Bundle()

            val account = if (selectedSimIndex > 0) {
                simAccounts.getOrNull(selectedSimIndex - 1)
            } else {
                null
            }

            account?.let {
                extras.putParcelable(
                    TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE,
                    it
                )
            }

            telecom.placeCall(
                Uri.parse("tel:${lead.mobile.trim()}"),
                extras
            )

            message = "Calling ${lead.name} (${lead.mobile})"

        } catch (e: Exception) {
            message = "Call error: ${e.message}"
        }
    }

    // ---------------------------------------------------------
    // CALL DISPOSITION AND CALL LOGS
    // ---------------------------------------------------------

    private fun saveCallDisposition() {
        val lead = selectedLead

        if (lead == null) {
            message = "Pehle customer select karein."
            return
        }

        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val body = JSONObject().apply {
                        put("lead_id", lead.id)
                        put("employee_id", employeeId)
                        put("call_status", disposition)
                        put("remarks", remarks.trim())
                        put("duration_seconds", 0)
                        put("called_at", dateTimeNow)
                    }

                    apiRequest(
                        "/rest/v1/call_logs",
                        "POST",
                        body
                    )
                }

                remarks = ""
                message = "Call disposition saved."
                loadCallLogs()

            } catch (e: Exception) {
                message = "Call log error: ${e.message}"
            }
        }
    }

    private fun loadCallLogs() {
        if (employeeId.isBlank()) return

        lifecycleScope.launch {
            try {
                val rows = withContext(Dispatchers.IO) {
                    apiGetArray(
                        "/rest/v1/call_logs" +
                            "?select=id,lead_id,call_status,remarks,duration_seconds,called_at" +
                            "&employee_id=eq.${encode(employeeId)}" +
                            "&order=called_at.desc" +
                            "&limit=500",
                        accessToken
                    )
                }

                callLogs = rows
                callCount = rows.length()

                var callbacks = 0

                for (i in 0 until rows.length()) {
                    val item = rows.optJSONObject(i) ?: continue

                    if (
                        item.optString("call_status")
                            .equals("Call Back", true)
                    ) {
                        callbacks++
                    }
                }

                todayCallBackCount = callbacks

            } catch (e: Exception) {
                message = "Call history error: ${e.message}"
            }
        }
    }

    // ---------------------------------------------------------
    // SUPABASE HTTP
    // ---------------------------------------------------------

    private fun apiRequest(
        path: String,
        method: String,
        body: JSONObject? = null,
        token: String = accessToken
    ): String {
        val connection = URL(supabaseUrl + path)
            .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = method
            connection.connectTimeout = 25000
            connection.readTimeout = 25000

            connection.setRequestProperty("apikey", supabaseKey)

            if (token.isNotBlank()) {
                connection.setRequestProperty(
                    "Authorization",
                    "Bearer $token"
                )
            }

            connection.setRequestProperty(
                "Content-Type",
                "application/json"
            )

            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            connection.setRequestProperty(
                "Prefer",
                "return=representation"
            )

            if (body != null) {
                connection.doOutput = true

                connection.outputStream.use {
                    it.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }

            val code = connection.responseCode

            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()

            if (code !in 200..299) {
                throw Exception("Supabase HTTP $code: $response")
            }

            return response

        } finally {
            connection.disconnect()
        }
    }

    private fun apiGetArray(path: String, token: String): JSONArray {
        return JSONArray(
            apiRequest(path, "GET", null, token)
        )
    }

    private fun encode(value: String): String {
        return URLEncoder.encode(value, "UTF-8")
    }
}
