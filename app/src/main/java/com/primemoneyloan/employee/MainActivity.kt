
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
import android.os.Looper
import android.provider.MediaStore
import android.telecom.TelecomManager
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private val executor = Executors.newSingleThreadExecutor()

    private val prefs by lazy {
        getSharedPreferences("prime_money_loan", Context.MODE_PRIVATE)
    }

    private val supabaseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val supabaseKey = BuildConfig.SUPABASE_ANON_KEY

    private var accessToken = ""
    private var employeeId = ""
    private var employeeName = ""

    private var currentLocation: Location? = null
    private var selfieBitmap: Bitmap? = null

    private var attendanceId = ""
    private var checkInTime = ""
    private var checkOutTime = ""

    private var currentLeadId = ""
    private var currentLeadMobile = ""

    private var selectedSim: android.telecom.PhoneAccountHandle? = null
    private var simAccounts = listOf<android.telecom.PhoneAccountHandle>()

    private lateinit var content: LinearLayout
    private lateinit var pageContainer: LinearLayout
    private lateinit var statusText: TextView

    private lateinit var attendanceText: TextView
    private lateinit var locationText: TextView
    private lateinit var selfieText: TextView
    private lateinit var leadText: TextView
    private lateinit var simSpinner: Spinner
    private lateinit var dispositionSpinner: Spinner
    private lateinit var remarksInput: EditText

    companion object {
        private const val REQ_LOCATION = 101
        private const val REQ_CAMERA = 102
        private const val REQ_CALL = 103
        private const val GEOFENCE_METERS = 100f
        private const val SELFIE_BUCKET = "attendance-selfies"
    }

    // ---------------------------------------------------------
    // APP START
    // ---------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (supabaseUrl.isBlank() || supabaseKey.isBlank()) {
            showMessage(
                "Configuration missing",
                "SUPABASE_URL aur SUPABASE_ANON_KEY configure karein."
            )
            return
        }

        showLoginScreen()
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }

    // ---------------------------------------------------------
    // BASIC UI
    // ---------------------------------------------------------

    private fun createRoot() {
        val scroll = ScrollView(this)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 18, 20, 24)
            setBackgroundColor(0xFFF4F6FA.toInt())
        }

        scroll.addView(content)
        setContentView(scroll)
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
            setPadding(0, 8, 0, 8)

            if (bold) {
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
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
                bottomMargin = 7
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
                inputType =
                    android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
        }

        parent.addView(input)
        return input
    }

    private fun showMessage(title: String, message: String) {
        createRoot()
        addText(content, title, 24f, true)
        addText(content, message)
    }

    private fun setStatus(message: String) {
        runOnUiThread {
            if (::statusText.isInitialized) {
                statusText.text = message
            }
        }
    }

    private fun divider(parent: LinearLayout) {
        val line = View(this).apply {
            setBackgroundColor(0xFFD8DEE9.toInt())
        }

        parent.addView(
            line,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                1
            )
        )
    }

    // ---------------------------------------------------------
    // SUPABASE LOGIN
    // ---------------------------------------------------------

    private fun showLoginScreen() {
        createRoot()

        addText(content, "PRIME MONEY LOAN", 25f, true)
        addText(content, "Employee Login", 19f, true)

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
                    val body = JSONObject().apply {
                        put("email", email)
                        put("password", password)
                    }

                    val response = JSONObject(
                        apiRequest(
                            "/auth/v1/token?grant_type=password",
                            "POST",
                            body
                        )
                    )

                    val token = response.optString("access_token")
                    val userId = response.optJSONObject("user")
                        ?.optString("id").orEmpty()

                    if (token.isBlank() || userId.isBlank()) {
                        throw Exception("Invalid login response.")
                    }

                    val profiles = apiGetArray(
                        "/rest/v1/profiles?select=id,full_name,role,active&id=eq.$userId",
                        token
                    )

                    if (profiles.length() == 0) {
                        throw Exception("Employee profile not found.")
                    }

                    val profile = profiles.getJSONObject(0)

                    val role = profile.optString("role").lowercase()
                    val active = profile.optBoolean("active", false)

                    if (role != "employee" || !active) {
                        throw Exception("Only active employees can login.")
                    }

                    accessToken = token
                    employeeId = userId
                    employeeName = profile.optString("full_name", "Employee")

                    runOnUiThread {
                        showMainScreen()
                        loadAttendance()
                        loadWorkingLocation()
                    }

                } catch (e: Exception) {
                    setStatus(e.message ?: "Login failed.")
                }
            }
        }
    }

    // ---------------------------------------------------------
    // MAIN SCREEN AND NAVIGATION
    // ---------------------------------------------------------

    private fun showMainScreen() {
        createRoot()

        addText(content, "PRIME MONEY LOAN", 23f, true)
        addText(content, "Welcome, $employeeName", 17f, true)

        statusText = addText(content, "")

        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val homeButton = Button(this).apply {
            text = "HOME"
            isAllCaps = false
            setOnClickListener { showHomeScreen() }
        }

        val dialerButton = Button(this).apply {
            text = "AUTO DIALER"
            isAllCaps = false
            setOnClickListener { showDialerScreen() }
        }

        navigation.addView(
            homeButton,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        navigation.addView(
            dialerButton,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        content.addView(navigation)

        divider(content)

        pageContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        content.addView(pageContainer)

        addButton(content, "LOGOUT") {
            accessToken = ""
            employeeId = ""
            employeeName = ""
            selfieBitmap = null
            showLoginScreen()
        }

        showHomeScreen()
    }

    // ---------------------------------------------------------
    // HOME SCREEN
    // ---------------------------------------------------------

    private fun showHomeScreen() {
        pageContainer.removeAllViews()

        addText(pageContainer, "HOME", 22f, true)
        addText(pageContainer, "ATTENDANCE", 18f, true)

        attendanceText = addText(
            pageContainer,
            "Loading attendance..."
        )

        divider(pageContainer)

        addText(pageContainer, "WORKING LOCATION", 18f, true)

        locationText = addText(
            pageContainer,
            "Checking registered location..."
        )

        addButton(pageContainer, "REGISTER WORK LOCATION") {
            registerWorkingLocation()
        }

        addButton(pageContainer, "REFRESH LOCATION STATUS") {
            loadWorkingLocation()
        }

        addButton(pageContainer, "CHECK CURRENT GPS LOCATION") {
            checkCurrentLocation()
        }

        divider(pageContainer)

        addText(pageContainer, "LIVE SELFIE VERIFICATION", 18f, true)

        selfieText = addText(
            pageContainer,
            "Selfie not captured."
        )

        addButton(pageContainer, "OPEN CAMERA — TAKE LIVE SELFIE") {
            openCamera()
        }

        divider(pageContainer)

        addButton(pageContainer, "PUNCH IN") {
            punchAttendance(true)
        }

        addButton(pageContainer, "PUNCH OUT") {
            punchAttendance(false)
        }

        addText(
            pageContainer,
            "Attendance requires Admin-approved work location, GPS within 100 meters and a fresh camera selfie."
        )

        updateAttendanceDisplay()
    }

    // ---------------------------------------------------------
    // WORKING LOCATION
    // ---------------------------------------------------------

    private fun loadWorkingLocation() {
        if (employeeId.isBlank()) return

        executor.execute {
            try {
                val rows = apiGetArray(
                    "/rest/v1/employee_work_locations" +
                        "?select=id,latitude,longitude,accuracy_meters,approval_status,is_locked" +
                        "&employee_id=eq.$employeeId",
                    accessToken
                )

                runOnUiThread {
                    if (!::locationText.isInitialized) return@runOnUiThread

                    if (rows.length() == 0) {
                        locationText.text =
                            "No working location registered. Register your location first."
                        return@runOnUiThread
                    }

                    val row = rows.getJSONObject(0)
                    val approval = row.optString("approval_status")
                    val locked = row.optBoolean("is_locked")

                    locationText.text = buildString {
                        append("Approval: $approval")
                        append("\nLocation lock: ")
                        append(if (locked) "Locked" else "Not locked")
                        append("\nLatitude: ${row.optDouble("latitude")}")
                        append("\nLongitude: ${row.optDouble("longitude")}")
                    }

                    when (approval) {
                        "pending" -> setStatus("Working location is waiting for Admin approval.")
                        "rejected" -> setStatus("Working location was rejected. Contact Admin.")
                        "approved" -> {
                            if (locked) {
                                setStatus("Working location approved and locked.")
                            } else {
                                setStatus("Location approval needs Admin lock.")
                            }
                        }
                    }
                }

            } catch (e: Exception) {
                setStatus("Location load error: ${e.message}")
            }
        }
    }

    private fun registerWorkingLocation() {
        if (!hasLocationPermission()) {
            requestLocationPermission()
            return
        }

        setStatus("Getting GPS location...")

        getFreshLocation { location ->
            if (location == null) {
                setStatus("GPS location not available. Turn on GPS and try again.")
                return@getFreshLocation
            }

            executor.execute {
                try {
                    val existing = apiGetArray(
                        "/rest/v1/employee_work_locations" +
                            "?select=id,approval_status&employee_id=eq.$employeeId",
                        accessToken
                    )

                    if (existing.length() > 0) {
                        val old = existing.getJSONObject(0)
                        throw Exception(
                            "Location already registered. Current status: " +
                                old.optString("approval_status") +
                                ". Contact Admin for reset."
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

                    runOnUiThread {
                        setStatus("Location registered. Waiting for Admin approval.")
                        loadWorkingLocation()
                    }

                } catch (e: Exception) {
                    setStatus("Location registration error: ${e.message}")
                }
            }
        }
    }

    // ---------------------------------------------------------
    // GPS
    // ---------------------------------------------------------

    private fun hasLocationPermission(): Boolean {
        return checkSelfPermission(
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestLocationPermission() {
        requestPermissions(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ),
            REQ_LOCATION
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
                    currentLocation = location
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

            val lastLocation = manager.getLastKnownLocation(provider)

            if (
                lastLocation != null &&
                System.currentTimeMillis() - lastLocation.time < 15000
            ) {
                currentLocation = lastLocation
                callback(lastLocation)
                return
            }

            manager.requestSingleUpdate(
                provider,
                listener,
                Looper.getMainLooper()
            )

        } catch (e: SecurityException) {
            callback(null)
        } catch (e: Exception) {
            callback(null)
        }
    }

    private fun checkCurrentLocation() {
        if (!hasLocationPermission()) {
            requestLocationPermission()
            return
        }

        setStatus("Checking current GPS...")

        getFreshLocation { location ->
            if (location == null) {
                setStatus("GPS location unavailable.")
                return@getFreshLocation
            }

            executor.execute {
                try {
                    val rows = apiGetArray(
                        "/rest/v1/employee_work_locations" +
                            "?select=latitude,longitude,approval_status,is_locked" +
                            "&employee_id=eq.$employeeId",
                        accessToken
                    )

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

                    runOnUiThread {
                        setStatus(
                            "GPS accuracy: ${location.accuracy.toInt()} m\n" +
                                "Distance from work location: ${distance.toInt()} m\n" +
                                if (distance <= GEOFENCE_METERS) {
                                    "Inside 100-meter geofence."
                                } else {
                                    "Outside 100-meter geofence."
                                }
                        )
                    }

                } catch (e: Exception) {
                    setStatus(e.message ?: "GPS verification failed.")
                }
            }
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

    // ---------------------------------------------------------
    // CAMERA SELFIE
    // ---------------------------------------------------------

    private fun openCamera() {
        try {
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)

            if (intent.resolveActivity(packageManager) == null) {
                setStatus("Camera app not available.")
                return
            }

            startActivityForResult(intent, REQ_CAMERA)

        } catch (e: Exception) {
            setStatus("Camera error: ${e.message}")
        }
    }

    private fun captureCameraResult(data: Intent?) {
        val bitmap = data?.extras?.get("data") as? Bitmap

        if (bitmap == null) {
            selfieBitmap = null
            selfieText.text = "Selfie capture failed."
            setStatus("Please take selfie again.")
            return
        }

        selfieBitmap = bitmap

        if (::selfieText.isInitialized) {
            selfieText.text = "Live camera selfie captured."
        }

        setStatus("Selfie captured. It will be uploaded during attendance punch.")
    }

    private fun uploadSelfie(
        bitmap: Bitmap,
        punchType: String
    ): String {
        val date = SimpleDateFormat(
            "yyyy-MM-dd",
            Locale.US
        ).format(Date())

        val timestamp = System.currentTimeMillis()

        val path =
            "$employeeId/$date/${punchType}_$timestamp.jpg"

        val output = java.io.ByteArrayOutputStream()

        bitmap.compress(
            Bitmap.CompressFormat.JPEG,
            90,
            output
        )

        val bytes = output.toByteArray()

        val encodedPath = path.split("/")
            .joinToString("/") { encode(it) }

        val connection = URL(
            "$supabaseUrl/storage/v1/object/$SELFIE_BUCKET/$encodedPath"
        ).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 30000
            connection.readTimeout = 30000
            connection.doOutput = true

            connection.setRequestProperty("apikey", supabaseKey)
            connection.setRequestProperty(
                "Authorization",
                "Bearer $accessToken"
            )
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
    // ATTENDANCE
    // ---------------------------------------------------------

    private fun loadAttendance() {
        if (employeeId.isBlank()) return

        executor.execute {
            try {
                val today = SimpleDateFormat(
                    "yyyy-MM-dd",
                    Locale.US
                ).format(Date())

                val rows = apiGetArray(
                    "/rest/v1/attendance" +
                        "?select=id,work_date,check_in,check_out" +
                        "&employee_id=eq.$employeeId" +
                        "&work_date=eq.$today",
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

                runOnUiThread {
                    updateAttendanceDisplay()
                }

            } catch (e: Exception) {
                setStatus("Attendance load error: ${e.message}")
            }
        }
    }

    private fun updateAttendanceDisplay() {
        if (!::attendanceText.isInitialized) return

        val completed = checkOutTime.isNotBlank() &&
            checkOutTime != "null"

        val checkedIn = checkInTime.isNotBlank() &&
            checkInTime != "null"

        attendanceText.text = buildString {
            append("Today's Attendance")
            append("\nPunch In: ")
            append(if (checkedIn) checkInTime else "--")
            append("\nPunch Out: ")
            append(if (completed) checkOutTime else "--")
            append("\nStatus: ")
            append(
                when {
                    completed -> "Attendance Completed"
                    checkedIn -> "Checked In"
                    else -> "Not Checked In"
                }
            )
        }
    }

    private fun punchAttendance(isPunchIn: Boolean) {
        if (selfieBitmap == null) {
            setStatus("Punch se pehle fresh live selfie capture karein.")
            return
        }

        if (!hasLocationPermission()) {
            requestLocationPermission()
            return
        }

        if (isPunchIn && checkInTime.isNotBlank() && checkInTime != "null") {
            setStatus("Punch In already completed.")
            return
        }

        if (!isPunchIn && (checkInTime.isBlank() || checkInTime == "null")) {
            setStatus("Pehle Punch In karein.")
            return
        }

        if (!isPunchIn && checkOutTime.isNotBlank() && checkOutTime != "null") {
            setStatus("Punch Out already completed.")
            return
        }

        setStatus("Checking Admin approval and GPS...")

        getFreshLocation { location ->
            if (location == null) {
                setStatus("GPS verification failed. Punch not saved.")
                return@getFreshLocation
            }

            val bitmap = selfieBitmap ?: run {
                setStatus("Please capture selfie again.")
                return@getFreshLocation
            }

            executor.execute {
                try {
                    val locationRows = apiGetArray(
                        "/rest/v1/employee_work_locations" +
                            "?select=latitude,longitude,approval_status,is_locked" +
                            "&employee_id=eq.$employeeId",
                        accessToken
                    )

                    if (locationRows.length() == 0) {
                        throw Exception("Working location not registered.")
                    }

                    val workLocation = locationRows.getJSONObject(0)

                    if (
                        workLocation.optString("approval_status") != "approved" ||
                        !workLocation.optBoolean("is_locked")
                    ) {
                        throw Exception("Admin has not approved your working location.")
                    }

                    val distance = distanceMeters(
                        location.latitude,
                        location.longitude,
                        workLocation.getDouble("latitude"),
                        workLocation.getDouble("longitude")
                    )

                    if (distance > GEOFENCE_METERS) {
                        throw Exception(
                            "Punch rejected. You are ${distance.toInt()} meters away. Limit is 100 meters."
                        )
                    }

                    if (location.accuracy > 100f) {
                        throw Exception(
                            "GPS accuracy is too low (${location.accuracy.toInt()} meters). Try again outdoors."
                        )
                    }

                    setStatus("Uploading selfie...")

                    val punchType = if (isPunchIn) "punch_in" else "punch_out"
                    val selfiePath = uploadSelfie(bitmap, punchType)

                    val now = SimpleDateFormat(
                        "yyyy-MM-dd'T'HH:mm:ssXXX",
                        Locale.US
                    ).format(Date())

                    if (isPunchIn) {
                        val body = JSONObject().apply {
                            put("employee_id", employeeId)
                            put(
                                "work_date",
                                SimpleDateFormat(
                                    "yyyy-MM-dd",
                                    Locale.US
                                ).format(Date())
                            )
                            put("check_in", now)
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
                            throw Exception("Attendance record not found. Refresh attendance.")
                        }

                        val body = JSONObject().apply {
                            put("check_out", now)
                            put("check_out_latitude", location.latitude)
                            put("check_out_longitude", location.longitude)
                            put("check_out_accuracy_meters", location.accuracy.toDouble())
                            put("check_out_location_verified", true)
                            put("check_out_selfie_path", selfiePath)
                        }

                        apiRequest(
                            "/rest/v1/attendance?id=eq.$attendanceId",
                            "PATCH",
                            body
                        )
                    }

                    runOnUiThread {
                        selfieBitmap = null

                        if (::selfieText.isInitialized) {
                            selfieText.text = "Selfie not captured."
                        }

                        setStatus(
                            if (isPunchIn) {
                                "Punch In saved successfully."
                            } else {
                                "Punch Out saved successfully."
                            }
                        )

                        loadAttendance()
                    }

                } catch (e: Exception) {
                    setStatus("Attendance error: ${e.message}")
                }
            }
        }
    }

    // ---------------------------------------------------------
    // AUTO DIALER
    // ---------------------------------------------------------

    private fun showDialerScreen() {
        pageContainer.removeAllViews()

        addText(pageContainer, "AUTO DIALER", 22f, true)

        leadText = addText(
            pageContainer,
            "Load assigned leads to start."
        )

        addButton(pageContainer, "LOAD MY ASSIGNED LEADS") {
            loadAssignedLeads()
        }

        divider(pageContainer)

        addText(pageContainer, "SIM SELECTION", 18f, true)

        simSpinner = Spinner(this)
        pageContainer.addView(simSpinner)

        loadSimOptions()

        addButton(pageContainer, "CALL CUSTOMER") {
            makeCustomerCall()
        }

        divider(pageContainer)

        addText(pageContainer, "CALL DISPOSITION", 18f, true)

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

        pageContainer.addView(dispositionSpinner)

        remarksInput = addInput(
            pageContainer,
            "Call remarks / follow-up details"
        )

        addButton(pageContainer, "SAVE CALL DISPOSITION") {
            saveCallDisposition()
        }

        addButton(pageContainer, "NEXT LEAD") {
            loadAssignedLeads()
        }
    }

    private fun loadAssignedLeads() {
        setStatus("Loading assigned leads...")

        executor.execute {
            try {
                val assignments = apiGetArray(
                    "/rest/v1/lead_assignments" +
                        "?select=lead_id" +
                        "&employee_id=eq.$employeeId" +
                        "&is_active=eq.true",
                    accessToken
                )

                if (assignments.length() == 0) {
                    throw Exception("No active leads assigned.")
                }

                val ids = mutableListOf<String>()

                for (i in 0 until assignments.length()) {
                    val id = assignments.getJSONObject(i)
                        .optString("lead_id")

                    if (id.isNotBlank()) ids.add(id)
                }

                if (ids.isEmpty()) {
                    throw Exception("No assigned lead IDs found.")
                }

                val idFilter = ids.joinToString(",") { encode(it) }

                val leads = apiGetArray(
                    "/rest/v1/leads" +
                        "?select=id,customer_name,mobile,city,loan_type,loan_amount,status" +
                        "&id=in.($idFilter)",
                    accessToken
                )

                if (leads.length() == 0) {
                    throw Exception("No accessible leads found.")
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
                    setStatus("Lead loaded.")
                }

            } catch (e: Exception) {
                setStatus("Lead error: ${e.message}")
            }
        }
    }

    // ---------------------------------------------------------
    // SIM SELECTION AND CALLING
    // ---------------------------------------------------------

    private fun loadSimOptions() {
        try {
            val telecom = getSystemService(TELECOM_SERVICE) as TelecomManager

            simAccounts = telecom.callCapablePhoneAccounts

            val labels = mutableListOf<String>()
            labels.add("Default SIM")

            simAccounts.forEachIndexed { index, account ->
                val label = telecom.getPhoneAccount(account)
                    ?.label
                    ?.toString()
                    ?: "SIM ${index + 1}"

                labels.add(label)
            }

            simSpinner.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                labels
            )

            simSpinner.onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {

                    override fun onNothingSelected(
                        parent: AdapterView<*>?
                    ) {
                        selectedSim = null
                    }

                    override fun onItemSelected(
                        parent: AdapterView<*>?,
                        view: View?,
                        position: Int,
                        id: Long
                    ) {
                        selectedSim = if (position == 0) {
                            null
                        } else {
                            simAccounts.getOrNull(position - 1)
                        }
                    }
                }

        } catch (e: Exception) {
            setStatus("SIM selection unavailable: ${e.message}")
        }
    }

    private fun makeCustomerCall() {
        if (currentLeadMobile.isBlank()) {
            setStatus("Pehle assigned lead load karein.")
            return
        }

        if (checkSelfPermission(Manifest.permission.CALL_PHONE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.CALL_PHONE),
                REQ_CALL
            )
            return
        }

        try {
            val telecom = getSystemService(TELECOM_SERVICE) as TelecomManager
            val extras = Bundle()

            selectedSim?.let {
                extras.putParcelable(
                    TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE,
                    it
                )
            }

            telecom.placeCall(
                Uri.parse("tel:${currentLeadMobile.trim()}"),
                extras
            )

            setStatus("Calling $currentLeadMobile")

        } catch (e: Exception) {
            setStatus("Call error: ${e.message}")
        }
    }

    // ---------------------------------------------------------
    // CALL DISPOSITION
    // ---------------------------------------------------------

    private fun saveCallDisposition() {
        if (currentLeadId.isBlank()) {
            setStatus("Pehle lead load karein.")
            return
        }

        val disposition = dispositionSpinner.selectedItem
            ?.toString()
            .orEmpty()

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
                    body
                )

                runOnUiThread {
                    remarksInput.setText("")
                    setStatus("Call disposition saved.")
                }

            } catch (e: Exception) {
                setStatus("Call log error: ${e.message}")
            }
        }
    }

    // ---------------------------------------------------------
    // SUPABASE HTTP REQUESTS
    // ---------------------------------------------------------

    private fun apiRequest(
        path: String,
        method: String,
        body: JSONObject? = null,
        token: String = accessToken
    ): String {
        val connection = URL(
            supabaseUrl + path
        ).openConnection() as HttpURLConnection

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

    private fun apiGetArray(
        path: String,
        token: String
    ): JSONArray {
        val response = apiRequest(
            path,
            "GET",
            null,
            token
        )

        return JSONArray(response)
    }

    private fun encode(value: String): String {
        return URLEncoder.encode(value, "UTF-8")
    }

    // ---------------------------------------------------------
    // CAMERA RESULT AND PERMISSIONS
    // ---------------------------------------------------------

    @Deprecated("Deprecated by Android")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == REQ_CAMERA) {
            if (resultCode == Activity.RESULT_OK) {
                captureCameraResult(data)
            } else {
                selfieBitmap = null

                if (::selfieText.isInitialized) {
                    selfieText.text = "Selfie not captured."
                }

                setStatus("Camera cancelled.")
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        when (requestCode) {
            REQ_LOCATION -> {
                if (
                    grantResults.isNotEmpty() &&
                    grantResults.any {
                        it == PackageManager.PERMISSION_GRANTED
                    }
                ) {
                    setStatus("Location permission granted. Tap the location button again.")
                } else {
                    setStatus("Location permission is required.")
                }
            }

            REQ_CALL -> {
                if (
                    grantResults.isNotEmpty() &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED
                ) {
                    setStatus("Phone permission granted. Tap Call Customer again.")
                } else {
                    setStatus("Phone permission denied.")
                }
            }
        }
    }
}
