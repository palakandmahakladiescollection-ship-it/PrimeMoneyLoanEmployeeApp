
package com.primemoneyloan.employee

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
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

    private val supabaseUrl = BuildConfig.SUPABASE_URL
    private val supabaseKey = BuildConfig.SUPABASE_ANON_KEY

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
        title.text = "Prime Money Loan"
        title.textSize = 27f
        title.setTextColor(Color.BLACK)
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
                    val profile = authenticate(email, password)

                    runOnUiThread {
                        showHomeScreen(profile)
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

        val profile = profiles.getJSONObject(0)

        if (profile.optString("role") != "employee") {
            throw Exception("Only employees can login")
        }

        if (!profile.optBoolean("active", false)) {
            throw Exception("Your account is inactive. Contact Admin.")
        }

        profile.put("access_token", accessToken)
        return profile
    }

    private fun request(
        address: String,
        method: String,
        body: String?,
        token: String?
    ): Any {

        val connection = URL(address).openConnection() as HttpURLConnection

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

    private fun showHomeScreen(profile: JSONObject) {
        val name = profile.optString("full_name", "Employee")

        val home = LinearLayout(this)
        home.orientation = LinearLayout.VERTICAL
        home.gravity = Gravity.CENTER
        home.setPadding(32, 32, 32, 32)

        val title = TextView(this)
        title.text = "Prime Money Loan"
        title.textSize = 26f
        title.setTextColor(Color.BLACK)

        val welcome = TextView(this)
        welcome.text = "Welcome, $name"
        welcome.textSize = 21f

        val logout = Button(this)
        logout.text = "LOGOUT"

        logout.setOnClickListener {
            showLoginScreen()
        }

        home.addView(title)
        home.addView(welcome)
        home.addView(logout)

        setContentView(home)
    }
}
