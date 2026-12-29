package com.pawsmap

import android.os.Bundle
import android.text.util.Linkify
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class AboutActivity : AppCompatActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val about = TextView(this).apply {
            setPadding(48, 48, 48, 48); textSize = 17f
            text = """PawsMap: Community Stray Animal Map

Group: RCDCS2405B
Programme Code: ICT602

Developers:

1. MOHAMED ALWEEN BIN AGUS SALIM, 2024642668
2. MOHAMAD AMIRHAKIM BIN AZHAR, 2024670542 
3. ZAHIN NOR PATWA BIN ZAKUAN, 2024649372
4. MUHAMAD ASYHRAF BIN KHAIRUL AZMI, 2024275464

© 2026 PawsMap Team. All rights reserved.

Website:
https://github.com/mawek28/PawsMap"""
            Linkify.addLinks(this, Linkify.WEB_URLS)
        }
        setContentView(ScrollView(this).apply { addView(about) })
    }
    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
