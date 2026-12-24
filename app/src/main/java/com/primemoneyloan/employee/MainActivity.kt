
package com.primemoneyloan.employee

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import android.app.AlertDialog
import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : Activity() {

    private lateinit var emailInput: EditText
    private lateinit var passwordInput: EditText
    private lateinit var loginButton: Button
    private lateinit var statusText: TextView

    private lateinit var profile: JSONObject
    private lateinit var page: LinearLayout
    private lateinit var bottomNav: LinearLayout

    private val supabaseUrl = BuildConfig.SUPABASE_URL
    private val supabaseKey = BuildConfig.SUPABASE_ANON_KEY

    private val navy = Color.rgb(20, 45, 78)
    private val green = Color.rgb(28, 145, 90)
    private val background = Color.rgb(245, 247, 250)
    private val white = Color.WHITE
    private val grey = Color.rgb(105, 115, 125)

    private var currentTab = "Home"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showLoginScreen()
    }

    // ---------------- LOGIN ----------------

    private fun showLoginScreen() {
        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.gravity = Gravity.CENTER
        layout.setPadding(32, 32, 32, 32)
        layout.setBackgroundColor(white)

        val title = TextView(this)
        title.text = "PRIME MONEY LOAN"
        title.textSize = 27f
        title.setTextColor(navy)
        title.gravity = Gravity.CENTER
        title.setTypeface(null, 1)

        val subtitle = TextView(this)
        subtitle.text = "Employee Login"
        subtitle.textSize = 18f
        subtitle.gravity = Gravity.CENTER
        subtitle.setPadding(0, 8, 0, 25)

        emailInput = EditText(this)
        emailInput.hint = "Enter Email"
        emailInput.inputType = 33

        passwordInput = EditText(this)
        passwordInput.hint = "Enter Password"
        passwordInput.inputType = 129

        loginButton = Button(this)
        loginButton.text = "LOGIN"

        statusText = TextView(this)
        statusText.gravity = Gravity.CENTER
        statusText.setPadding(0, 15, 0, 0)

        layout.addView(title)
        layout.addView(subtitle)
        layout.addView(emailInput)
        layout.addView(passwordInput)
        layout.addView(loginButton)
        layout.addView(statusText)

        setContentView(layout)

        loginButton.setOnClickListener {
            val email = emailInput.text.toString().trim()
            val password = passwordInput.text.toString()

            if (email.isEmpty() || password.isEmpty()) {
                statusText.text = "Email and password required"
                return@setOnClickListener
            }

            loginButton.isEnabled = false
            statusText.text = "Please wait..."

            Thread {
                try {
                    val result = authenticate(email, password)

                    runOnUiThread {
                        profile = result
                        showAppScreen()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        loginButton.isEnabled = true
                        statusText.text =
                            e.message ?: "Login failed"
                    }
                }
            }.start()
        }
    }

    private fun authenticate(
        email: String,
        password: String
    ): JSONObject {

        val authBody = JSONObject()
        authBody.put("email", email)
        authBody.put("password", password)

        val authResponse = request(
            "$supabaseUrl/auth/v1/token?grant_type=password",
            "POST",
            authBody.toString(),
            null
        ) as JSONObject

        val accessToken = authResponse.getString("access_token")
        val userId =
            authResponse.getJSONObject("user").getString("id")

        val profileUrl =
            "$supabaseUrl/rest/v1/profiles?id=eq.$userId&select=id,full_name,role,active"

        val profiles = request(
            profileUrl,
            "GET",
            null,
            accessToken
        ) as JSONArray

        if (profiles.length() == 0) {
            throw Exception("Employee profile not found")
        }

        val employee = profiles.getJSONObject(0)

        if (employee.optString("role") != "employee") {
            throw Exception("Only employees can login")
        }

        if (!employee.optBoolean("active", false)) {
            throw Exception(
                "Your account is inactive. Contact Admin."
            )
        }

        employee.put("access_token", accessToken)
        return employee
    }

    private fun request(
        address: String,
        method: String,
        body: String?,
        token: String?
    ): Any {

        val connection =
            URL(address).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = method
            connection.connectTimeout = 15000
            connection.readTimeout = 15000

            connection.setRequestProperty("apikey", supabaseKey)
            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            if (token != null) {
                connection.setRequestProperty(
                    "Authorization",
                    "Bearer $token"
                )
            }

            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty(
                    "Content-Type",
                    "application/json"
                )

                connection.outputStream.use {
                    it.write(body.toByteArray(Charsets.UTF_8))
                }
            }

            val code = connection.responseCode

            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader()?.use {
                it.readText()
            } ?: ""

            if (code !in 200..299) {
                val message = try {
                    JSONObject(response).optString(
                        "message",
                        JSONObject(response).optString(
                            "msg",
                            "Request failed"
                        )
                    )
                } catch (_: Exception) {
                    "Request failed ($code)"
                }

                throw Exception(message)
            }

            return if (method == "GET") {
                JSONArray(response)
            } else {
                JSONObject(response)
            }

        } finally {
            connection.disconnect()
        }
    }

    // ---------------- APP STRUCTURE ----------------

    private fun showAppScreen() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(background)

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = true

        page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setPadding(16, 16, 16, 24)

        scroll.addView(page)

        bottomNav = LinearLayout(this)
        bottomNav.orientation = LinearLayout.HORIZONTAL
        bottomNav.setBackgroundColor(white)
        bottomNav.elevation = 10f

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        root.addView(
            bottomNav,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                62
            )
        )

        setContentView(root)
        showTab("Home")
    }

    private fun showTab(tab: String) {
        currentTab = tab
        page.removeAllViews()
        bottomNav.removeAllViews()

        when (tab) {
            "Home" -> showHome()
            "Attendance" -> showAttendance()
            "Auto Dialer" -> showAutoDialer()
            "Call History" -> showCallHistory()
            "Profile" -> showProfile()
        }

        createBottomNavigation()
    }

    private fun createBottomNavigation() {
        val tabs = listOf(
            Pair("Home", "⌂"),
            Pair("Attendance", "◷"),
            Pair("Auto Dialer", "☎"),
            Pair("Call History", "▤"),
            Pair("Profile", "●")
        )

        for ((name, symbol) in tabs) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER
            item.setPadding(1, 4, 1, 4)

            val icon = TextView(this)
            icon.text = symbol
            icon.textSize = 21f
            icon.gravity = Gravity.CENTER
            icon.setTextColor(
                if (currentTab == name) navy else grey
            )

            val label = TextView(this)
            label.text = name
            label.textSize = 9f
            label.gravity = Gravity.CENTER
            label.setTextColor(
                if (currentTab == name) navy else grey
            )

            if (currentTab == name) {
                label.setTypeface(null, 1)
            }

            item.addView(icon)
            item.addView(label)

            bottomNav.addView(
                item,
                LinearLayout.LayoutParams(0, 62, 1f)
            )

            item.setOnClickListener {
                showTab(name)
            }
        }
    }

    // ---------------- COMMON UI ----------------

    private fun heading(text: String) {
        val view = TextView(this)
        view.text = text
        view.textSize = 23f
        view.setTextColor(navy)
        view.setTypeface(null, 1)
        view.setPadding(0, 5, 0, 14)
        page.addView(view)
    }

    private fun card(title: String): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(16, 15, 16, 15)
        box.setBackgroundColor(white)
        box.elevation = 2f

        val titleView = TextView(this)
        titleView.text = title
        titleView.textSize = 17f
        titleView.setTextColor(navy)
        titleView.setTypeface(null, 1)
        titleView.setPadding(0, 0, 0, 10)

        box.addView(titleView)

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.setMargins(0, 0, 0, 13)

        page.addView(box, params)
        return box
    }

    private fun line(
        parent: LinearLayout,
        text: String,
        size: Float = 14f,
        color: Int = grey
    ) {
        val view = TextView(this)
        view.text = text
        view.textSize = size
        view.setTextColor(color)
        view.setPadding(0, 5, 0, 5)
        parent.addView(view)
    }

    private fun actionButton(
        parent: LinearLayout,
        text: String,
        color: Int,
        action: () -> Unit
    ) {
        val button = Button(this)
        button.text = text
        button.setTextColor(white)
        button.setBackgroundColor(color)

        parent.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                58
            )
        )

        button.setOnClickListener { action() }
    }

    private fun infoDialog(title: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    // ---------------- HOME ----------------

    private fun showHome() {
        val name = profile.optString("full_name", "Employee")

        heading("PRIME MONEY LOAN")

        line("Welcome, $name", 20f, Color.BLACK)
        line("Employee ID: Awaiting CRM employee-code integration")
        line("● Session active", 13f, green)

        val location = card("WORKING LOCATION")
        line(location, "Registered Location: Not registered")
        line(location, "GPS Verification: Pending")
        line(location, "Geo-fencing: 100 Meter")
        line(location, "Location Access: Awaiting verification")

        val attendance = card("ATTENDANCE PUNCH")

        val punch = Button(this)
        punch.text = "PUNCH IN"
        punch.textSize = 22f
        punch.setTextColor(white)
        punch.setBackgroundColor(green)

        attendance.addView(
            punch,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                75
            )
        )

        punch.setOnClickListener {
            infoDialog(
                "Attendance not connected",
                "GPS verification and live selfie capture " +
                "must be connected before attendance can be recorded."
            )
        }

        line(attendance, "Punch In Time: --")
        line(attendance, "Punch Out Time: --")
        line(attendance, "Selfie Verification: Pending")

        val today = card("TODAY'S ATTENDANCE")
        line(today, "Total Working Hours: --")
        line(today, "Break Duration: --")
        line(today, "Attendance Status: Not marked")

        val calls = card("TODAY'S CALLING PERFORMANCE")
        line(calls, "Total Calls: --")
        line(calls, "Connected Calls: --")
        line(calls, "Not Connected Calls: --")
        line(calls, "Interested Customers: --")
        line(calls, "Total Talk Time: --")

        val target = card("DAILY CALLING TARGET")
        line(target, "Daily Target: --")
        line(target, "Calls Completed: --")
        line(target, "Remaining Calls: --")
        line(target, "Target Achievement: --")

        val progress = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        )
        progress.max = 100
        progress.progress = 0

        target.addView(
            progress,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                18
            )
        )
    }

    // ---------------- ATTENDANCE ----------------

    private fun showAttendance() {
        heading("ATTENDANCE")

        val today = card("TODAY'S ATTENDANCE")
        line(today, "Date: --")
        line(today, "Punch In: --")
        line(today, "Punch Out: --")
        line(today, "Working Hours: --")
        line(today, "Break Duration: --")
        line(today, "Status: Not marked")

        val location = card("LOCATION VERIFICATION")
        line(location, "Registered Location: Not available")
        line(location, "GPS Status: Not verified")
        line(location, "Allowed Radius: 100 meters")

        actionButton(
            location,
            "RETRY GPS",
            navy
        ) {
            infoDialog(
                "GPS not connected",
                "Location permission and registered location " +
                "verification will be connected in the next implementation."
            )
        }

        val selfie = card("SELFIE VERIFICATION")
        line(selfie, "Punch In Selfie: Pending")
        line(selfie, "Punch Out Selfie: Pending")
        line(selfie, "Gallery Upload: Not allowed")
    }

    // ---------------- AUTO DIALER ----------------

    private fun showAutoDialer() {
        heading("AUTO DIALER")

        val lead = card("CURRENT LEAD")
        line(lead, "Customer Name: Waiting for assigned lead")
        line(lead, "Phone Number: --")
        line(lead, "Lead Status: Not loaded")

        val sim = card("SIM SELECTION")
        line(sim, "Calling SIM: Personal SIM")
        line(sim, "SIM selection integration pending")

        val controls = card("DIALER CONTROLS")

        actionButton(
            controls,
            "START AUTO CALLING",
            green
        ) {
            infoDialog(
                "Assigned leads not connected",
                "The dialer needs assigned leads from the CRM " +
                "before it can start calling."
            )
        }

        actionButton(
            controls,
            "PAUSE",
            navy
        ) {
            infoDialog("Auto Dialer", "No active calling session.")
        }

        actionButton(
            controls,
            "STOP",
            Color.RED
        ) {
            infoDialog("Auto Dialer", "No active calling session.")
        }

        val disposition = card("CALL DISPOSITION")
        line(disposition, "Select a disposition after the call.")

        val options = listOf(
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

        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            options
        )

        disposition.addView(spinner)

        actionButton(
            disposition,
            "SUBMIT DISPOSITION",
            green
        ) {
            infoDialog(
                "CRM integration pending",
                "Disposition will be saved to the CRM. " +
                "The next assigned lead will be called after successful submission."
            )
        }

        val note = EditText(this)
        note.hint = "Customer remarks"
        disposition.addView(note)
    }

    // ---------------- CALL HISTORY ----------------

    private fun showCallHistory() {
        heading("CALL HISTORY")

        val history = card("TODAY'S CALLS")
        line(history, "No call records loaded.")
        line(history, "Call records will appear here after CRM integration.")

        val filters = card("CALL FILTERS")

        val options = listOf(
            "All Calls",
            "Connected",
            "Not Connected",
            "Interested",
            "Call Back"
        )

        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            options
        )

        filters.addView(spinner)
    }

    // ---------------- PROFILE ----------------

    private fun showProfile() {
        heading("MY PROFILE")

        val employee = card("EMPLOYEE DETAILS")

        line(
            employee,
            "Name: ${profile.optString("full_name", "Employee")}"
        )

        line(
            employee,
            "Employee ID: Awaiting CRM employee-code integration"
        )

        line(employee, "Role: Employee")
        line(employee, "Account Status: Active")

        val location = card("WORKING LOCATION")
        line(location, "Registered Location: Not registered")
        line(location, "Approval Status: Pending")
        line(location, "Location Change: Admin approval required")

        actionButton(
            location,
            "REGISTER WORKING LOCATION",
            navy
        ) {
            infoDialog(
                "Location registration",
                "GPS registration and Admin approval " +
                "will be connected in the attendance implementation."
            )
        }

        val account = card("ACCOUNT")

        actionButton(
            account,
            "LOGOUT",
            Color.RED
        ) {
            showLoginScreen()
        }
    }

    override fun onBackPressed() {
        if (currentTab != "Home") {
            showTab("Home")
        } else {
            super.onBackPressed()
        }
    }
}
