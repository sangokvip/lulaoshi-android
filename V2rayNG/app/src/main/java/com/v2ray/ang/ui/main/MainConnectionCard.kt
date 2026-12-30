package com.v2ray.ang.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.ui.compose.brandInk
import com.v2ray.ang.ui.compose.brandPalePink
import com.v2ray.ang.ui.compose.brandPink
import com.v2ray.ang.ui.compose.colorPing
import com.v2ray.ang.ui.compose.colorPingRed

/**
 * Shadowrocket-style compact connection header: status + current server on
 * the left, one switch on the right. Explicit ink text on white/pale pink
 * so contrast never depends on the system theme. Tapping the card body
 * tests the current server (the old bottom status bar behaviour).
 */
@Composable
fun MainConnectionCard(
    mainViewModel: MainViewModel,
    groupId: String,
    selectedGuid: String?,
    selectedServerName: String?,
    isRunning: Boolean,
    statusText: String,
    onAction: (MainAction) -> Unit
) {
    val groupStateFlow = remember(groupId) { mainViewModel.serverGroupState(groupId) }
    val groupState by groupStateFlow.collectAsStateWithLifecycle()
    // The selected server may live in another group than the visible tab;
    // show its name instead of claiming there are no servers (v0.3.8).
    val currentName = groupState.rows.firstOrNull { it.guid == selectedGuid }?.remarks
        ?: selectedServerName
        ?: stringResource(R.string.empty_no_servers_title)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (isRunning) brandPalePink else Color.White)
            .border(1.5.dp, brandInk, RoundedCornerShape(16.dp))
            .clickable { onAction(MainAction.TestCurrentServer) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(11.dp)
                .clip(CircleShape)
                .background(if (isRunning) colorPing else colorPingRed)
                .border(1.5.dp, brandInk, CircleShape)
        )
        Spacer(modifier = Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = statusText,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                color = brandInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = currentName,
                fontSize = 13.sp,
                color = brandInk.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = isRunning,
            onCheckedChange = { wantOn ->
                if (wantOn != isRunning) onAction(MainAction.ToggleService)
            },
            modifier = Modifier.scale(1.25f),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = colorPing,
                checkedBorderColor = brandInk,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = brandPink,
                uncheckedBorderColor = brandInk
            )
        )
    }
}
