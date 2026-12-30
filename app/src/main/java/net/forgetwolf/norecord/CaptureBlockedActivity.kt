package net.forgetwolf.norecord

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/** Replaces the projection consent UI with an explicit cancelled result. */
class CaptureBlockedActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        Toast.makeText(this, "已按你的 NoRecord 规则阻止此应用录屏", Toast.LENGTH_SHORT).show()
        finish()
    }
}
