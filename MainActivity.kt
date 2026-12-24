package com.primemoneyloan.employee

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.pow

private val Navy = Color(0xFF13264A)
private val Blue = Color(0xFF2864DC)
private val Pale = Color(0xFFF3F6FC)
private val Teal = Color(0xFF0D9488)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PrimeLoanApp() }
    }
}

@Composable
fun PrimeLoanApp() {
    var token by remember { mutableStateOf<String?>(null) }
    var employeeName by remember { mutableStateOf("") }
    MaterialTheme(colorScheme = lightColorScheme(primary = Blue, secondary = Teal, background = Pale)) {
        if (token == null) LoginScreen(
            onLogin = { t, name -> token = t; employeeName = name }
        ) else MainShell(employeeName, onLogout = { token = null; employeeName = "" })
    }
}

@Composable
fun LoginScreen(onLogin: (String, String) -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Navy, Blue))).padding(22.dp), contentAlignment = Alignment.Center) {
        Card(shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("PRIME MONEY LOAN", color = Navy, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                Text("Employee App", color = Blue, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(email, { email = it }, label = { Text("Registered email") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, modifier = Modifier.fillMaxWidth(), visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(), trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) { Icon(if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility, null) }
                })
                if (error.isNotBlank()) Text(error, color = Color(0xFFB42318), fontSize = 13.sp)
                Button(onClick = {
                    if (email.isBlank() || password.isBlank()) { error = "Email aur password enter karein."; return@Button }
                    busy = true; error = ""
                    scope.launch {
                        try {
                            val result = withContext(Dispatchers.IO) { supabaseLogin(email.trim(), password) }
                            onLogin(result.first, result.second)
                        } catch (e: Exception) { error = e.message ?: "Login failed." }
                        finally { busy = false }
                    }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp) else Text("SIGN IN")
                }
                Text("Only active Employee accounts are allowed.", color = Color.Gray, fontSize = 12.sp)
            }
        }
    }
}

private fun supabaseLogin(email: String, password: String): Pair<String, String> {
    if (BuildConfig.SUPABASE_ANON_KEY == "ADD_SUPABASE_PUBLISHABLE_KEY") error("GitHub Secret SUPABASE_ANON_KEY set nahi hai.")
    val auth = JSONObject(request(
        "${BuildConfig.SUPABASE_URL}/auth/v1/token?grant_type=password",
        "POST", JSONObject().put("email", email).put("password", password).toString(), null
    ))
    val access = auth.getString("access_token")
    val userId = auth.getJSONObject("user").getString("id")
    val profileUrl = "${BuildConfig.SUPABASE_URL}/rest/v1/profiles?id=eq.${URLEncoder.encode(userId, "UTF-8")}&select=id,full_name,role,active"
    val profileResponse = request(profileUrl, "GET", null, access)
    val arr = JSONArray(profileResponse)
    if (arr.length() == 0) error("Employee profile nahi mila. Admin se contact karein.")
    val profile = arr.getJSONObject(0)
    if (profile.optString("role") != "employee") error("Sirf Employee account login kar sakta hai.")
    if (!profile.optBoolean("active", false)) error("Aapka account inactive hai. Admin se contact karein.")
    return access to profile.optString("full_name", "Employee")
}

private fun request(url: String, method: String, body: String?, bearer: String?): String {
    val conn = (URL(url).openConnection() as HttpURLConnection)
    conn.requestMethod = method
    conn.connectTimeout = 15000
    conn.readTimeout = 15000
    conn.setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
    conn.setRequestProperty("Content-Type", "application/json")
    if (bearer != null) conn.setRequestProperty("Authorization", "Bearer $bearer")
    if (body != null) { conn.doOutput = true; conn.outputStream.use { it.write(body.toByteArray()) } }
    val code = conn.responseCode
    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
    val response = stream.bufferedReader().use { it.readText() }
    conn.disconnect()
    if (code !in 200..299) {
        val msg = try { JSONObject(response).optString("message", JSONObject(response).optString("msg", response)) } catch (_: Exception) { response }
        error(msg.ifBlank { "Server error: $code" })
    }
    return response
}

