package com.pawsmap

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

class AboutActivity : AppCompatActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "About PawsMap"
        setContentView(R.layout.activity_about)

        findViewById<MaterialButton>(R.id.btnGitHub).setOnClickListener {
            openUrl("https://github.com/mawek28/PawsMap")
        }
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(this, "No browser found to open link", Toast.LENGTH_SHORT).show() }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}