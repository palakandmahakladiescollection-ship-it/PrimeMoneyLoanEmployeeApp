package com.primemoneyloan.employee

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.telecom.TelecomManager
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity(), LocationListener {

    private val executor = Executors.newSingleThreadExecutor()
    private val prefs by lazy {
        getSharedPreferences("prime_money_loan", Context.MODE_PRIVATE)
    }

    private var accessToken = ""
    private var employeeId = ""
    private var employeeName = ""
    private var currentLeadId = ""
    private var currentLeadMobile = ""
    private var currentLocation: Location? = null
    private var selfieBitmap: Bitmap? = null
    private var attendanceId = ""
    private var checkInTime = ""
    private var checkOutTime = ""
    private var selectedSim: android.telecom.PhoneAccountHandle? = null

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var locationText: TextView
    private lateinit var attendanceText: TextView
    private lateinit var leadText: TextView
    private lateinit var simSpinner: Spinner
    private lateinit var dispositionSpinner: Spinner
    private lateinit var remarksInput: EditText

    private val supabaseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val supabaseKey = BuildConfig.SUPABASE_ANON_KEY

    companion object {
        private const val REQ_LOCATION = 101
        private const val REQ_CAMERA = 102
        private const val REQ_CALL = 103
        private const val GEOFENCE_METERS = 100f
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (supabaseUrl.isBlank() || supabaseKey.isBlank()) {
            showMessageScreen(
                "Configuration missing",
                "SUPABASE_URL aur SUPABASE_ANON_KEY GitHub Actions environment variables mein set karein."
            )
            return
        }

        showLoginScreen()
    }

    // ---------------------------------------------------------
    // UI HELPERS
    // ---------------------------------------------------------

    private fun makeRoot() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 18, 20, 18)
            setBackgroundColor(0xFFF4F6FA.toInt())
        }

        val scroll = ScrollView(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 24)
        }

        scroll.addView(content)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        setContentView(root)
    }

    private fun addText(
        parent: LinearLayout,
        value: String,
        size: Float = 16f,
        bold: Boolean = false
    ): TextView {
        val view = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(0xFF172033.toInt())
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, 8, 0, 8)
        }
        parent.addView(view)
        return view
    }

    private fun addButton(
        parent: LinearLayout,
        value: String,
        action: () -> Unit
    ): Button {
        val button = Button(this).apply {
            text = value
            isAllCaps = false
            setOnClickListener { action() }
        }
        parent.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 8
            }
        )
        return button
    }

    private fun addInput(
        parent: LinearLayout,
        hintText: String,
        password: Boolean = false
    ): EditText {
        val input = EditText(this).apply {
            hint = hintText
            textSize = 15f
            if (password) {
                inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
        }
        parent.addView(input)
        return input
    }

    private fun showMessageScreen(title: String, message: String) {
        makeRoot()
        addText(content, title, 23f, true)
        addText(content, message)
    }

    private fun showLoading(message: String) {
        runOnUiThread {
            statusText.text = message
        }
    }

    // ---------------------------------------------------------
    // LOGIN
    // ---------------------------------------------------------

    private fun showLoginScreen() {
        makeRoot()

        addText(content, "PRIME MONEY LOAN", 25f, true)
        addText(content, "Employee Login", 18f, true)

        val emailInput = addInput(content, "Registered email")
        val passwordInput = addInput(content, "Password", true)

        statusText = addText(content, "")

        addButton(content, "LOGIN") {
            val email = emailInput.text.toString().trim()
            val password = passwordInput.text.toString()

            if (email.isBlank() || password.isBlank()) {
                statusText.text = "Email aur password enter karein."
                return@addButton
            }

            statusText.text = "Logging in..."

            executor.execute {
                try {
                    val authBody = JSONObject().apply {
                        put("email", email)
                        put("password", password)
                    }

                    val authResult = apiRequest(
                        "/auth/v1/token?grant_type=password",
                        "POST",
                        authBody
                    )

                    val token = authResult.optString("access_token")
                    val userId = authResult.optJSONObject("user")
                        ?.optString("id").orEmpty()

                    if (token.isBlank() || userId.isBlank()) {
                        throw Exception("Login failed. Please check your credentials.")
                    }

                    val profileArray = apiGetArray(
                        "/rest/v1/profiles?select=id,full_name,role,active&id=eq.$userId",
                        token
                    )

                    if (profileArray.length() == 0) {
                        throw Exception("Employee profile not found.")
                    }

                    val profile = profileArray.getJSONObject(0)
                    val role = profile.optString("role").lowercase()
                    val active = profile.optBoolean("active", false)

                    if (role != "employee" || !active) {
                        throw Exception("Only active employee accounts can login.")
                    }

                    accessToken = token
                    employeeId = userId
                    employeeName = profile.optString("full_name", "Employee")

                    runOnUiThread {
                        showHomeScreen()
                        loadAttendance()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        statusText.text = e.message ?: "Login failed."
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------
    // MAIN NAVIGATION
    // ---------------------------------------------------------

    private fun showHomeScreen() {
        makeRoot()

        addText(content, "PRIME MONEY LOAN", 23f, true)
        addText(content, "Welcome, $employeeName", 17f, true)

        statusText = addText(content, "")

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val homeButton = Button(this).apply {
            text = "HOME"
            isAllCaps = false
            setOnClickListener { showHomeContent() }
        }

        val dialerButton = Button(this).apply {
            text = "AUTO DIALER"
            isAllCaps = false
            setOnClickListener { showDialerScreen() }
        }

        nav.addView(homeButton, LinearLayout.LayoutParams(0, -2, 1f))
        nav.addView(dialerButton, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(nav)

        addButton(content, "LOGOUT") {
            accessToken = ""
            employeeId = ""
            employeeName = ""
            showLoginScreen()
        }

        addViewDivider(content)
        showHomeContent()
    }

    private fun addViewDivider(parent: LinearLayout) {
        val divider = View(this).apply {
            setBackgroundColor(0xFFD8DEE9.toInt())
        }
        parent.addView(
            divider,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                1
            )
        )
    }

    // ---------------------------------------------------------
    // HOME / ATTENDANCE
    // ---------------------------------------------------------

    private fun showHomeContent() {
        content.removeViews(4, content.childCount - 4)

        addText(content, "HOME", 21f, true)
        addText(content, "Attendance", 18f, true)

        attendanceText = addText(content, "Loading attendance...")
        locationText = addText(content, "Working location: Not registered")

        addButton(content, "REGISTER WORK LOCATION") {
            requestLocationForRegistration()
        }

        addButton(content, "REFRESH CURRENT LOCATION") {
            requestCurrentLocation()
        }

        addText(content, "Live selfie verification", 17f, true)
        addButton(content, "OPEN CAMERA — TAKE LIVE SELFIE") {
            openCamera()
        }

        addButton(content, "PUNCH IN") {
            punchAttendance(true)
        }

        addButton(content, "PUNCH OUT") {
            punchAttendance(false)
        }

        addText(
            content,
            "Location rule: registered location se 100 meters ke andar hona zaroori hai."
        )
        addText(
            content,
            "Note: Location abhi is device par save hoti hai. Admin approval aur secure server-side location lock Supabase update ke baad enable hoga."
        )
    }

    private fun loadAttendance() {
        executor.execute {
            try {
                val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

                val rows = apiGetArray(
                    "/rest/v1/attendance?select=id,work_date,check_in,check_out" +
                        "&employee_id=eq.$employeeId&work_date=eq.$today",
                    accessToken
                )

                if (rows.length() > 0) {
                    val row = rows.getJSONObject(0)
                    attendanceId = row.optString("id")
                    checkInTime = row.optString("check_in")
                    checkOutTime = row.optString("check_out")
                } else {
                    attendanceId = ""
                    checkInTime = ""
                    checkOutTime = ""
                }

                runOnUiThread { updateAttendanceDisplay() }
            } catch (e: Exception) {
                runOnUiThread {
                    attendanceText.text = "Attendance load error: ${e.message}"
                }
            }
        }
    }

    private fun updateAttendanceDisplay() {
        val registered = prefs.contains(locationKey("lat"))
        val locationStatus = if (registered) "Registered on this device" else "Not registered"

        locationText.text = "Working location: $locationStatus"

        attendanceText.text = buildString {
            append("Date: ")
            append(SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date()))
            append("\nPunch In: ")
            append(if (checkInTime.isBlank() || checkInTime == "null") "--" else checkInTime)
            append("\nPunch Out: ")
            append(if (checkOutTime.isBlank() || checkOutTime == "null") "--" else checkOutTime)
            append("\nStatus: ")
            append(
                when {
                    checkOutTime.isNotBlank() && checkOutTime != "null" -> "Attendance Completed"
                    checkInTime.isNotBlank() && checkInTime != "null" -> "Checked In"
                    else -> "Not Checked In"
                }
            )
        }
    }

    private fun locationKey(name: String): String = "${employeeId}_work_$name"

    private fun requestLocationForRegistration() {
        if (!hasLocationPermission()) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                REQ_LOCATION
            )
            return
        }

        getFreshLocation { location ->
            if (location == null) {
                statusText.text = "GPS location nahi mil paayi. Location/GPS ON karein."
                return@getFreshLocation
            }

            prefs.edit()
                .putString(locationKey("lat"), location.latitude.toString())
                .putString(locationKey("lon"), location.longitude.toString())
                .apply()

            currentLocation = location

            locationText.text =
                "Working location registered on this device.\n" +
                "Latitude: ${location.latitude}\nLongitude: ${location.longitude}"

            statusText.text =
                "Location saved. Admin approval integration Supabase update ke baad enable hogi."
        }
    }

    private fun requestCurrentLocation() {
        if (!hasLocationPermission()) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                REQ_LOCATION
            )
            return
        }

        getFreshLocation { location ->
            if (location == null) {
                statusText.text = "Current location unavailable."
                return@getFreshLocation
            }

            currentLocation = location
            val distance = distanceFromRegisteredLocation(location)

            locationText.text = if (distance == null) {
                "Working location is not registered."
            } else {
                "Current GPS location received.\nDistance from work location: ${distance.toInt()} meters."
            }

            statusText.text = if (distance != null && distance <= GEOFENCE_METERS) {
                "You are inside the 100-meter work location area."
            } else {
                "You are outside the allowed 100-meter area."
            }
        }
    }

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

    private fun getFreshLocation(callback: (Location?) -> Unit) {
        try {
            val manager = getSystemService(LOCATION_SERVICE) as LocationManager

            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    try {
                        manager.removeUpdates(this)
                    } catch (_: Exception) {
                    }

                    currentLocation = location
                    callback(location)
                }

                @Deprecated("Deprecated by Android")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {
                    callback(null)
                }
            }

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

            val last = manager.getLastKnownLocation(provider)
            if (last != null && System.currentTimeMillis() - last.time < 30_000) {
                currentLocation = last
                callback(last)
                return
            }

            manager.requestLocationUpdates(provider, 0L, 0f, listener)

        } catch (e: SecurityException) {
            callback(null)
        } catch (e: Exception) {
            callback(null)
        }
    }

    private fun distanceFromRegisteredLocation(location: Location): Float? {
        val lat = prefs.getString(locationKey("lat"), null)?.toDoubleOrNull()
            ?: return null
        val lon = prefs.getString(locationKey("lon"), null)?.toDoubleOrNull()
            ?: return null

        val registered = Location("registered").apply {
            latitude = lat
            longitude = lon
        }

        return location.distanceTo(registered)
    }

    // ---------------------------------------------------------
    // CAMERA SELFIE — CAMERA ONLY, NO GALLERY PICKER
    // ---------------------------------------------------------

    private fun openCamera() {
        try {
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            if (intent.resolveActivity(packageManager) == null) {
                statusText.text = "Camera app not available."
                return
            }
            startActivityForResult(intent, REQ_CAMERA)
        } catch (e: Exception) {
            statusText.text = "Camera open nahi ho paaya: ${e.message}"
        }
    }

    // ---------------------------------------------------------
    // ATTENDANCE PUNCH
    // ---------------------------------------------------------

    private fun punchAttendance(isPunchIn: Boolean) {
        if (prefs.getString(locationKey("lat"), null).isNullOrBlank()) {
            statusText.text = "Pehle work location register karein."
            return
        }

        if (selfieBitmap == null) {
            statusText.text = "Punch se pehle camera se live selfie lein."
            return
        }

        if (!hasLocationPermission()) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                REQ_LOCATION
            )
            return
        }

        statusText.text = "Checking GPS location..."

        getFreshLocation { location ->
            if (location == null) {
                statusText.text = "GPS verification failed. Punch not saved."
                return@getFreshLocation
            }

            val distance = distanceFromRegisteredLocation(location)
            if (distance == null || distance > GEOFENCE_METERS) {
                statusText.text = "Punch rejected. You must be within 100 meters of registered location."
                return@getFreshLocation
            }

            saveAttendancePunch(isPunchIn, location)
        }
    }

    private fun saveAttendancePunch(isPunchIn: Boolean) {
        executor.execute {
            try {
                val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val now = SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ssXXX",
                    Locale.US
                ).format(Date())

                if (isPunchIn) {
                    if (checkInTime.isNotBlank() && checkInTime != "null") {
                        throw Exception("Punch In already completed today.")
                    }

                    val body = JSONObject().apply {
                        put("employee_id", employeeId)
                        put("work_date", today)
                        put("check_in", now)
                    }

                    apiRequest(
                        "/rest/v1/attendance",
                        "POST",
                        body,
                        accessToken
                    )
                } else {
                    if (attendanceId.isBlank() || checkInTime.isBlank() || checkInTime == "null") {
                        throw Exception("Pehle Punch In karein.")
                    }

                    if (checkOutTime.isNotBlank() && checkOutTime != "null") {
                        throw Exception("Punch Out already completed.")
                    }

                    apiRequest(
                        "/rest/v1/attendance?id=eq.$attendanceId",
                        "PATCH",
                        JSONObject().put("check_out", now),
                        accessToken
                    )
                }

                runOnUiThread {
                    selfieBitmap = null
                    statusText.text = if (isPunchIn) {
                        "Punch In saved successfully."
                    } else {
                        "Punch Out saved successfully."
                    }
                    loadAttendance()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text = "Attendance error: ${e.message}"
                }
            }
        }
    }

    // ---------------------------------------------------------
    // AUTO DIALER
    // ---------------------------------------------------------

    private fun showDialerScreen() {
        content.removeViews(4, content.childCount - 4)

        addText(content, "AUTO DIALER", 21f, true)
        leadText = addText(content, "Load assigned leads to start.")

        addButton(content, "LOAD MY ASSIGNED LEADS") {
            loadAssignedLeads()
        }

        addText(content, "SIM Selection", 17f, true)
        simSpinner = Spinner(this)
        content.addView(simSpinner)
        loadSimOptions()

        addButton(content, "CALL CUSTOMER") {
            makeCustomerCall()
        }

        addText(content, "Call Disposition", 17f, true)

        val dispositions = arrayOf(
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

        dispositionSpinner = Spinner(this)
        dispositionSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            dispositions
        )
        content.addView(dispositionSpinner)

        remarksInput = addInput(content, "Call remarks / follow-up details")

        addButton(content, "SAVE CALL DISPOSITION") {
            saveCallDisposition()
        }

        addButton(content, "NEXT LEAD") {
            loadAssignedLeads()
        }
    }

    private fun loadAssignedLeads() {
        statusText.text = "Loading assigned leads..."

        executor.execute {
            try {
                val assignments = apiGetArray(
                    "/rest/v1/lead_assignments?select=lead_id" +
                        "&employee_id=eq.$employeeId&is_active=eq.true",
                    accessToken
                )

                if (assignments.length() == 0) {
                    throw Exception("No active leads assigned.")
                }

                val leadIds = mutableListOf<String>()
                for (i in 0 until assignments.length()) {
                    val id = assignments.getJSONObject(i).optString("lead_id")
                    if (id.isNotBlank()) leadIds.add(id)
                }

                if (leadIds.isEmpty()) throw Exception("No lead IDs found.")

                val idsFilter = leadIds.joinToString(",")
                val leads = apiGetArray(
                    "/rest/v1/leads?select=id,customer_name,mobile,city,loan_type,loan_amount,status" +
                        "&id=in.(${encode(idsFilter)})",
                    accessToken
                )

                if (leads.length() == 0) {
                    throw Exception("Assigned leads could not be loaded.")
                }

                val lead = leads.getJSONObject(0)
                currentLeadId = lead.optString("id")
                currentLeadMobile = lead.optString("mobile")

                val display = buildString {
                    append("Customer: ${lead.optString("customer_name")}")
                    append("\nMobile: $currentLeadMobile")
                    append("\nCity: ${lead.optString("city")}")
                    append("\nLoan Type: ${lead.optString("loan_type")}")
                    append("\nLoan Amount: ${lead.optString("loan_amount")}")
                    append("\nStatus: ${lead.optString("status")}")
                }

                runOnUiThread {
                    leadText.text = display
                    statusText.text = "Lead loaded."
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text = "Lead error: ${e.message}"
                }
            }
        }
    }

    private fun loadSimOptions() {
        try {
            val telecom = getSystemService(TELECOM_SERVICE) as TelecomManager
            val accounts = telecom.callCapablePhoneAccounts

            val labels = mutableListOf<String>()
            labels.add("Default SIM")

            accounts.forEachIndexed { index, account ->
                val label = telecom.getPhoneAccount(account)?.label?.toString()
                    ?: "SIM ${index + 1}"
                labels.add(label)
            }

            simSpinner.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                labels
            )

            simSpinner.onItemSelectedListener =
                object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {
                        selectedSim = null
                    }

                    override fun onItemSelected(
                        parent: android.widget.AdapterView<*>?,
                        view: View?,
                        position: Int,
                        id: Long
                    ) {
                        selectedSim = if (position == 0) null else accounts.getOrNull(position - 1)
                    }
                }

        } catch (e: Exception) {
            statusText.text = "SIM selection unavailable: ${e.message}"
        }
    }

    private fun makeCustomerCall() {
        if (currentLeadMobile.isBlank()) {
            statusText.text = "Pehle assigned lead load karein."
            return
        }

        try {
            val telecom = getSystemService(TELECOM_SERVICE) as TelecomManager
            val uri = Uri.parse("tel:${currentLeadMobile.trim()}")

            val extras = Bundle()
            if (selectedSim != null) {
                extras.putParcelable(
                    TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE,
                    selectedSim
                )
            }

            telecom.placeCall(uri, extras)
            statusText.text = "Calling $currentLeadMobile"
        } catch (e: SecurityException) {
            statusText.text = "Phone permission required."
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CALL_PHONE),
                REQ_CALL
            )
        } catch (e: Exception) {
            statusText.text = "Call failed: ${e.message}"
        }
    }

    private fun saveCallDisposition() {
        if (currentLeadId.isBlank()) {
            statusText.text = "Pehle lead load karein."
            return
        }

        val disposition = dispositionSpinner.selectedItem?.toString().orEmpty()
        val remarks = remarksInput.text.toString().trim()

        executor.execute {
            try {
                val body = JSONObject().apply {
                    put("lead_id", currentLeadId)
                    put("employee_id", employeeId)
                    put("call_status", disposition)
                    put("remarks", remarks)
                    put("duration_seconds", 0)
                    put(
                        "called_at",
                        SimpleDateFormat(
                            "yyyy-MM-dd'T'HH:mm:ssXXX",
                            Locale.US
                        ).format(Date())
                    )
                }

                apiRequest(
                    "/rest/v1/call_logs",
                    "POST",
                    body,
                    accessToken
                )

                runOnUiThread {
                    statusText.text = "Call disposition saved."
                    remarksInput.setText("")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text = "Call log error: ${e.message}"
                }
            }
        }
    }

    // ---------------------------------------------------------
    // SUPABASE REST
    // ---------------------------------------------------------

    private fun apiRequest(
        path: String,
        method: String,
        body: JSONObject? = null,
        token: String = accessToken
    ): JSONObject {
        val connection = (URL(supabaseUrl + path).openConnection() as HttpURLConnection)

        try {
            connection.requestMethod = method
            connection.connectTimeout = 20000
            connection.readTimeout = 20000
            connection.setRequestProperty("apikey", supabaseKey)
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Prefer", "return=representation")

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

            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                throw Exception("Supabase HTTP $code: $response")
            }

            return if (response.isBlank()) {
                JSONObject()
            } else {
                try {
                    JSONObject(response)
                } catch (_: Exception) {
                    JSONObject().put("response", response)
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun apiGetArray(path: String, token: String): JSONArray {
        val connection = (URL(supabaseUrl + path).openConnection() as HttpURLConnection)

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 20000
            connection.readTimeout = 20000
            connection.setRequestProperty("apikey", supabaseKey)
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/json")

            val code = connection.responseCode
            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                throw Exception("Supabase HTTP $code: $response")
            }

            return JSONArray(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String): String {
        return URLEncoder.encode(value, "UTF-8")
    }

    // ---------------------------------------------------------
    // ACTIVITY RESULTS / PERMISSIONS
    // ---------------------------------------------------------

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == REQ_CAMERA) {
            if (resultCode == Activity.RESULT_OK) {
                val image = data?.extras?.get("data") as? Bitmap

                if (image != null) {
                    selfieBitmap = image
                    statusText.text = "Live camera selfie captured. You can now punch."
                } else {
                    statusText.text = "Selfie capture failed. Please try again."
                }
            } else {
                statusText.text = "Selfie capture cancelled."
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        when (requestCode) {
            REQ_LOCATION -> {
                if (grantResults.isNotEmpty() &&
                    grantResults.any { it == PackageManager.PERMISSION_GRANTED }
                ) {
                    statusText.text = "Location permission granted. Tap the location button again."
                } else {
                    statusText.text = "Location permission is required for attendance."
                }
            }

            REQ_CALL -> {
                if (grantResults.isNotEmpty() &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED
                ) {
                    statusText.text = "Phone permission granted. Tap Call Customer again."
                }
            }
        }
    }

    override fun onLocationChanged(location: Location) {
        currentLocation = location
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }
}