private enum class Tab(val label: String) { HOME("Home"), DIALER("Dialer"), LEADS("Leads"), FOLLOWUP("Follow-up"), PROFILE("Profile") }

@Composable
fun MainShell(employeeName: String, onLogout: () -> Unit) {
    var selected by remember { mutableStateOf(Tab.HOME) }
    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                Tab.values().forEach { tab ->
                    NavigationBarItem(selected == tab, onClick = { selected = tab }, icon = {
                        Icon(when(tab) {
                            Tab.HOME -> Icons.Default.Home
                            Tab.DIALER -> Icons.Default.Call
                            Tab.LEADS -> Icons.Default.People
                            Tab.FOLLOWUP -> Icons.Default.Event
                            Tab.PROFILE -> Icons.Default.Person
                        }, null)
                    }, label = { Text(tab.label, fontSize = 10.sp) })
                }
            }
        },
        containerColor = Pale
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (selected) {
                Tab.HOME -> HomeScreen(employeeName, onOpen = { selected = it })
                Tab.DIALER -> DialerScreen()
                Tab.LEADS -> LeadsScreen()
                Tab.FOLLOWUP -> FollowUpScreen()
                Tab.PROFILE -> ProfileScreen(employeeName, onLogout)
            }
        }
    }
}

@Composable
fun Page(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Pale).padding(16.dp)) {
        Text(title, color = Navy, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        if (subtitle != null) Text(subtitle, color = Color.Gray, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@Composable
fun InfoCard(title: String, value: String, note: String = "", color: Color = Blue) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.Gray, fontSize = 12.sp)
                Text(value, color = Navy, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                if (note.isNotBlank()) Text(note, color = Color.Gray, fontSize = 11.sp)
            }
            Box(Modifier.size(10.dp).background(color, RoundedCornerShape(50)))
        }
    }
}

@Composable
fun HomeScreen(name: String, onOpen: (Tab) -> Unit) {
    Page("Hello, $name 👋", "Prime Money Loan • Employee Dashboard") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { InfoCard("Today's calls", "0", "Call data integration pending") }
            Box(Modifier.weight(1f)) { InfoCard("Talk time", "0 min", "Today's total") }
        }
        InfoCard("Monthly target", "0%", "Live target data will appear after CRM integration.", Teal)
        Text("Quick Actions", color = Navy, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onOpen(Tab.DIALER) }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Call, null); Spacer(Modifier.width(5.dp)); Text("Dialer") }
            OutlinedButton(onClick = { onOpen(Tab.LEADS) }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.People, null); Spacer(Modifier.width(5.dp)); Text("My Leads") }
        }
        OutlinedButton(onClick = { onOpen(Tab.FOLLOWUP) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Notifications, null); Text("  Open Follow-ups") }
        Text("Tools & Performance", color = Navy, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        EmiCalculator()
        InfoCard("Leaderboard prize pool", "₹17,000", "1st ₹10,000 • 2nd ₹5,000 • 3rd ₹2,000", Teal)
        Text("Attendance, GPS, live targets, rewards and leaderboard ranking will connect with the company backend.", color = Color.Gray, fontSize = 11.sp)
    }
}

