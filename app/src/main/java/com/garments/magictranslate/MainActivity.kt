package com.garments.magictranslate

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private val langNames = arrayOf("English", "Russian", "Spanish", "French", "German", "Italian", "Portuguese", "Dutch", "Polish", "Turkish", "Arabic", "Chinese (Simplified)", "Japanese", "Korean", "Hindi", "Urdu", "Indonesian", "Malay", "Vietnamese", "Thai", "Swedish", "Danish", "Norwegian", "Greek", "Czech", "Ukrainian", "Romanian")
    private val langCodes = arrayOf("en", "ru", "es", "fr", "de", "it", "pt", "nl", "pl", "tr", "ar", "zh-CN", "ja", "ko", "hi", "ur", "id", "ms", "vi", "th", "sv", "da", "no", "el", "cs", "uk", "ro")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val prefs = getSharedPreferences("magic_prefs", MODE_PRIVATE)
        val spinner = findViewById<Spinner>(R.id.langSpinner)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, langNames)
        val savedCode = prefs.getString("buyer_lang", "en")
        val idx = langCodes.indexOf(savedCode)
        if (idx >= 0) spinner.setSelection(idx)

        val apiInput = findViewById<EditText>(R.id.apiKeyInput)
        apiInput.setText(prefs.getString("gemini_key", ""))

        findViewById<Button>(R.id.btnOverlayPerm).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        }

        findViewById<Button>(R.id.btnAccessPerm).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnStartBubble).setOnClickListener {
            val selectedCode = langCodes[spinner.selectedItemPosition]
            prefs.edit()
                .putString("gemini_key", apiInput.text.toString().trim())
                .putString("buyer_lang", selectedCode)
                .apply()
            startService(Intent(this, FloatingTranslateService::class.java))
        }
    }
}
