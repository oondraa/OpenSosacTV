package io.github.oondraa.opensosactv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.github.oondraa.opensosactv.ui.OsctvRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { OsctvRoot(OsctvApp.instance.repo) }
    }
}