@Composable
fun DialerScreen() {
    var phone by remember { mutableStateOf("") }
    var remark by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Select your calling SIM once. It will be saved on this phone.") }
    var outcome by remember { mutableStateOf("Connected") }
    var simOptions by remember { mutableStateOf<List<Pair<PhoneAccountHandle, String>>>(emptyList()) }
    var selectedSimKey by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val telecom = remember { context.getSystemService(TelecomManager::class.java) }
    val prefs = remember { context.getSharedPreferences("pml_dialer", android.content.Context.MODE_PRIVATE) }
    fun keyOf(handle: PhoneAccountHandle): String = handle.componentName.flattenToString() + "|" + handle.id
    fun loadSims() {
        try {
            val handles = telecom?.callCapablePhoneAccounts.orEmpty()
            simOptions = handles.mapIndexed { index, handle ->
                val label = try { telecom?.getPhoneAccount(handle)?.label?.toString()?.takeIf { it.isNotBlank() } } catch (_: Exception) { null }
                handle to (label ?: "SIM ${index + 1}")
            }
            val saved = prefs.getString("selected_phone_account", "") ?: ""
            selectedSimKey = if (simOptions.any { keyOf(it.first) == saved }) saved else ""
            if (selectedSimKey.isBlank() && simOptions.size == 1) {
                selectedSimKey = keyOf(simOptions.first().first)
                prefs.edit().putString("selected_phone_account", selectedSimKey).apply()
            }
            if (simOptions.isEmpty()) status = "Active calling SIM not detected. Check SIM settings and reopen the app."
            else if (selectedSimKey.isBlank()) status = "Please select the SIM for outgoing calls."
        } catch (e: Exception) {
            status = "SIM list load nahi hui: ${e.message ?: "device error"}"
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) placeSelectedCall(context, telecom, simOptions, selectedSimKey, phone) { status = it }
        else status = "Calling permission allow karein, tab selected SIM se call ho payegi."
    }
    LaunchedEffect(Unit) { loadSims() }
    val selectedLabel = simOptions.firstOrNull { keyOf(it.first) == selectedSimKey }?.second ?: "Choose calling SIM"
    Page("Smart Dialer", "Your selected SIM is saved for future calls.") {
        OutlinedTextField(phone, { phone = it.filter { c -> c.isDigit() || c == '+' }.take(15) }, label = { Text("Customer mobile number") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
        Box {
            OutlinedButton(onClick = { if (simOptions.isEmpty()) loadSims() else menuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.SimCard, null)
                Text("  $selectedLabel")
                Spacer(Modifier.weight(1f))
                Icon(Icons.Default.ArrowDropDown, null)
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                simOptions.forEachIndexed { index, option ->
                    DropdownMenuItem(text = { Text("${option.second} (SIM ${index + 1})") }, onClick = {
                        selectedSimKey = keyOf(option.first)
                        prefs.edit().putString("selected_phone_account", selectedSimKey).apply()
                        menuExpanded = false
                        status = "${option.second} saved. Future calls will use this SIM."
                    })
                }
            }
        }
        OutlinedButton(onClick = { loadSims(); menuExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text("Refresh / Change SIM") }
        Button(onClick = {
            val digits = phone.filter { it.isDigit() }
            when {
                digits.length < 10 -> status = "Valid mobile number enter karein."
                selectedSimKey.isBlank() -> { status = "Pehle calling SIM select karein."; menuExpanded = simOptions.isNotEmpty() }
                ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED -> permissionLauncher.launch(Manifest.permission.CALL_PHONE)
                else -> placeSelectedCall(context, telecom, simOptions, selectedSimKey, phone) { status = it }
            }
        }, modifier = Modifier.fillMaxWidth().height(50.dp)) { Icon(Icons.Default.Call, null); Text("  Call using selected SIM") }
        Text("Call outcome", color = Navy, fontWeight = FontWeight.Bold)
        listOf("Connected", "Not Connected", "Busy", "Switched Off", "Call Back", "Not Interested").forEach {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = outcome == it, onClick = { outcome = it })
                Text(it)
            }
        }
        OutlinedTextField(remark, { remark = it }, label = { Text("Call remarks (local draft)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        Button(onClick = { status = "Outcome selected: $outcome. Save to CRM integration pending." }, modifier = Modifier.fillMaxWidth()) { Text("Save Call Note") }
        Text(status, color = Teal, fontSize = 12.sp)
        Text("SIM selection is stored on this device. Actual SIM availability and carrier labels depend on Android and the handset.", color = Color.Gray, fontSize = 11.sp)
    }
}

private fun placeSelectedCall(
    context: android.content.Context,
    telecom: TelecomManager?,
    options: List<Pair<PhoneAccountHandle, String>>,
    selectedKey: String,
    phone: String,
    report: (String) -> Unit
) {
    try {
        val handle = options.firstOrNull { it.first.componentName.flattenToString() + "|" + it.first.id == selectedKey }?.first
        if (handle == null) { report("Selected SIM available nahi hai. SIM dobara select karein."); return }
        val extras = Bundle().apply { putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle) }
        telecom?.placeCall(Uri.fromParts("tel", phone, null), extras)
            ?: run { report("Is device par Telecom service available nahi hai."); return }
        report("Call request sent using selected SIM.")
    } catch (e: SecurityException) {
        report("Calling permission allow karein: ${e.message ?: "permission denied"}")
    } catch (e: Exception) {
        report("Selected SIM se call nahi ho payi: ${e.message ?: "device error"}")
    }
}

@Composable
fun LeadsScreen() {
    var search by remember { mutableStateOf("") }
    Page("My Leads", "Assigned lead list will load after CRM API/RLS integration.") {
        OutlinedTextField(search, { search = it }, label = { Text("Search name / mobile / lead ID") }, modifier = Modifier.fillMaxWidth(), leadingIcon = { Icon(Icons.Default.Search, null) })
        InfoCard("Assigned leads", "—", "Live Supabase lead query not connected in this build.")
        Text("Lead profile fields planned", color = Navy, fontWeight = FontWeight.Bold)
        listOf("Customer name & mobile", "Loan requirement and amount", "Company, salary and work profile", "CIBIL / existing EMI / obligations", "Bank, login and disbursement status", "Documents and call timeline").forEach { FeatureRow(it) }
    }
}

@Composable
fun FollowUpScreen() {
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    Page("Follow-up", "Reminder workspace") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { InfoCard("Due today", "0") }
            Box(Modifier.weight(1f)) { InfoCard("Overdue", "0", color = Color(0xFFE58A28)) }
        }
        OutlinedTextField(note, { note = it }, label = { Text("Follow-up note") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(date, { date = it }, label = { Text("Date / time (e.g. 23 Dec, 11:30 AM)") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { if (note.isBlank() || date.isBlank()) note = "Please enter note and date/time." else note = "Reminder draft saved locally: $date" }, modifier = Modifier.fillMaxWidth()) { Text("Create Reminder Draft") }
        Text("Due, overdue, upcoming, completed lists and push notifications will sync after CRM follow-up API integration.", color = Color.Gray, fontSize = 11.sp)
    }
}

@Composable
fun ProfileScreen(name: String, onLogout: () -> Unit) {
    Page("My Profile", "Employee account") {
        InfoCard("Employee name", name, "Authenticated using Supabase")
        FeatureRow("Attendance and work status")
        FeatureRow("Salary and incentive details")
        FeatureRow("Monthly performance and rewards")
        FeatureRow("Leaderboard rank")
        FeatureRow("Notification and device settings")
        FeatureRow("Help and support")
        Text("These account details are not yet fetched from CRM.", color = Color.Gray, fontSize = 11.sp)
        Button(onClick = onLogout, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB42318)), modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Logout, null); Text("  Logout") }
    }
}

@Composable
fun FeatureRow(text: String) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.CheckCircle, null, tint = Teal, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, color = Navy, fontSize = 13.sp)
        }
    }
}

