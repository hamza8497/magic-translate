package com.garments.magictranslate

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread
import kotlin.math.abs

class FloatingTranslateService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var barView: View
    private lateinit var params: WindowManager.LayoutParams
    private val activeOverlays = mutableListOf<View>()
    private var overlaysVisible = false

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        barView = LayoutInflater.from(this).inflate(R.layout.floating_bubble, null)

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getMetrics(metrics)
        val screenWidth = metrics.widthPixels

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = screenWidth - 90
        params.y = 320
        wm.addView(barView, params)

        val btnAi = barView.findViewById<View>(R.id.btnSmallAi)
        val btnTr = barView.findViewById<View>(R.id.btnSmallTranslate)

        attachDragAndClick(btnAi, screenWidth) {
            writeAiReplyInsideChatBox()
        }

        attachDragAndClick(btnTr, screenWidth) {
            val typed = ScreenTextAccessibilityService.getEditableText()
            if (typed.isNotBlank()) {
                translateInsideChatBox(typed)
            } else {
                if (overlaysVisible) clearOverlays() else translateInPlace()
            }
        }
    }

    private fun attachDragAndClick(target: View, screenWidth: Int, onClick: () -> Unit) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        target.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    wm.updateViewLayout(barView, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = abs(event.rawX - initialTouchX)
                    val dy = abs(event.rawY - initialTouchY)
                    params.x = if (event.rawX < screenWidth / 2f) 0 else screenWidth - barView.width
                    wm.updateViewLayout(barView, params)
                    if (dx < 12 && dy < 12) onClick()
                    true
                }
                else -> false
            }
        }
    }

    private fun writeAiReplyInsideChatBox() {
        val userDraft = ScreenTextAccessibilityService.getEditableText()
        val lastMsg = ScreenTextAccessibilityService.visibleBlocks.lastOrNull()?.text ?: ""
        if (userDraft.isBlank() && lastMsg.isBlank()) return
        thread {
            val prefs = getSharedPreferences("magic_prefs", MODE_PRIVATE)
            val buyerLang = prefs.getString("buyer_lang", "en") ?: "en"
            val reply = if (userDraft.isNotBlank()) {
                polishUserInstruction(userDraft, lastMsg, buyerLang)
            } else {
                generateAiReply(lastMsg, buyerLang)
            }
            barView.post { ScreenTextAccessibilityService.setEditableText(reply) }
        }
    }

    private fun polishUserInstruction(userNote: String, buyerMsg: String, langCode: String): String {
        val prefs = getSharedPreferences("magic_prefs", MODE_PRIVATE)
        val geminiKey = prefs.getString("gemini_key", "")?.trim() ?: ""
        if (geminiKey.isNotEmpty()) {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${URLEncoder.encode(geminiKey, "UTF-8")}")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }
                val prompt = "You are an experienced garments merchandiser and business communicator. Read the user's note/points: '$userNote' and the buyer's last message: '$buyerMsg'. Write a detailed, well-structured, warm, and persuasive reply formatted into clear, easy-to-read paragraphs (with bullet points if multiple specs/prices/terms are involved) in language code '$langCode' so the buyer understands everything clearly. Output ONLY the final message:"
                val payload = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                conn.outputStream.use { it.write(payload.toString().toByteArray()) }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().readText()
                    val out = JSONObject(body).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                    if (out.isNotBlank()) return out.trim()
                }
            } catch (_: Exception) {}
        }
        return callTranslate(userNote, "bn", langCode)
    }

    private fun translateInsideChatBox(bnText: String) {
        thread {
            val prefs = getSharedPreferences("magic_prefs", MODE_PRIVATE)
            val toLang = prefs.getString("buyer_lang", "en") ?: "en"
            val translated = callTranslate(bnText, "bn", toLang)
            barView.post { ScreenTextAccessibilityService.setEditableText(translated) }
        }
    }

    private fun generateAiReply(buyerMsg: String, langCode: String): String {
        val prefs = getSharedPreferences("magic_prefs", MODE_PRIVATE)
        val geminiKey = prefs.getString("gemini_key", "")?.trim() ?: ""
        if (geminiKey.isNotEmpty()) {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${URLEncoder.encode(geminiKey, "UTF-8")}")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }
                val prompt = "You are an experienced garments merchandiser and business communicator. Read this buyer message and write a detailed, well-structured, polite reply formatted into clear paragraphs in language code '$langCode' explaining everything clearly. Output ONLY the final message:\n\n$buyerMsg"
                val payload = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                conn.outputStream.use { it.write(payload.toString().toByteArray()) }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().readText()
                    val out = JSONObject(body).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                    if (out.isNotBlank()) return out.trim()
                }
            } catch (_: Exception) {}
        }
        val enReply = "Thank you for your message! We have noted your request and will share the full update shortly."
        return if (langCode == "en") enReply else callTranslate(enReply, "en", langCode)
    }

    private fun clearOverlays() {
        activeOverlays.forEach { try { wm.removeView(it) } catch (_: Exception) {} }
        activeOverlays.clear()
        overlaysVisible = false
    }

    private fun translateInPlace() {
        val blocks = ScreenTextAccessibilityService.visibleBlocks.takeLast(12)
        if (blocks.isEmpty()) return
        overlaysVisible = true

        blocks.forEach { block ->
            thread {
                val prefs = getSharedPreferences("magic_prefs", MODE_PRIVATE)
                val fromLang = prefs.getString("buyer_lang", "en") ?: "en"
                val bn = callTranslate(block.text, fromLang, "bn")
                barView.post {
                    if (!overlaysVisible) return@post
                    val tv = TextView(this).apply {
                        text = bn
                        textSize = 13f
                        setTextColor(Color.parseColor("#111827"))
                        setPadding(16, 10, 16, 10)
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#F5FFFFFF"))
                            cornerRadius = 18f
                        }
                        setOnClickListener { clearOverlays() }
                    }
                    val lp = WindowManager.LayoutParams(
                        block.bounds.width().coerceAtLeast(180),
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        PixelFormat.TRANSLUCENT
                    ).apply {
                        gravity = Gravity.TOP or Gravity.START
                        x = block.bounds.left
                        y = block.bounds.top
                    }
                    try {
                        wm.addView(tv, lp)
                        activeOverlays.add(tv)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private fun callTranslate(text: String, from: String, to: String): String {
        val prefs = getSharedPreferences("magic_prefs", MODE_PRIVATE)
        val geminiKey = prefs.getString("gemini_key", "")?.trim() ?: ""
        if (geminiKey.isNotEmpty()) {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${URLEncoder.encode(geminiKey, "UTF-8")}")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }
                val prompt = "Translate from $from to $to accurately. Output ONLY the translation:\n\n$text"
                val payload = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                conn.outputStream.use { it.write(payload.toString().toByteArray()) }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().readText()
                    val out = JSONObject(body).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                    if (out.isNotBlank()) return out.trim()
                }
            } catch (_: Exception) {}
        }
        return try {
            val url = URL("https://api.mymemory.translated.net/get?q=${URLEncoder.encode(text.take(400), "UTF-8")}&langpair=${URLEncoder.encode(from, "UTF-8")}|${URLEncoder.encode(to, "UTF-8")}")
            val conn = url.openConnection() as HttpURLConnection
            val body = conn.inputStream.bufferedReader().readText()
            JSONObject(body).getJSONObject("responseData").getString("translatedText")
        } catch (e: Exception) {
            text
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        clearOverlays()
        wm.removeView(barView)
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
