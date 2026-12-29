package com.pawsmap

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Intent
import android.location.Geocoder
import android.os.*
import android.view.*
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.*
import com.google.android.gms.maps.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private var map: GoogleMap? = null
    private val categories = arrayOf("Needs Help", "Feeding Spot", "Up for Adoption")
    private val hues = floatArrayOf(BitmapDescriptorFactory.HUE_RED, BitmapDescriptorFactory.HUE_ORANGE, BitmapDescriptorFactory.HUE_GREEN)
    private val location by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) showMyLocation() else toast("Allow location to see and report nearby animals")
    }
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() { loadReports(); handler.postDelayed(this, 30_000) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val holder = FrameLayout(this).apply { id = View.generateViewId() }
        root.addView(holder, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(Button(this).apply { text = "Report a stray here"; setOnClickListener { reportForm() } })
        setContentView(root)
        val fragment = SupportMapFragment.newInstance()
        supportFragmentManager.beginTransaction().replace(holder.id, fragment).commit()
        fragment.getMapAsync { m ->
            map = m
            m.setInfoWindowAdapter(object : GoogleMap.InfoWindowAdapter {
                override fun getInfoWindow(marker: Marker): View? = null
                override fun getInfoContents(marker: Marker) = TextView(this@MainActivity).apply {
                    setTextColor(android.graphics.Color.BLACK)
                    maxWidth = 700
                    text = "${marker.title}\n${marker.snippet}"
                }
            })
            permission.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
            loadReports()
        }
    }

    override fun onResume() { super.onResume(); handler.post(refresh) }
    override fun onPause() { handler.removeCallbacks(refresh); super.onPause() }

    @SuppressLint("MissingPermission")
    private fun showMyLocation() {
        map?.isMyLocationEnabled = true
        location.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).addOnSuccessListener {
            if (it != null) map?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.latitude, it.longitude), 16f))
        }
    }

    private fun request(body: JSONObject? = null): String {
        val c = URL("${BuildConfig.SERVER_URL}/api/reports").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        try {
            if (body != null) {
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            check(c.responseCode in 200..299) { "Server error ${c.responseCode}" }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun loadReports() {
        if (map == null) return
        thread {
            try {
                val list = JSONArray(request())
                runOnUiThread {
                    // Keep an open info window from vanishing on each refresh
                    val open = shown.firstOrNull { it.isInfoWindowShown }?.tag
                    shown.forEach { it.remove() }; shown.clear()
                    for (i in 0 until list.length()) {
                        val r = list.getJSONObject(i)
                        val cat = r.getString("category")
                        val marker = map?.addMarker(MarkerOptions()
                            .position(LatLng(r.getDouble("lat"), r.getDouble("lng")))
                            .title(cat)
                            .snippet("${r.getString("description")}\nReported by ${r.getString("username")}\n${r.getString("created_at")}")
                            .icon(BitmapDescriptorFactory.defaultMarker(hues[categories.indexOf(cat).coerceAtLeast(0)]))) ?: continue
                        marker.tag = r.getInt("id")
                        if (marker.tag == open) marker.showInfoWindow()
                        shown.add(marker)
                    }
                }
            } catch (e: Exception) { runOnUiThread { toast("Can't load reports. Check your connection.") } }
        }
    }
    private val shown = mutableListOf<Marker>()

    private fun reportForm() {
        val name = EditText(this).apply { hint = "Your name" }
        val spinner = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, categories) }
        val desc = EditText(this).apply { hint = "Animal, colour, condition, number, contact" }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 0)
            addView(name); addView(spinner); addView(desc)
        }
        val dialog = AlertDialog.Builder(this).setTitle("Report a stray").setView(form)
            .setPositiveButton("Send report", null).setNegativeButton("Cancel", null).show()
        val send = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        send.setOnClickListener {
            val n = name.text.toString().trim()
            val d = desc.text.toString().trim()
            if (n.isEmpty()) { name.error = "Enter your name"; return@setOnClickListener }
            if (d.length < 5) { desc.error = "Describe the animal (and a contact for adoption)"; return@setOnClickListener }
            send.isEnabled = false
            submit(n, categories[spinner.selectedItemPosition], d, dialog, send)
        }
    }

    @SuppressLint("MissingPermission")
    private fun submit(name: String, cat: String, desc: String, dialog: AlertDialog, send: Button) {
        fun fail(msg: String) { toast(msg); send.isEnabled = true }
        try {
            location.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnFailureListener { fail("Can't get your location") }
                .addOnSuccessListener { loc ->
                    if (loc == null) { fail("Turn on GPS and try again"); return@addOnSuccessListener }
                    thread {
                        try {
                            val place = runCatching {
                                @Suppress("DEPRECATION")
                                Geocoder(this, Locale.getDefault()).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()?.getAddressLine(0)
                            }.getOrNull() ?: "Unknown"
                            request(JSONObject().put("username", name).put("category", cat).put("description", desc)
                                .put("lat", loc.latitude).put("lng", loc.longitude).put("location", place)
                                .put("device", "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"))
                            runOnUiThread { dialog.dismiss(); toast("Report sent"); loadReports() }
                        } catch (e: Exception) { runOnUiThread { fail("Report not sent. Check your connection.") } }
                    }
                }
        } catch (e: SecurityException) { fail("Allow location permission first") }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add("Refresh"); menu.add("About"); return true
    }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.title == "About") startActivity(Intent(this, AboutActivity::class.java)) else loadReports()
        return true
    }
}
