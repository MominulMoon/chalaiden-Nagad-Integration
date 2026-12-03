package com.chalaiden.app.ui.beam

import android.graphics.RuntimeShader
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The beam's AGSL only compiles on the phone, when it is first drawn; this compiles every shader up front. */
@RunWith(AndroidJUnit4::class)
class BeamShaderTest {
    @Test
    fun everyShaderCompiles() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        listOf(BeamShader.LAYER, LineShader.LAYER, RotateShader.LAYER, RotateShader.RING).forEach { RuntimeShader(it) }
    }
}
