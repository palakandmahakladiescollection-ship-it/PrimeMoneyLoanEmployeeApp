
package com.primemoneyloan.employee

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.view.Gravity
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private val supabaseUrl = BuildConfig.SUPABASE_URL
    private val supabaseKey = BuildConfig.SUPABASE_ANON_KEY

    private val navy = Color.rgb(20, 45, 78)
    private val green = Color.rgb(28, 145, 90)
    private val red = Color.rgb(190, 50, 50)
    private val background = Color.rgb(245, 247, 250)

    private lateinit var root: LinearLayout
    private lateinit var emailInput: EditText
    private lateinit var passwordInput: EditText

    private var profile = JSONObject()
    private var accessToken = ""

    private var leads = JSONArray()
    private var currentIndex = 0

    private var selectedPhoneAccount: android.telecom.PhoneAccountHandle? = null
    private var selectedSimName = "Default SIM"

    private var isRunning = false
    private var isPaused = false
    private var callActive = false
    private var callWasActive = false
    private var waitingForDisposition = false
    private var savingDisposition = false

    private var callStartTime = 0L
    private var callDuration = 0

    private var selectedDisposition = ""

    private lateinit var customerName: TextView
    private lateinit var customerMobile: TextView
    private lateinit var customerDetails: TextView
    private lateinit var progressText: TextView
    private lateinit var statusText: TextView
    private lateinit var dispositionBox: LinearLayout
    private lateinit var remarksInput: EditText
    private lateinit var dispositionSpinner: Spinner

    private lateinit var startButton: Button
    private lateinit var pauseButton: Button
    private lateinit var stopButton: Button
    private lateinit var callButton: Button
    private lateinit var submitButton: Button

    private var telephonyManager: TelephonyManager? = null

    private val dispositions = arrayOf(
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        showLoginScreen()
    }

    private fun showLoginScreen() {
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER
        root.setPadding(32, 32, 32, 32)
        root.setBackgroundColor(background)

        val title = TextView(this)
        title.text = "PRIME MONEY LOAN"
        title.textSize = 25f
        title.setTextColor(navy)
        title.gravity = Gravity.CENTER
        title.setPadding(0, 0, 0, 30)
        root.addView(title)

        emailInput = EditText(this)
        emailInput.hint = "Employee Email"
        emailInput.inputType = 33
        root.addView(emailInput, matchParams())

        passwordInput = EditText(this)
        passwordInput.hint = "Password"
        passwordInput.inputType = 129
        root.addView(passwordInput, matchParams())

        val loginButton = Button(this)
        loginButton.text = "LOGIN"
        loginButton.setTextColor(Color.WHITE)
        loginButton.setBackgroundColor(navy)
        root.addView(loginButton, matchParams())

        val message = TextView(this)
        message.gravity = Gravity.CENTER
        message.setTextColor(red)
        message.setPadding(0, 15, 0, 0)
        root.addView(message)

        loginButton.setOnClickListener {
            val email = emailInput.text.toString().trim()
            val password = passwordInput.text.toString()

            if (email.isEmpty() || password.isEmpty()) {
                message.text = "Enter email and password"
                return@setOnClickListener
            }

            loginButton.isEnabled = false
            message.setTextColor(navy)
            message.text = "Logging in..."

            Thread {
                try {
                    val employee = authenticate(email, password)

                    runOnUiThread {
                        profile = employee
                        accessToken = employee.getString("access_token")
                        showDialerScreen()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        loginButton.isEnabled = true
                        message.setTextColor(red)
                        message.text = e.message ?: "Login failed"
                    }
                }
            }.start()
        }

        setContentView(root)
    }

    private fun authenticate(email: String, password: String): JSONObject {
        val body = JSONObject()
        body.put("email", email)
        body.put("password", password)

        val authResponse = request(
            "$supabaseUrl/auth/v1/token?grant_type=password",
            "POST",
            body.toString(),
            null
        ).let { JSONObject(it) }

        val token = authResponse.getString("access_token")
        val userId = authResponse.getJSONObject("user").getString("id")

        val profileUrl =
            "$supabaseUrl/rest/v1/profiles?id=eq.$userId&select=id,full_name,role,active"

        val profiles = JSONArray(
            request(profileUrl, "GET", null, token)
        )

        if (profiles.length() == 0) {
            throw Exception("Employee profile not found")
        }

        val employee = profiles.getJSONObject(0)

        if (employee.optString("role") != "employee") {
            throw Exception("Only employees can login")
        }

        if (!employee.optBoolean("active", false)) {
            throw Exception("Your account is inactive. Contact Admin.")
        }

        employee.put("access_token", token)

        return employee
    }

    private fun request(
        address: String,
        method: String,
        body: String?,
        token: String?
    ): String {

        val connection = URL(address).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = method
            connection.connectTimeout = 20000
            connection.readTimeout = 20000
            connection.setRequestProperty("apikey", supabaseKey)
            connection.setRequestProperty("Accept", "application/json")

            if (token != null) {
                connection.setRequestProperty(
                    "Authorization",
                    "Bearer $token"
                )
            } else {
                connection.setRequestProperty(
                    "Authorization",
                    "Bearer $supabaseKey"
                )
            }

            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty(
                    "Content-Type",
                    "application/json"
                )
                connection.setRequestProperty(
                    "Prefer",
                    "return=minimal"
                )

                connection.outputStream.use {
                    it.write(body.toByteArray(Charsets.UTF_8))
                }
            }

            val responseCode = connection.responseCode

            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader()?.use {
                it.readText()
            } ?: ""

            if (responseCode !in 200..299) {
                val error = try {
                    JSONObject(response).optString("message", response)
                } catch (_: Exception) {
                    response
                }

                throw Exception(
                    "Server error $responseCode: $error"
                )
            }

            return response
        } finally {
            connection.disconnect()
        }
    }

    private fun authHeaderToken(): String = accessToken

    private fun showDialerScreen() {
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(20, 12, 20, 20)
        root.setBackgroundColor(background)

        val header = TextView(this)
        header.text = "PRIME MONEY LOAN\nAUTO DIALER"
        header.textSize = 22f
        header.setTextColor(navy)
        header.gravity = Gravity.CENTER
        header.setPadding(0, 12, 0, 15)
        root.addView(header)

        val employee = TextView(this)
        employee.text = "Employee: ${profile.optString("full_name")}"
        employee.textSize = 15f
        employee.setTextColor(navy)
        root.addView(employee)

        val simButton = Button(this)
        simButton.text = "SELECT SIM: $selectedSimName"
        root.addView(simButton, matchParams())

        simButton.setOnClickListener {
            selectSim(simButton)
        }

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(20, 20, 20, 20)
        card.setBackgroundColor(Color.WHITE)

        customerName = TextView(this)
        customerName.textSize = 23f
        customerName.setTextColor(navy)
        customerName.text = "No lead loaded"
        card.addView(customerName)

        customerMobile = TextView(this)
        customerMobile.textSize = 21f
        customerMobile.setTextColor(green)
        customerMobile.setPadding(0, 12, 0, 5)
        card.addView(customerMobile)

        customerDetails = TextView(this)
        customerDetails.textSize = 15f
        customerDetails.setTextColor(Color.DKGRAY)
        card.addView(customerDetails)

        progressText = TextView(this)
        progressText.textSize = 14f
        progressText.setTextColor(navy)
        progressText.setPadding(0, 15, 0, 0)
        card.addView(progressText)

        root.addView(card, matchParams())

        statusText = TextView(this)
        statusText.text = "Loading assigned leads..."
        statusText.textSize = 15f
        statusText.setTextColor(navy)
        statusText.gravity = Gravity.CENTER
        statusText.setPadding(0, 15, 0, 10)
        root.addView(statusText)

        callButton = Button(this)
        callButton.text = "CALL CURRENT LEAD"
        callButton.setTextColor(Color.WHITE)
        callButton.setBackgroundColor(green)
        root.addView(callButton, matchParams())

        callButton.setOnClickListener {
            if (!callActive && !waitingForDisposition) {
                makeCurrentCall()
            }
        }

        val controls = LinearLayout(this)
        controls.orientation = LinearLayout.HORIZONTAL

        startButton = Button(this)
        startButton.text = "START"
        startButton.setTextColor(Color.WHITE)
        startButton.setBackgroundColor(green)

        pauseButton = Button(this)
        pauseButton.text = "PAUSE"
        pauseButton.setTextColor(Color.WHITE)
        pauseButton.setBackgroundColor(navy)

        stopButton = Button(this)
        stopButton.text = "STOP"
        stopButton.setTextColor(Color.WHITE)
        stopButton.setBackgroundColor(red)

        controls.addView(
            startButton,
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        controls.addView(
            pauseButton,
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        controls.addView(
            stopButton,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        root.addView(controls)

        startButton.setOnClickListener {
            startDialing()
        }

        pauseButton.setOnClickListener {
            pauseDialing()
        }

        stopButton.setOnClickListener {
            stopDialing()
        }

        dispositionBox = LinearLayout(this)
        dispositionBox.orientation = LinearLayout.VERTICAL
        dispositionBox.setPadding(0, 15, 0, 0)
        dispositionBox.visibility = LinearLayout.GONE

        val dispositionTitle = TextView(this)
        dispositionTitle.text = "SELECT CALL DISPOSITION"
        dispositionTitle.textSize = 17f
        dispositionTitle.setTextColor(navy)
        dispositionBox.addView(dispositionTitle)

        dispositionSpinner = Spinner(this)
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            dispositions
        )
        adapter.setDropDownViewResource(
            android.R.layout.simple_spinner_dropdown_item
        )
        dispositionSpinner.adapter = adapter
        dispositionBox.addView(dispositionSpinner)

        remarksInput = EditText(this)
        remarksInput.hint = "Remarks (optional)"
        remarksInput.minLines = 2
        remarksInput.gravity = Gravity.TOP
        dispositionBox.addView(remarksInput, matchParams())

        submitButton = Button(this)
        submitButton.text = "SUBMIT DISPOSITION & NEXT"
        submitButton.setTextColor(Color.WHITE)
        submitButton.setBackgroundColor(green)
        dispositionBox.addView(submitButton, matchParams())

        submitButton.setOnClickListener {
            submitDisposition()
        }

        root.addView(dispositionBox)

        setContentView(root)

        loadAssignedLeads()
    }

    private fun loadAssignedLeads() {
        statusText.text = "Loading your assigned leads..."

        Thread {
            try {
                val employeeId = profile.getString("id")

                val assignmentUrl =
                    "$supabaseUrl/rest/v1/lead_assignments" +
                    "?select=lead_id,assigned_at" +
                    "&employee_id=eq.$employeeId" +
                    "&is_active=eq.true" +
                    "&order=assigned_at.asc"

                val assignments = JSONArray(
                    request(
                        assignmentUrl,
                        "GET",
                        null,
                        authHeaderToken()
                    )
                )

                if (assignments.length() == 0) {
                    throw Exception("No active leads assigned to you.")
                }

                val ids = ArrayList<String>()

                for (i in 0 until assignments.length()) {
                    val id = assignments.getJSONObject(i)
                        .optString("lead_id")

                    if (id.isNotBlank()) {
                        ids.add(id)
                    }
                }

                if (ids.isEmpty()) {
                    throw Exception("No assigned lead IDs found.")
                }

                val idFilter = ids.joinToString(",") { it }

                val leadsUrl =
                    "$supabaseUrl/rest/v1/leads" +
                    "?select=id,customer_name,mobile,city,loan_type,loan_amount,status" +
                    "&id=in.(${idFilter})"

                val result = JSONArray(
                    request(
                        leadsUrl,
                        "GET",
                        null,
                        authHeaderToken()
                    )
                )

                runOnUiThread {
                    leads = result
                    currentIndex = 0

                    if (leads.length() == 0) {
                        statusText.text = "No accessible leads found."
                    } else {
                        showCurrentLead()
                        statusText.text =
                            "${leads.length()} assigned leads loaded."
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text =
                        e.message ?: "Unable to load leads"
                }
            }
        }.start()
    }

    private fun showCurrentLead() {
        if (currentIndex >= leads.length()) {
            customerName.text = "All leads completed"
            customerMobile.text = ""
            customerDetails.text = ""
            progressText.text = ""
            statusText.text = "No more assigned leads."
            callButton.isEnabled = false
            return
        }

        val lead = leads.getJSONObject(currentIndex)

        customerName.text =
            lead.optString("customer_name", "Customer")

        customerMobile.text =
            lead.optString("mobile", "Mobile unavailable")

        customerDetails.text =
            "City: ${lead.optString("city", "-")}\n" +
            "Loan Type: ${lead.optString("loan_type", "-")}\n" +
            "Loan Amount: ${lead.optString("loan_amount", "-")}\n" +
            "Status: ${lead.optString("status", "-")}"

        progressText.text =
            "Lead ${currentIndex + 1} / ${leads.length()}"

        callButton.isEnabled =
            lead.optString("mobile").isNotBlank()

        dispositionBox.visibility = LinearLayout.GONE
    }

    private fun selectSim(simButton: Button) {
        try {
            val telecomManager =
                getSystemService(Context.TELECOM_SERVICE) as TelecomManager

            val accounts = telecomManager.callCapablePhoneAccounts

            if (accounts.isNullOrEmpty()) {
                selectedPhoneAccount = null
                selectedSimName = "Default SIM"
                simButton.text = "SELECT SIM: $selectedSimName"
                Toast.makeText(
                    this,
                    "No selectable SIM found. Default SIM will be used.",
                    Toast.LENGTH_LONG
                ).show()
                return
            }

            val labels = accounts.mapIndexed { index, handle ->
                val account = telecomManager.getPhoneAccount(handle)
                account?.label?.toString() ?: "SIM ${index + 1}"
            }

            AlertDialog.Builder(this)
                .setTitle("Choose SIM")
                .setItems(labels.toTypedArray()) { _, which ->
                    selectedPhoneAccount = accounts[which]
                    selectedSimName = labels[which]
                    simButton.text = "SELECT SIM: $selectedSimName"
                }
                .setNegativeButton("Cancel", null)
                .show()

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "SIM selection unavailable: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun startDialing() {
        if (leads.length() == 0) {
            Toast.makeText(
                this,
                "No assigned leads available",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (waitingForDisposition || callActive) {
            return
        }

        isRunning = true
        isPaused = false

        startButton.isEnabled = false
        pauseButton.isEnabled = true
        stopButton.isEnabled = true

        statusText.text = "Dialing started"

        makeCurrentCall()
    }

    private fun pauseDialing() {
        isPaused = true
        isRunning = false

        startButton.isEnabled = true
        pauseButton.isEnabled = false

        statusText.text =
            "Paused. Current call will not be interrupted."
    }

    private fun stopDialing() {
        isRunning = false
        isPaused = false

        startButton.isEnabled = true
        pauseButton.isEnabled = false

        statusText.text =
            "Stopped. Current call will not be interrupted."
    }

    private fun makeCurrentCall() {
        if (callActive || waitingForDisposition || savingDisposition) {
            return
        }

        if (currentIndex >= leads.length()) {
            showCurrentLead()
            return
        }

        if (!isRunning) {
            statusText.text = "Press START to begin calling."
            return
        }

        val lead = leads.getJSONObject(currentIndex)
        val mobile = lead.optString("mobile").trim()

        if (mobile.isBlank()) {
            statusText.text = "Customer mobile number missing."
            return
        }

        if (
            checkSelfPermission(Manifest.permission.CALL_PHONE) !=
            PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.CALL_PHONE,
                    Manifest.permission.READ_PHONE_STATE
                ),
                1001
            )
            statusText.text =
                "Allow phone permissions, then press START again."
            isRunning = false
            startButton.isEnabled = true
            return
        }

        try {
            val intent = Intent(
                Intent.ACTION_CALL,
                Uri.parse("tel:$mobile")
            )

            selectedPhoneAccount?.let {
                intent.putExtra(
                    TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE,
                    it
                )
            }

            callStartTime = System.currentTimeMillis()
            callWasActive = false
            callActive = true

            statusText.text = "Calling $mobile"

            startCallStateListener()

            startActivity(intent)

        } catch (e: Exception) {
            callActive = false
            statusText.text =
                "Unable to start call: ${e.message}"
        }
    }

    private fun startCallStateListener() {
        try {
            telephonyManager =
                getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager

            telephonyManager?.listen(
                phoneStateListener,
                PhoneStateListener.LISTEN_CALL_STATE
            )
        } catch (_: Exception) {
            statusText.text =
                "Call started. If disconnect is not detected, return to app."
        }
    }

    private val phoneStateListener =
        object : PhoneStateListener() {

            override fun onCallStateChanged(
                state: Int,
                phoneNumber: String?
            ) {
                super.onCallStateChanged(state, phoneNumber)

                if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
                    callWasActive = true
                    callActive = true
                    callStartTime = System.currentTimeMillis()
                }

                if (
                    state == TelephonyManager.CALL_STATE_IDLE &&
                    callWasActive
                ) {
                    callWasActive = false
                    callActive = false

                    callDuration =
                        ((System.currentTimeMillis() - callStartTime) / 1000)
                            .toInt()

                    runOnUiThread {
                        showDisposition()
                    }
                }
            }
        }

    private fun showDisposition() {
        waitingForDisposition = true
        dispositionBox.visibility = LinearLayout.VISIBLE
        statusText.text =
            "Call ended. Select disposition and submit."

        callButton.isEnabled = false
    }

    private fun submitDisposition() {
        if (savingDisposition) return

        if (!waitingForDisposition) {
            Toast.makeText(
                this,
                "No completed call awaiting disposition",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val disposition =
            dispositionSpinner.selectedItem.toString()

        val remarks =
            remarksInput.text.toString().trim()

        savingDisposition = true
        submitButton.isEnabled = false
        statusText.text = "Saving call result..."

        val lead = leads.getJSONObject(currentIndex)
        val leadId = lead.getString("id")
        val employeeId = profile.getString("id")

        Thread {
            try {
                val body = JSONObject()
                body.put("lead_id", leadId)
                body.put("employee_id", employeeId)
                body.put("call_status", disposition)
                body.put("remarks", remarks)
                body.put("duration_seconds", callDuration)
                body.put(
                    "called_at",
                    SimpleDateFormat(
                        "yyyy-MM-dd'T'HH:mm:ssXXX",
                        Locale.US
                    ).format(Date())
                )

                request(
                    "$supabaseUrl/rest/v1/call_logs",
                    "POST",
                    body.toString(),
                    authHeaderToken()
                )

                runOnUiThread {
                    savingDisposition = false
                    submitButton.isEnabled = true
                    waitingForDisposition = false
                    dispositionBox.visibility = LinearLayout.GONE
                    remarksInput.text.clear()

                    currentIndex++
                    showCurrentLead()

                    if (isRunning && !isPaused) {
                        statusText.text = "Next lead..."
                        makeCurrentCall()
                    } else {
                        statusText.text =
                            "Result saved. Press START to continue."
                        startButton.isEnabled = true
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    savingDisposition = false
                    submitButton.isEnabled = true
                    statusText.text =
                        "Save failed: ${e.message}. Please retry."
                }
            }
        }.start()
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

        if (requestCode == 1001) {
            val allGranted =
                grantResults.isNotEmpty() &&
                grantResults.all {
                    it == PackageManager.PERMISSION_GRANTED
                }

            if (allGranted) {
                statusText.text =
                    "Phone permissions granted. Press START."
            } else {
                statusText.text =
                    "Phone permissions are required for calling."
            }
        }
    }

    override fun onDestroy() {
        try {
            telephonyManager?.listen(
                phoneStateListener,
                PhoneStateListener.LISTEN_NONE
            )
        } catch (_: Exception) {
        }

        super.onDestroy()
    }

    private fun matchParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = 10
        }
    }
}
