package com.pawsmap

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private var map: GoogleMap? = null
    private val categories = arrayOf("Needs Help", "Feeding Spot", "Up for Adoption")
    private val hues = floatArrayOf(
        BitmapDescriptorFactory.HUE_RED,
        BitmapDescriptorFactory.HUE_ORANGE,
        BitmapDescriptorFactory.HUE_GREEN
    )
    private val catColorRes = intArrayOf(R.color.cat_help, R.color.cat_feed, R.color.cat_adopt)

    private var allReports: List<JSONObject> = emptyList()
    private var activeFilter: String? = null
    private val shown = mutableListOf<Marker>()

    private lateinit var tvCount: TextView
    private lateinit var btnRefresh: ImageButton
    private lateinit var progressLoading: ProgressBar
    private lateinit var topOverlay: View

    private val location by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val permission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
            if (r.values.any { it }) showMyLocation()
            else showMessage("Allow location to see and report nearby animals")
        }

    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            loadReports()
            handler.postDelayed(this, 30_000)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        supportActionBar?.hide()
        setContentView(R.layout.activity_main)

        tvCount = findViewById(R.id.tvCount)
        btnRefresh = findViewById(R.id.btnRefresh)
        progressLoading = findViewById(R.id.progressLoading)
        topOverlay = findViewById(R.id.topOverlay)

        btnRefresh.setOnClickListener { loadReports() }
        findViewById<ImageButton>(R.id.btnAbout).setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
        findViewById<ExtendedFloatingActionButton>(R.id.fabReport).setOnClickListener {
            reportForm()
        }
        findViewById<FloatingActionButton>(R.id.fabLocation).setOnClickListener {
            if (hasLocationPermission()) showMyLocation()
            else permission.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
        }

        setupFilterChips()

        val fragment = SupportMapFragment.newInstance()
        supportFragmentManager.beginTransaction().replace(R.id.mapContainer, fragment).commit()
        fragment.getMapAsync { m ->
            map = m
            m.uiSettings.isMyLocationButtonEnabled = false
            m.uiSettings.isMapToolbarEnabled = false
            m.uiSettings.isCompassEnabled = true
            applyMapPadding()

            m.setInfoWindowAdapter(object : GoogleMap.InfoWindowAdapter {
                override fun getInfoWindow(marker: Marker): View? {
                    val r = marker.tag as? JSONObject ?: return null
                    val v = layoutInflater.inflate(R.layout.view_info_window, null)
                    val cat = r.optString("category", categories[0])
                    v.findViewById<TextView>(R.id.tvInfoCategory).apply {
                        text = cat
                        backgroundTintList = ColorStateList.valueOf(categoryColor(cat))
                    }
                    v.findViewById<TextView>(R.id.tvInfoDesc).text = r.optString("description")
                    v.findViewById<TextView>(R.id.tvInfoMeta).text =
                        "${r.optString("username")} • ${r.optString("created_at")}"
                    return v
                }

                override fun getInfoContents(marker: Marker): View? = null
            })

            m.setOnInfoWindowClickListener { marker ->
                (marker.tag as? JSONObject)?.let { showReportDetail(it) }
            }

            permission.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
            loadReports()
        }

        topOverlay.post { applyMapPadding() }
    }

    private fun applyMapPadding() {
        val top = topOverlay.height.takeIf { it > 0 } ?: dp(120)
        map?.setPadding(0, top + dp(4), 0, dp(88))
    }

    private fun setupFilterChips() {
        val group = findViewById<ChipGroup>(R.id.chipFilter)
        val entries = listOf(
            Triple(findViewById<Chip>(R.id.chipAll), null, R.color.teal_primary),
            Triple(findViewById<Chip>(R.id.chipHelp), categories[0], catColorRes[0]),
            Triple(findViewById<Chip>(R.id.chipFeed), categories[1], catColorRes[1]),
            Triple(findViewById<Chip>(R.id.chipAdopt), categories[2], catColorRes[2])
        )

        fun style() {
            val white = ContextCompat.getColor(this, R.color.white)
            val ink = ContextCompat.getColor(this, R.color.text_primary)
            val border = ContextCompat.getColor(this, R.color.divider)
            for ((chip, _, colorRes) in entries) {
                val accent = ContextCompat.getColor(this, colorRes)
                if (chip.isChecked) {
                    chip.chipBackgroundColor = ColorStateList.valueOf(accent)
                    chip.chipStrokeColor = ColorStateList.valueOf(accent)
                    chip.setTextColor(white)
                    chip.chipIconTint = ColorStateList.valueOf(white)
                } else {
                    chip.chipBackgroundColor = ColorStateList.valueOf(white)
                    chip.chipStrokeColor = ColorStateList.valueOf(border)
                    chip.setTextColor(ink)
                    chip.chipIconTint = ColorStateList.valueOf(accent)
                }
            }
        }

        style()
        group.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull()
            activeFilter = entries.firstOrNull { it.first.id == id }?.second
            style()
            renderMarkers()
        }
    }

    private fun styleFormChips(group: ChipGroup, mapChips: List<Pair<Chip, Int>>) {
        val white = ContextCompat.getColor(this, R.color.white)
        val ink = ContextCompat.getColor(this, R.color.text_primary)
        val border = ContextCompat.getColor(this, R.color.divider)

        fun update() {
            for ((chip, colorRes) in mapChips) {
                val accent = ContextCompat.getColor(this, colorRes)
                if (chip.isChecked) {
                    chip.chipBackgroundColor = ColorStateList.valueOf(accent)
                    chip.chipStrokeColor = ColorStateList.valueOf(accent)
                    chip.setTextColor(white)
                    chip.chipIconTint = ColorStateList.valueOf(white)
                } else {
                    chip.chipBackgroundColor = ColorStateList.valueOf(white)
                    chip.chipStrokeColor = ColorStateList.valueOf(border)
                    chip.setTextColor(ink)
                    chip.chipIconTint = ColorStateList.valueOf(accent)
                }
            }
        }

        update()
        group.setOnCheckedStateChangeListener { _, _ -> update() }
    }

    private fun categoryColor(cat: String): Int {
        val idx = categories.indexOf(cat).coerceAtLeast(0)
        return ContextCompat.getColor(this, catColorRes[idx])
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun onResume() {
        super.onResume()
        handler.post(refresh)
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        super.onPause()
    }

    @SuppressLint("MissingPermission")
    private fun showMyLocation() {
        map?.isMyLocationEnabled = true
        location.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener {
                if (it != null) {
                    map?.animateCamera(
                        CameraUpdateFactory.newLatLngZoom(LatLng(it.latitude, it.longitude), 16f)
                    )
                }
            }
    }

    private fun request(body: JSONObject? = null): String {
        val c = URL("${BuildConfig.SERVER_URL}/api/reports").openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        try {
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            check(c.responseCode in 200..299) { "Server error ${c.responseCode}" }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun setLoading(loading: Boolean) {
        btnRefresh.visibility = if (loading) View.INVISIBLE else View.VISIBLE
        progressLoading.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun loadReports() {
        if (map == null) return
        setLoading(true)
        thread {
            try {
                val list = JSONArray(request())
                val parsed = MutableList(list.length()) { list.getJSONObject(it) }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    allReports = parsed
                    renderMarkers()
                    setLoading(false)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setLoading(false)
                    tvCount.text = "Offline — tap refresh"
                    showMessage("Can't load reports. Check your connection.")
                }
            }
        }
    }

    private fun renderMarkers() {
        val openId = (shown.firstOrNull { it.isInfoWindowShown }?.tag as? JSONObject)?.optInt("id", -1)
        shown.forEach { it.remove() }
        shown.clear()

        val filtered = if (activeFilter == null) allReports
        else allReports.filter { it.optString("category") == activeFilter }

        for (r in filtered) {
            val cat = r.optString("category", categories[0])
            val marker = map?.addMarker(
                MarkerOptions()
                    .position(LatLng(r.getDouble("lat"), r.getDouble("lng")))
                    .title(cat)
                    .icon(BitmapDescriptorFactory.defaultMarker(hues[categories.indexOf(cat).coerceAtLeast(0)]))
            ) ?: continue
            marker.tag = r
            if (openId != null && openId != -1 && r.optInt("id", -2) == openId) {
                marker.showInfoWindow()
            }
            shown.add(marker)
        }

        tvCount.text = when {
            allReports.isEmpty() -> "No reports yet"
            activeFilter == null -> "${allReports.size} ${if (allReports.size == 1) "report" else "reports"} on map"
            else -> "${filtered.size} of ${allReports.size} shown"
        }
    }

    private fun showReportDetail(r: JSONObject) {
        val sheet = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.sheet_report_detail, null)
        sheet.setContentView(view)
        sheet.behavior.skipCollapsed = true
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED

        val cat = r.optString("category", categories[0])
        val lat = r.getDouble("lat")
        val lng = r.getDouble("lng")
        val place = r.optString("location", "").trim()

        view.findViewById<TextView>(R.id.tvDetailCategory).apply {
            text = cat
            backgroundTintList = ColorStateList.valueOf(categoryColor(cat))
        }
        view.findViewById<TextView>(R.id.tvDetailDesc).text = r.optString("description")
        view.findViewById<TextView>(R.id.tvDetailUser).text = r.optString("username", "Anonymous")
        view.findViewById<TextView>(R.id.tvDetailTime).text = r.optString("created_at", "-")

        val rowLoc = view.findViewById<View>(R.id.rowDetailLocation)
        if (place.isNotEmpty() && place != "Unknown") {
            rowLoc.visibility = View.VISIBLE
            view.findViewById<TextView>(R.id.tvDetailLocation).text = place
        } else {
            rowLoc.visibility = View.GONE
        }

        view.findViewById<TextView>(R.id.tvDetailCoords).text =
            String.format(Locale.US, "%.5f, %.5f", lat, lng)

        view.findViewById<MaterialButton>(R.id.btnCloseDetail).setOnClickListener { sheet.dismiss() }
        view.findViewById<MaterialButton>(R.id.btnDirections).setOnClickListener {
            val geo = Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(cat)})")
            val mapsIntent = Intent(Intent.ACTION_VIEW, geo).apply {
                setPackage("com.google.android.apps.maps")
            }
            runCatching { startActivity(mapsIntent) }
                .recoverCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$lat,$lng")))
                }
                .onFailure { showMessage("No maps app found") }
        }

        sheet.show()
    }

    private fun reportForm() {
        val sheet = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.sheet_report_form, null)
        sheet.setContentView(view)
        @Suppress("DEPRECATION")
        sheet.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        sheet.behavior.skipCollapsed = true
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED

        val chipGroup = view.findViewById<ChipGroup>(R.id.chipGroupCategory)
        styleFormChips(
            chipGroup,
            listOf(
                view.findViewById<Chip>(R.id.chipFormHelp) to catColorRes[0],
                view.findViewById<Chip>(R.id.chipFormFeed) to catColorRes[1],
                view.findViewById<Chip>(R.id.chipFormAdopt) to catColorRes[2]
            )
        )

        val tilName = view.findViewById<TextInputLayout>(R.id.tilName)
        val etName = view.findViewById<TextInputEditText>(R.id.etName)
        val tilDesc = view.findViewById<TextInputLayout>(R.id.tilDesc)
        val etDesc = view.findViewById<TextInputEditText>(R.id.etDesc)
        val tvError = view.findViewById<TextView>(R.id.tvFormError)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnCancel)
        val btnSend = view.findViewById<MaterialButton>(R.id.btnSend)
        val progress = view.findViewById<ProgressBar>(R.id.progressSend)

        btnCancel.setOnClickListener { sheet.dismiss() }
        btnSend.setOnClickListener {
            val n = etName.text?.toString()?.trim().orEmpty()
            val d = etDesc.text?.toString()?.trim().orEmpty()
            tilName.error = null
            tilDesc.error = null
            tvError.visibility = View.GONE

            if (n.isEmpty()) {
                tilName.error = "Enter your name"
                return@setOnClickListener
            }
            if (d.length < 5) {
                tilDesc.error = "Describe the animal (and contact info for adoption)"
                return@setOnClickListener
            }

            val cat = when (chipGroup.checkedChipId) {
                R.id.chipFormFeed -> categories[1]
                R.id.chipFormAdopt -> categories[2]
                else -> categories[0]
            }

            btnSend.isEnabled = false
            btnSend.text = ""
            progress.visibility = View.VISIBLE
            submit(n, cat, d, sheet, btnSend, progress, tvError)
        }

        sheet.show()
    }

    @SuppressLint("MissingPermission")
    private fun submit(
        name: String,
        cat: String,
        desc: String,
        sheet: BottomSheetDialog,
        send: MaterialButton,
        progress: ProgressBar,
        tvError: TextView
    ) {
        fun fail(msg: String) {
            if (isFinishing || isDestroyed) return
            send.isEnabled = true
            send.text = "Send Report"
            progress.visibility = View.GONE
            tvError.text = msg
            tvError.visibility = View.VISIBLE
        }

        try {
            location.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnFailureListener { fail("Can't get your location. Try again.") }
                .addOnSuccessListener { loc ->
                    if (loc == null) {
                        fail("Turn on GPS and try again.")
                        return@addOnSuccessListener
                    }
                    thread {
                        try {
                            val place = runCatching {
                                @Suppress("DEPRECATION")
                                Geocoder(this, Locale.getDefault())
                                    .getFromLocation(loc.latitude, loc.longitude, 1)
                                    ?.firstOrNull()?.getAddressLine(0)
                            }.getOrNull() ?: "Unknown"

                            request(
                                JSONObject()
                                    .put("username", name)
                                    .put("category", cat)
                                    .put("description", desc)
                                    .put("lat", loc.latitude)
                                    .put("lng", loc.longitude)
                                    .put("location", place)
                                    .put("device", "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
                            )
                            runOnUiThread {
                                if (isFinishing || isDestroyed) return@runOnUiThread
                                if (sheet.isShowing) sheet.dismiss()
                                showMessage("Report sent!")
                                loadReports()
                            }
                        } catch (e: Exception) {
                            runOnUiThread { fail("Report not sent. Check your connection.") }
                        }
                    }
                }
        } catch (e: SecurityException) {
            fail("Allow location permission first.")
        }
    }

    private fun showMessage(msg: String) {
        Snackbar.make(findViewById(R.id.rootLayout), msg, Snackbar.LENGTH_SHORT)
            .setAnchorView(R.id.fabReport)
            .show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}