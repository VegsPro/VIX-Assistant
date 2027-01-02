package com.vegspro.vixassistant

import android.app.Activity
import android.os.Bundle

/** Invisible trampoline used only to collapse Quick Settings after the start action. */
class VixTileCollapseActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
        overridePendingTransition(0, 0)
    }
}
