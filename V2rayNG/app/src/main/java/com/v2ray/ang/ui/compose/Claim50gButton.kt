package com.v2ray.ang.ui.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.handler.DeviceTrialManager
import com.v2ray.ang.handler.PromoConfigManager
import com.v2ray.ang.util.Utils

/**
 * Brand-pink claim-traffic button (Settings + About). The amount and
 * label are server-driven (see PromoConfigManager): entering either
 * page re-fetches the promo config, and the button re-renders with
 * the current amount — 50G New Year promo until 2027-01-07 24:00
 * Beijing, 10G after, or whatever the server says. Opens the claim
 * deep link stored from the device-trial registration (carries the
 * device code so the bot can bind the traffic to this device), or
 * the plain t.me/Lusvpnbot_bot?start=claim50g link before
 * registration succeeds; the deep link itself never changes.
 */
@Composable
fun Claim50gButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val promo by PromoConfigManager.current.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { PromoConfigManager.refresh() }
    Column(modifier = modifier.fillMaxWidth()) {
        Button(
            onClick = { Utils.openUri(context, DeviceTrialManager.claim50gUrl()) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = brandDeepPink,
                contentColor = Color.White
            )
        ) {
            Text(
                text = promo.buttonText
                    ?: stringResource(R.string.claim50g_button, promo.amountGB),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
        promo.promoLabel?.takeIf { label ->
            promo.buttonText?.contains(label) != true
        }?.let { label ->
            Text(
                text = label,
                fontSize = 13.sp,
                color = brandDeepPink,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 4.dp)
            )
        }
    }
}