@Composable
fun EmiCalculator() {
    var amount by remember { mutableStateOf("500000") }
    var rate by remember { mutableStateOf("12") }
    var years by remember { mutableStateOf("5") }
    val p = amount.toDoubleOrNull() ?: 0.0
    val annual = rate.toDoubleOrNull() ?: 0.0
    val months = ((years.toDoubleOrNull() ?: 0.0) * 12).toInt()
    val monthlyRate = annual / 1200.0
    val emi = if (p <= 0 || months <= 0 || annual < 0) 0.0 else if (monthlyRate == 0.0) p / months else {
        val factor = (1 + monthlyRate).pow(months)
        p * monthlyRate * factor / (factor - 1)
    }
    val total = emi * months
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("EMI Calculator", color = Navy, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("Loan amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(rate, { rate = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Interest % p.a.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                OutlinedTextField(years, { years = it.filter(Char::isDigit) }, label = { Text("Years") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            }
            Divider()
            Text("Monthly EMI: ₹${"%,.0f".format(emi)}", color = Blue, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text("Total interest: ₹${"%,.0f".format((total - p).coerceAtLeast(0.0))}", color = Navy, fontSize = 13.sp)
            Text("Total repayment: ₹${"%,.0f".format(total)}", color = Navy, fontSize = 13.sp)
        }
    }
}
