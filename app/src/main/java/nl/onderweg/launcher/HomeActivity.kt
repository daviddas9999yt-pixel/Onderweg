package nl.onderweg.launcher

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Het "startscherm" van Android. Een startscherm kan zelf niet in gesplitst scherm staan.
 * Daarom start deze activity de Split Screen-app van de radio (die Waze links en Onderweg rechts zet).
 * Is die app er niet, dan opent hij het paneel en probeert hij Waze er zelf naast te zetten.
 */
class HomeActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        start()
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        start()
        finish()
    }

    private fun start() {
        // Het startscherm toont Onderweg op het hele scherm.
        // De Waze-knop in het paneel zet daarna Waze + Onderweg in gesplitst scherm.
        startActivity(Intent(this, PanelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
