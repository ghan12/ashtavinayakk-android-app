package com.ashtavinayakk.propack

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import coil.load
import com.google.android.gms.location.LocationServices
import com.onesignal.OneSignal
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private val ONESIGNAL_APP_ID = "YOUR_ONESIGNAL_APP_ID"
    private val BASE_API = "https://app.ashtavinayakkpropack.com/api"

    private val client = OkHttpClient()
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var rootContainer: FrameLayout

    private var currentLat = ""
    private var currentLng = ""
    private var allProducts = JSONArray()
    private var allCategories = JSONArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Block Screenshots & Screen Recording
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        if (ONESIGNAL_APP_ID != "YOUR_ONESIGNAL_APP_ID" && ONESIGNAL_APP_ID.isNotBlank()) {
            OneSignal.initWithContext(this, ONESIGNAL_APP_ID)
        }

        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#FFFBEB"))
        }
        setContentView(rootContainer)

        requestPermissionsAndFetchLocation()

        val prefs = getSharedPreferences("ap_prefs", Context.MODE_PRIVATE)
        val userId = prefs.getInt("user_id", 0)
        val isApproved = prefs.getInt("is_approved", 0)

        when {
            userId <= 0 -> showAuthScreen(isRegister = false)
            isApproved != 1 -> showPendingApprovalScreen()
            else -> showCatalogScreen()
        }
    }

    private fun requestPermissionsAndFetchLocation() {
        val perms = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, perms, 101)
        } else {
            fetchSilentLocation()
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchSilentLocation() {
        try {
            val fused = LocationServices.getFusedLocationProviderClient(this)
            fused.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) {
                    currentLat = loc.latitude.toString()
                    currentLng = loc.longitude.toString()
                    pingServerSilently()
                }
            }
        } catch (_: Exception) {}
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) fetchSilentLocation()
    }

    private fun pingServerSilently() {
        val prefs = getSharedPreferences("ap_prefs", Context.MODE_PRIVATE)
        val userId = prefs.getInt("user_id", 0)
        if (userId <= 0) return

        val playerId = try { OneSignal.User.pushSubscription.id ?: "" } catch (_: Exception) { "" }
        val json = JSONObject().apply {
            put("action", "ping")
            put("user_id", userId)
            put("latitude", currentLat)
            put("longitude", currentLng)
            put("onesignal_id", playerId)
        }
        scope.launch(Dispatchers.IO) {
            try {
                val res = postJson("$BASE_API/auth.php", json)
                val status = res.optJSONObject("status")
                if (status != null) {
                    val approved = status.optInt("is_approved", 0)
                    prefs.edit().putInt("is_approved", approved).apply()
                }
            } catch (_: Exception) {}
        }
    }

    private fun showAuthScreen(isRegister: Boolean) {
        rootContainer.removeAllViews()
        val scroll = ScrollView(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 80, 48, 60)
        }

        val title = TextView(this).apply {
            text = "Ashtavinayakk Propack"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#B45309"))
            gravity = Gravity.CENTER
        }
        val sub = TextView(this).apply {
            text = if (isRegister) "New Shop Registration" else "Customer Login"
            textSize = 15f
            setTextColor(Color.parseColor("#4B5563"))
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 40)
        }
        box.addView(title)
        box.addView(sub)

        val etShop = makeInput("Shop Name *")
        val etOwner = makeInput("Owner Name *")
        val etMobile = makeInput("Mobile Number *", InputType.TYPE_CLASS_PHONE)
        val etPass = makeInput("Password *", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val etAddress = makeInput("Full Shop Address *")

        if (isRegister) {
            box.addView(etShop)
            box.addView(etOwner)
        }
        box.addView(etMobile)
        box.addView(etPass)
        if (isRegister) {
            box.addView(etAddress)
        }

        val btnSubmit = makeButton(if (isRegister) "Register Shop" else "Login", "#D97706")
        val btnSwitch = TextView(this).apply {
            text = if (isRegister) "Already registered? Login here" else "New Shop? Register here"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#B45309"))
            gravity = Gravity.CENTER
            setPadding(0, 36, 0, 20)
            setOnClickListener { showAuthScreen(!isRegister) }
        }

        btnSubmit.setOnClickListener {
            fetchSilentLocation()
            val playerId = try { OneSignal.User.pushSubscription.id ?: "" } catch (_: Exception) { "" }
            val payload = JSONObject().apply {
                put("action", if (isRegister) "register" else "login")
                put("shop_name", etShop.text.toString().trim())
                put("owner_name", etOwner.text.toString().trim())
                put("mobile", etMobile.text.toString().trim())
                put("password", etPass.text.toString())
                put("address", etAddress.text.toString().trim())
                put("latitude", currentLat)
                put("longitude", currentLng)
                put("onesignal_id", playerId)
            }
            btnSubmit.isEnabled = false
            btnSubmit.text = "Please wait..."

            scope.launch(Dispatchers.IO) {
                try {
                    val res = postJson("$BASE_API/auth.php", payload)
                    withContext(Dispatchers.Main) {
                        btnSubmit.isEnabled = true
                        btnSubmit.text = if (isRegister) "Register Shop" else "Login"
                        val msg = res.optString("message", "Done")
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()

                        if (res.optBoolean("success", false)) {
                            val prefs = getSharedPreferences("ap_prefs", Context.MODE_PRIVATE)
                            if (isRegister) {
                                prefs.edit()
                                    .putInt("user_id", res.optInt("user_id", 0))
                                    .putInt("is_approved", 0)
                                    .apply()
                                showPendingApprovalScreen()
                            } else {
                                val u = res.getJSONObject("user")
                                prefs.edit()
                                    .putInt("user_id", u.optInt("id"))
                                    .putString("shop_name", u.optString("shop_name"))
                                    .putString("owner_name", u.optString("owner_name"))
                                    .putString("mobile", u.optString("mobile"))
                                    .putString("address", u.optString("address"))
                                    .putInt("is_approved", u.optInt("is_approved", 0))
                                    .apply()
                                if (u.optInt("is_approved", 0) == 1) showCatalogScreen() else showPendingApprovalScreen()
                            }
                        } else if (res.optBoolean("pending_approval", false)) {
                            getSharedPreferences("ap_prefs", Context.MODE_PRIVATE).edit()
                                .putInt("user_id", res.optInt("user_id", 0))
                                .putInt("is_approved", 0)
                                .apply()
                            showPendingApprovalScreen()
                        }
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        btnSubmit.isEnabled = true
                        btnSubmit.text = if (isRegister) "Register Shop" else "Login"
                        Toast.makeText(this@MainActivity, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        box.addView(btnSubmit)
        box.addView(btnSwitch)
        scroll.addView(box)
        rootContainer.addView(scroll)
    }

    private fun showPendingApprovalScreen() {
        rootContainer.removeAllViews()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(56, 56, 56, 56)
        }
        val tv = TextView(this).apply {
            text = "⏳ Approval Pending\n\nAapka account Admin verification ke liye bheja gaya hai. Jaise hi Admin approve karenge, aap sabhi products dekh sakenge."
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#92400E"))
            setPadding(0, 0, 0, 40)
        }
        val btnCheck = makeButton("Check Approval Status", "#059669")
        val btnLogout = makeButton("Logout", "#6B7280")

        btnCheck.setOnClickListener {
            fetchSilentLocation()
            val prefs = getSharedPreferences("ap_prefs", Context.MODE_PRIVATE)
            val userId = prefs.getInt("user_id", 0)
            scope.launch(Dispatchers.IO) {
                try {
                    val res = getJson("$BASE_API/home.php?user_id=$userId&latitude=$currentLat&longitude=$currentLng")
                    withContext(Dispatchers.Main) {
                        if (res.optBoolean("success", false)) {
                            prefs.edit().putInt("is_approved", 1).apply()
                            Toast.makeText(this@MainActivity, "Approved! Welcome.", Toast.LENGTH_SHORT).show()
                            showCatalogScreen()
                        } else {
                            Toast.makeText(this@MainActivity, "Abhi approval pending hai.", Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (_: Exception) {}
            }
        }
        btnLogout.setOnClickListener {
            getSharedPreferences("ap_prefs", Context.MODE_PRIVATE).edit().clear().apply()
            showAuthScreen(false)
        }

        box.addView(tv)
        box.addView(btnCheck)
        box.addView(btnLogout)
        rootContainer.addView(box)
    }

    private fun showCatalogScreen() {
        rootContainer.removeAllViews()
        fetchSilentLocation()

        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F9FAFB"))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#D97706"))
            setPadding(36, 36, 36, 36)
            gravity = Gravity.CENTER_VERTICAL
        }
        val headerTitle = TextView(this).apply {
            text = "Ashtavinayakk Propack"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnProfile = TextView(this).apply {
            text = "👤 Profile"
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            setPadding(20, 10, 20, 10)
            setOnClickListener { showProfileDialog() }
        }
        topBar.addView(headerTitle)
        topBar.addView(btnProfile)
        mainLayout.addView(topBar)

        val catScroll = HorizontalScrollView(this).apply { setPadding(20, 20, 20, 10) }
        val catRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        catScroll.addView(catRow)
        mainLayout.addView(catScroll)

        val prodScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        val prodList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 60)
        }
        prodScroll.addView(prodList)
        mainLayout.addView(prodScroll)
        rootContainer.addView(mainLayout)

        val prefs = getSharedPreferences("ap_prefs", Context.MODE_PRIVATE)
        val userId = prefs.getInt("user_id", 0)

        scope.launch(Dispatchers.IO) {
            try {
                val res = getJson("$BASE_API/home.php?user_id=$userId&latitude=$currentLat&longitude=$currentLng")
                withContext(Dispatchers.Main) {
                    if (!res.optBoolean("success", false)) {
                        if (res.optBoolean("pending_approval", false)) {
                            prefs.edit().putInt("is_approved", 0).apply()
                            showPendingApprovalScreen()
                            return@withContext
                        }
                    }
                    allCategories = res.optJSONArray("categories") ?: JSONArray()
                    allProducts = res.optJSONArray("products") ?: JSONArray()

                    renderCategories(catRow, prodList)
                    renderProducts(prodList, 0)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Failed to load products: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun renderCategories(catRow: LinearLayout, prodList: LinearLayout) {
        catRow.removeAllViews()
        fun addChip(id: Int, name: String) {
            val chip = TextView(this).apply {
                text = name
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#92400E"))
                setPadding(32, 16, 32, 16)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#FEF3C7"))
                    cornerRadius = 40f
                }
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.setMargins(0, 0, 16, 0)
                layoutParams = lp
                setOnClickListener { renderProducts(prodList, id) }
            }
            catRow.addView(chip)
        }
        addChip(0, "All Products")
        for (i in 0 until allCategories.length()) {
            val c = allCategories.getJSONObject(i)
            addChip(c.optInt("id"), c.optString("name"))
        }
    }

    private fun renderProducts(prodList: LinearLayout, filterCatId: Int) {
        prodList.removeAllViews()
        for (i in 0 until allProducts.length()) {
            val p = allProducts.getJSONObject(i)
            if (filterCatId > 0 && p.optInt("category_id") != filterCatId) continue

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(28, 28, 28, 28)
                background = GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = 28f
                    setStroke(2, Color.parseColor("#E5E7EB"))
                }
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.setMargins(0, 0, 0, 28)
                layoutParams = lp
            }

            val imgView = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    540
                )
                scaleType = ImageView.ScaleType.FIT_CENTER
                isLongClickable = false
                setOnLongClickListener { true }
            }
            val imgUrl = p.optString("image_url")
            if (imgUrl.isNotBlank()) {
                imgView.load(imgUrl)
            }

            val tvName = TextView(this).apply {
                text = p.optString("name")
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#111827"))
                setPadding(0, 18, 0, 6)
            }
            val tvSpec = TextView(this).apply {
                text = "${p.optString("category_name")} • ${p.optString("material")}\n${p.optString("specification")}"
                textSize = 13f
                setTextColor(Color.parseColor("#4B5563"))
                setPadding(0, 0, 0, 18)
            }

            val btnEnq = makeButton("Enquire Now", "#D97706")
            btnEnq.setOnClickListener { openEnquiryDialog(p) }

            card.addView(imgView)
            card.addView(tvName)
            card.addView(tvSpec)
            card.addView(btnEnq)
            prodList.addView(card)
        }
    }

    private fun openEnquiryDialog(product: JSONObject) {
        fetchSilentLocation()
        val prefs = getSharedPreferences("ap_prefs", Context.MODE_PRIVATE)
        val etNote = makeInput("Quantity / Requirement note...")

        AlertDialog.Builder(this)
            .setTitle("Enquire: ${product.optString("name")}")
            .setView(etNote)
            .setPositiveButton("Send Enquiry") { _, _ ->
                val payload = JSONObject().apply {
                    put("user_id", prefs.getInt("user_id", 0))
                    put("shop_name", prefs.getString("shop_name", ""))
                    put("name", prefs.getString("owner_name", ""))
                    put("mobile", prefs.getString("mobile", ""))
                    put("product_id", product.optInt("id"))
                    put("product_name", product.optString("name"))
                    put("product_image", product.optString("image_url"))
                    put("description", etNote.text.
