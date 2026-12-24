
package com.primemoneyloan.employee

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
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
    private lateinit var mainContent: LinearLayout
    private lateinit var bottomNav: LinearLayout

    private val supabaseUrl = BuildConfig.SUPABASE_URL
    private val supabaseKey = BuildConfig.SUPABASE_ANON_KEY

    private val darkBlue = Color.rgb(18, 43, 75)
    private val lightBg = Color.rgb(245, 247, 250)
    private val green = Color.rgb(32, 145, 91)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showLoginScreen()
    }

    private fun showLoginScreen() {
        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.gravity = Gravity.CENTER
        layout.setPadding(40, 40, 40, 40)

        val title = TextView(this)
        title.text = "PRIME MONEY LOAN"
        title.textSize = 27f
        title.setTextColor(darkBlue)
        title.gravity = Gravity.CENTER

        val subtitle = TextView(this)
        subtitle.text = "Employee Login"
        subtitle.textSize = 18f
        subtitle.gravity = Gravity.CENTER

        emailInput = EditText(this)
        emailInput.hint = "Enter Email"
        emailInput.inputType = 33

        passwordInput = EditText(this)
        passwordInput.hint = "Enter Password"
        passwordInput.inputType = 129

        loginButton = Button(this)
        loginButton.text = "LOGIN"

        statusText = TextView(this)
        statusText.textSize = 15f
        statusText.gravity = Gravity.CENTER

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
                        showAppScreen("Home")
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        loginButton.isEnabled = true
                        statusText.text = e.message ?: "Login failed"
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
        val userId = authResponse.getJSONObject("user").getString("id")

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

        val employeeProfile = profiles.getJSONObject(0)

        if (employeeProfile.optString("role") != "employee") {
            throw Exception("Only employees can login")
        }

        if (!employeeProfile.optBoolean("active", false)) {
            throw Exception("Your account is inactive. Contact Admin.")
        }

        employeeProfile.put("access_token", accessToken)
        return employeeProfile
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
            connection.setRequestProperty("Accept", "application/json")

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

    private fun showAppScreen(selectedTab: String) {

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(lightBg)

        mainContent = LinearLayout(this)
        mainContent.orientation = LinearLayout.VERTICAL

        val scroll = ScrollView(this)
        scroll.addView(mainContent)

        bottomNav = LinearLayout(this)
        bottomNav.orientation = LinearLayout.HORIZONTAL
        bottomNav.setBackgroundColor(Color.WHITE)
        bottomNav.setPadding(2, 8, 2, 8)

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
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        setContentView(root)
        showTab(selectedTab)
    }

    private fun showTab(tab: String) {
        mainContent.removeAllViews()
        bottomNav.removeAllViews()

        when (tab) {
            "Home" -> showHomeTab()
            "Attendance" -> showAttendanceTab()
            "Auto Dialer" -> showPlaceholder("Auto Dialer")
            "Call History" -> showPlaceholder("Call History")
            "Profile" -> showProfileTab()
        }

        val tabs = listOf(
            "Home",
            "Attendance",
            "Auto Dialer",
            "Call History",
            "Profile"
        )

        for (item in tabs) {
            val button = TextView(this)
            button.text = item
            button.textSize = 11f
            button.gravity = Gravity.CENTER
            button.setPadding(2, 10, 2, 10)
            button.setTextColor(
                if (item == tab) darkBlue else Color.GRAY
            )

            bottomNav.addView(
                button,
                LinearLayout.LayoutParams(0, 55, 1f)
            )

            button.setOnClickListener {
                showTab(item)
            }
        }
    }

    private fun addText(
        text: String,
        size: Float = 15f,
        color: Int = Color.DKGRAY,
        bold: Boolean = false
    ) {
        val view = TextView(this)
        view.text = text
        view.textSize = size
        view.setTextColor(color)

        if (bold) {
            view.setTypeface(null, android.graphics.Typeface.BOLD)
        }

        view.setPadding(0, 5, 0, 5)
        mainContent.addView(view)
    }

    private fun addCard(title: String) {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(18, 15, 18, 15)
        card.setBackgroundColor(Color.WHITE)

        val heading = TextView(this)
        heading.text = title
        heading.textSize = 17f
        heading.setTextColor(darkBlue)
        heading.setTypeface(null, android.graphics.Typeface.BOLD)

        card.addView(heading)

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.setMargins(0, 7, 0, 9)

        mainContent.addView(card, params)
    }

    private fun showHomeTab() {

        mainContent.setPadding(16, 18, 16, 18)

        addText(
            "PRIME MONEY LOAN",
            23f,
            darkBlue,
            true
        )

        addText(
            "Welcome, ${profile.optString("full_name", "Employee")}",
            19f,
            Color.BLACK,
            true
        )

        addText("Employee ID: Not loaded yet")
        addText("● App session active", 13f, green)

        addCard("WORKING LOCATION")
        addText("Registered Location: Not registered")
        addText("GPS Verification: Pending")
        addText("Geo-fencing: 100 Meter")
        addText("Location Access: Awaiting verification")

        addCard("ATTENDANCE PUNCH")

        val punchButton = Button(this)
        punchButton.text = "PUNCH IN"
        punchButton.textSize = 21f
        punchButton.setTextColor(Color.WHITE)
        punchButton.setBackgroundColor(green)

        mainContent.addView(
            punchButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                75
            )
        )

        punchButton.setOnClickListener {
            android.app.AlertDialog.Builder(this)
                .setTitle("Attendance Security")
                .setMessage(
                    "GPS verification and live selfie attendance " +
                    "are not connected yet. No attendance has been recorded."
                )
                .setPositiveButton("OK", null)
                .show()
        }

        addText("Punch In Time: --")
        addText("Punch Out Time: --")
        addText("Selfie Verification: Pending")

        addCard("TODAY'S ATTENDANCE")
        addText("Total Working Hours: --")
        addText("Break Duration: --")
        addText("Attendance Status: Not marked")

        addCard("TODAY'S CALLING PERFORMANCE")
        addText("Total Calls: --")
        addText("Connected Calls: --")
        addText("Not Connected Calls: --")
        addText("Interested Customers: --")
        addText("Total Talk Time: --")

        addCard("DAILY CALLING TARGET")
        addText("Daily Target: --")
        addText("Calls Completed: --")
        addText("Remaining Calls: --")
        addText("Target Achievement: --")

        val progress = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        )
        progress.max = 100
        progress.progress = 0

        mainContent.addView(
            progress,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                18
            )
        )
    }

    private fun showAttendanceTab() {
        mainContent.setPadding(16, 18, 16, 18)

        addText("ATTENDANCE", 24f, darkBlue, true)

        addCard("TODAY'S ATTENDANCE")
        addText("Punch In: --")
        addText("Punch Out: --")
        addText("Working Hours: --")
        addText("Break Duration: --")
        addText("Status: Not marked")

        addCard("SELFIE VERIFICATION")
        addText("Punch In Selfie: Pending")
        addText("Punch Out Selfie: Pending")
        addText("GPS Verification: Pending")
    }

    private fun showProfileTab() {
        mainContent.setPadding(16, 18, 16, 18)

        addText("MY PROFILE", 24f, darkBlue, true)

        addCard("EMPLOYEE DETAILS")
        addText(
            "Name: ${profile.optString("full_name", "Employee")}"
        )
        addText("Employee ID: Not loaded yet")

        val logout = Button(this)
        logout.text = "LOGOUT"

        mainContent.addView(logout)

        logout.setOnClickListener {
            showLoginScreen()
        }
    }

    private fun showPlaceholder(title: String) {
        mainContent.setPadding(16, 18, 16, 18)
        addText(title.uppercase(), 24f, darkBlue, true)
        addText("This section will be connected in the next step.")
    }
}
