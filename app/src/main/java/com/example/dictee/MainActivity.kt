package com.example.dictee

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val langues = listOf(
        "Français" to "fr-FR",
        "العربية (المغرب)" to "ar-MA",
        "العربية (فصحى)" to "ar-SA",
        "English" to "en-US",
        "Español" to "es-ES"
    )

    private lateinit var texte: EditText
    private lateinit var live: TextView
    private lateinit var status: TextView
    private lateinit var micro: Button
    private lateinit var langue: Spinner

    private var recognizer: SpeechRecognizer? = null
    private var ecoute = false
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        texte = findViewById(R.id.texte)
        live = findViewById(R.id.live)
        status = findViewById(R.id.status)
        micro = findViewById(R.id.micro)
        langue = findViewById(R.id.langue)

        langue.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, langues.map { it.first }
        )
        val prefs = getPreferences(Context.MODE_PRIVATE)
        texte.setText(prefs.getString("texte", ""))
        langue.setSelection(prefs.getInt("langue", 0).coerceIn(0, langues.size - 1))

        micro.setOnClickListener { basculer() }

        findViewById<Button>(R.id.copier).setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("texte", texte.text.toString()))
            Toast.makeText(this, "Texte copié", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.partager).setOnClickListener {
            val i = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, texte.text.toString())
            }
            startActivity(Intent.createChooser(i, "Partager"))
        }
        findViewById<Button>(R.id.effacer).setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage("Effacer tout le texte ?")
                .setPositiveButton("Effacer") { _, _ -> texte.setText("") }
                .setNegativeButton("Annuler", null)
                .show()
        }
        majInterface()
    }

    private val ecouteur = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (ecoute) status.text = "J'écoute…"
        }
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            val t = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (t != null) live.text = t
        }

        override fun onResults(results: Bundle?) {
            live.text = ""
            val t = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!t.isNullOrBlank()) {
                val actuel = texte.text
                if (actuel.isNotEmpty() && !actuel.endsWith(" ") && !actuel.endsWith("\n")) {
                    texte.append(" ")
                }
                texte.append(t)
                texte.setSelection(texte.text.length)
            }
            if (ecoute) relancer() else majInterface()
        }

        override fun onError(error: Int) {
            live.text = ""
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    if (ecoute) relancer() else majInterface()
                }
                else -> {
                    ecoute = false
                    majInterface()
                    status.text = messageErreur(error)
                }
            }
        }
    }

    private fun messageErreur(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Autorisez l'accès au micro dans les réglages."
        1, 2, 12, 13 ->
            "Langue indisponible hors ligne. Téléchargez-la dans les réglages Android " +
                "(reconnaissance vocale hors connexion) ou activez internet."
        else -> "Erreur de reconnaissance (code $code)."
    }

    private fun basculer() {
        if (ecoute) {
            ecoute = false
            handler.removeCallbacksAndMessages(null)
            recognizer?.stopListening()
            majInterface()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        demarrer()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            demarrer()
        } else {
            status.text = "Micro refusé. Autorisez-le dans les réglages de l'application."
        }
    }

    private fun demarrer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Aucun service de reconnaissance vocale n'est installé sur ce téléphone."
            return
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
                it.setRecognitionListener(ecouteur)
            }
        }
        ecoute = true
        majInterface()
        lancer()
    }

    private fun lancer() {
        val r = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langues[langue.selectedItemPosition].second)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        r.cancel()
        r.startListening(intent)
    }

    private fun relancer() {
        handler.postDelayed({ if (ecoute) lancer() }, 250)
    }

    private fun majInterface() {
        micro.text = if (ecoute) "Arrêter" else "Parler"
        langue.isEnabled = !ecoute
        if (ecoute) status.text = "J'écoute…" else if (status.text == "J'écoute…" || status.text.isEmpty()) status.text = "Prêt."
    }

    override fun onPause() {
        super.onPause()
        ecoute = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        majInterface()
        getPreferences(Context.MODE_PRIVATE).edit()
            .putString("texte", texte.text.toString())
            .putInt("langue", langue.selectedItemPosition)
            .apply()
    }

    override fun onDestroy() {
        super.onDestroy()
        recognizer?.destroy()
        recognizer = null
    }
}
