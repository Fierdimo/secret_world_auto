package com.secretworld.auto.phone

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.secretworld.auto.feature.car.CarLaunch

/**
 * El móvil: explica que se usa desde el coche y pide la ubicación y el
 * micrófono, que es más cómodo conceder aquí que en Android Auto.
 */
class PhoneActivity : Activity() {

    private lateinit var message: TextView
    private lateinit var allow: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = dp(32)
        message = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
        }
        allow = Button(this).apply {
            setText(R.string.phone_allow)
            setOnClickListener { requestPermissions(LOCATION + MIC, REQUEST) }
        }
        setContentView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(padding, padding, padding, padding)
                addView(message)
                addView(allow)
            },
        )
    }

    override fun onResume() {
        super.onResume()
        // Con Android Auto conectado, abrir la app es abrirla en el coche: es lo
        // que pasa con «Hey Google, abre Secret World» durante el viaje.
        if (CarLaunch.bringToCar(this)) {
            moveTaskToBack(true)
            return
        }
        show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        show()
    }

    private fun show() {
        val located = LOCATION.any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        val hears = MIC.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        message.setText(if (located && hears) R.string.phone_ready else R.string.phone_location)
        allow.visibility = if (located && hears) Button.GONE else Button.VISIBLE
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        val LOCATION = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val MIC = arrayOf(Manifest.permission.RECORD_AUDIO)
        const val REQUEST = 1
    }
}
