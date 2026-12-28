package dev.watchtracker

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import android.view.Gravity

/** Foreground host for the instrumented Health Connect check, separate from the user's dashboard. */
class SourceCheckActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            gravity = Gravity.CENTER
            text = "Checking watch connections…"
            textSize = 20f
        })
    }
}
