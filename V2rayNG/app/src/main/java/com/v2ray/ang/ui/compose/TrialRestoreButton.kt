package com.v2ray.ang.ui.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.extension.toast
import com.v2ray.ang.extension.toastError
import com.v2ray.ang.handler.DeviceTrialManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "🔄 恢复 1G 试用订阅" button under the claim-50G button (Settings +
 * About, v0.3.8). Same size as [Claim50gButton], outlined brand pink.
 * For users who deleted or lost the auto-imported trial group: one tap
 * re-registers the same device trial, imports it and lands on it.
 */
@Composable
fun TrialRestoreButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var restoring by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = {
            if (restoring) return@OutlinedButton
            restoring = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    DeviceTrialManager.restoreTrial(context)
                }
                restoring = false
                if (result.success) {
                    context.toast(R.string.trial_restore_success, true)
                } else if (!result.message.isNullOrBlank()) {
                    context.toastError(result.message, true)
                } else {
                    context.toastError(R.string.trial_restore_failure, true)
                }
            }
        },
        enabled = !restoring,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp),
        border = BorderStroke(1.5.dp, brandDeepPink),
    ) {
        Text(
            text = stringResource(
                if (restoring) R.string.trial_restoring
                else R.string.trial_restore_button
            ),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = brandDeepPink,
            modifier = Modifier.padding(vertical = 4.dp)
        )
    }
}
