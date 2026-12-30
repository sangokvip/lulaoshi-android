package com.v2ray.ang.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.v2ray.ang.R
import com.v2ray.ang.ui.compose.AppDivider
import com.v2ray.ang.ui.compose.brandCream
import com.v2ray.ang.ui.compose.brandDeepPink
import com.v2ray.ang.ui.compose.brandInk
import com.v2ray.ang.ui.compose.brandPalePink

/**
 * Shadowrocket-style bottom tab bar: Servers / Subscriptions / Settings.
 * The main screen is the Servers tab; the other two open their existing
 * destinations. Equal-width tabs, brand pink selection on cream.
 */
@Composable
fun MainBottomBar(onNavigate: (MainDestination) -> Unit) {
    Column(modifier = Modifier.background(brandCream)) {
        AppDivider()
        NavigationBar(containerColor = brandCream, contentColor = brandInk) {
            val colors = NavigationBarItemDefaults.colors(
                selectedIconColor = brandDeepPink,
                selectedTextColor = brandDeepPink,
                indicatorColor = brandPalePink,
                unselectedIconColor = brandInk.copy(alpha = 0.55f),
                unselectedTextColor = brandInk.copy(alpha = 0.55f)
            )
            NavigationBarItem(
                selected = true,
                onClick = {},
                icon = { Icon(painterResource(R.drawable.ic_routing_24dp), contentDescription = null) },
                label = { Text(stringResource(R.string.tab_servers), fontWeight = FontWeight.Bold) },
                colors = colors
            )
            NavigationBarItem(
                selected = false,
                onClick = { onNavigate(MainDestination.Subscriptions) },
                icon = { Icon(painterResource(R.drawable.ic_subscriptions_24dp), contentDescription = null) },
                label = { Text(stringResource(R.string.tab_subscriptions), fontWeight = FontWeight.Bold) },
                colors = colors
            )
            NavigationBarItem(
                selected = false,
                onClick = { onNavigate(MainDestination.Settings) },
                icon = { Icon(painterResource(R.drawable.ic_settings_24dp), contentDescription = null) },
                label = { Text(stringResource(R.string.tab_settings), fontWeight = FontWeight.Bold) },
                colors = colors
            )
        }
    }
}
