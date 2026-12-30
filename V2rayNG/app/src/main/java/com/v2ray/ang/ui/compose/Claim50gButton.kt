package com.v2ray.ang.ui.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.handler.DeviceTrialManager
import com.v2ray.ang.util.Utils

/**
 * Brand-pink "🎁 领 50G 流量" button (Settings + About). Opens the claim
 * deep link stored from the device-trial registration (carries the device
 * code so the bot can bind the 50G to this device), or the plain
 * t.me/Lusvpnbot_bot?start=claim50g link before registration succeeds.
 */
@Composable
fun Claim50gButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Button(
        onClick = { Utils.openUri(context, DeviceTrialManager.claim50gUrl()) },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = brandDeepPink,
            contentColor = androidx.compose.ui.graphics.Color.White
        )
    ) {
        Text(
            text = stringResource(R.string.claim50g_button),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(vertical = 4.dp)
        )
    }
}
