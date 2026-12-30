package com.v2ray.ang.ui.main

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.v2ray.ang.AngApplication
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.dto.CheckUpdateResult
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.PermissionType
import com.v2ray.ang.extension.toast
import com.v2ray.ang.extension.toastError
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.handler.AngConfigManager
import com.v2ray.ang.handler.DeviceTrialManager
import com.v2ray.ang.handler.LulaoshiImportLogic
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.PromoConfigManager
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.handler.SubscriptionInfoParser
import com.v2ray.ang.handler.UpdateCheckerManager
import com.v2ray.ang.handler.UpdateInstaller
import com.v2ray.ang.ui.AboutActivity
import com.v2ray.ang.ui.backup.BackupActivity
import com.v2ray.ang.ui.base.HelperBaseComponentActivity
import com.v2ray.ang.ui.checkupdate.CheckUpdateActivity
import com.v2ray.ang.ui.logcat.LogcatActivity
import com.v2ray.ang.ui.perappproxy.PerAppProxyActivity
import com.v2ray.ang.ui.routing.RoutingSettingActivity
import com.v2ray.ang.ui.server.ProfileEditorResult
import com.v2ray.ang.ui.server.ServerCustomConfigActivity
import com.v2ray.ang.ui.server.ServerGroupActivity
import com.v2ray.ang.ui.server.ServerHttpActivity
import com.v2ray.ang.ui.server.ServerHysteria2Activity
import com.v2ray.ang.ui.server.ServerProxyChainActivity
import com.v2ray.ang.ui.server.ServerShadowsocksActivity
import com.v2ray.ang.ui.server.ServerSocksActivity
import com.v2ray.ang.ui.server.ServerTrojanActivity
import com.v2ray.ang.ui.server.ServerVlessActivity
import com.v2ray.ang.ui.server.ServerVmessActivity
import com.v2ray.ang.ui.server.ServerWireguardActivity
import com.v2ray.ang.ui.settings.SettingsActivity
import com.v2ray.ang.ui.subscription.SubSettingActivity
import com.v2ray.ang.ui.userasset.UserAssetActivity
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

class MainActivity : HelperBaseComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels {
        MainViewModel.Factory(application, MainRepository(application as AngApplication))
    }

    private val requestVpnPermission =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == RESULT_OK) startV2Ray()
        }

    private val profileEditorLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val data = result.data ?: return@registerForActivityResult
            val action = data.getStringExtra(ProfileEditorResult.EXTRA_ACTION)
                ?: return@registerForActivityResult
            if (action != ProfileEditorResult.ACTION_SAVED &&
                action != ProfileEditorResult.ACTION_DELETED
            ) return@registerForActivityResult
            val restartService = data.getBooleanExtra(
                ProfileEditorResult.EXTRA_RESTART_SERVICE, false
            )
            val selectedProfileSaved = action == ProfileEditorResult.ACTION_SAVED &&
                    data.getStringExtra(ProfileEditorResult.EXTRA_GUID) == mainViewModel.uiState.value.selectedGuid
            mainViewModel.onAction(MainAction.RefreshGroups)
            if (restartService || selectedProfileSaved) LauncherManager.restartService(this)
        }

    private val settingsActivityLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val restartService = SettingsChangeManager.consumeRestartService()
            val refreshGroups = SettingsChangeManager.consumeSetupGroupTab()
            mainViewModel.refreshUiSettings()
            if (refreshGroups) mainViewModel.onAction(MainAction.RefreshGroups)
            if (restartService) LauncherManager.restartService(this)
        }

    private var clipboardPromptText by mutableStateOf<String?>(null)

    private var updateDownloading by mutableStateOf(false)

    companion object {
        // Startup prompts (v0.3.3): 1G trial welcome + update/forced-update.
        // Rendered one at a time, forced update first. State and the check
        // coroutine live at process level: a first-run activity recreation
        // (locale/theme migration) must not cancel the trial import or lose
        // the welcome prompt.
        var trialWelcomeClaimUrl by mutableStateOf<String?>(null)
        var updatePrompt by mutableStateOf<CheckUpdateResult?>(null)

        // Process-wide throttle so returning to the app refreshes the
        // device registry / update state without spamming on every resume.
        private var lastStartupCheckAt = 0L
        private const val STARTUP_CHECK_INTERVAL_MS = 15 * 60 * 1000L
        private val startupScope =
            kotlinx.coroutines.CoroutineScope(
                kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
            )
    }

    // Subscription-set signature last seen by this activity instance.
    // Returning from an external import (one-tap deep link) or from the
    // subscription/settings pages must refresh the groups when something
    // changed, without force-refreshing (and losing scroll state) on
    // every resume (v0.3.8).
    private var lastGroupSignature: String? = null

    private fun groupSignature(): String {
        val subs = MmkvManager.decodeSubscriptions().joinToString(";") { cache ->
            "${cache.guid}|${cache.subscription.url}|" +
                "${cache.subscription.lastUpdated}|" +
                MmkvManager.decodeServerList(cache.guid).size
        }
        val current = MmkvManager.decodeSettingsString(
            AppConfig.CACHE_SUBSCRIPTION_ID, ""
        ).orEmpty()
        return "$subs#$current#${MmkvManager.getSelectServer().orEmpty()}"
    }

    override fun onResume() {
        super.onResume()
        val signature = try {
            groupSignature()
        } catch (e: Exception) {
            null
        }
        if (signature != null) {
            if (lastGroupSignature != null && signature != lastGroupSignature) {
                mainViewModel.onAction(MainAction.RefreshGroups)
            }
            lastGroupSignature = signature
        }
        checkClipboardForImport()
        runStartupChecks()
    }

    /**
     * Every app open (throttled in-process): refresh the device-trial
     * registry and check for updates. The 1G trial imports itself with
     * no question asked (the welcome dialog only announces it): on first
     * open with no subscription, and again whenever the trial group was
     * lost after having been imported once — the server registration is
     * idempotent, so restoring never grants extra traffic. A trial group
     * the user deliberately deleted stays deleted (manual restore lives
     * in Settings/About), and a user with only a formal subscription is
     * never force-fed a trial group. All failures are silent.
     */
    private fun runStartupChecks() {
        val now = System.currentTimeMillis()
        if (now - lastStartupCheckAt < STARTUP_CHECK_INTERVAL_MS) return
        lastStartupCheckAt = now
        // Server-driven claim amount/copy for button + welcome dialog.
        PromoConfigManager.refresh()
        startupScope.launch {
            try {
                // The app always carries an internal "Default" subscription
                // with an empty URL for ungrouped servers; only a
                // subscription with a real URL counts as having one.
                val hadSubscription = MmkvManager.decodeSubscriptions()
                    .any { it.subscription.url.isNotBlank() }
                val trialImported = MmkvManager.decodeSettingsBool(
                    AppConfig.PREF_DEVICE_TRIAL_IMPORTED, false
                )
                val trialDeleted = MmkvManager.decodeSettingsBool(
                    AppConfig.PREF_DEVICE_TRIAL_DELETED, false
                )
                val trial = DeviceTrialManager.register(this@MainActivity)
                if (trial != null) {
                    DeviceTrialManager.rememberTrialSubscriptionUrl(
                        trial.subscriptionUrl
                    )
                    val trialGroup = DeviceTrialManager.findTrialSubscription(
                        trial.subscriptionUrl
                    )
                    val shouldImport =
                        LulaoshiImportLogic.shouldAutoImportTrial(
                            trialGroupPresent = trialGroup != null,
                            trialDeletedByUser = trialDeleted,
                            trialImportedBefore = trialImported,
                            hasAnySubscription = hadSubscription,
                        )
                    if (shouldImport) {
                        val subUrl = trial.subscriptionUrl
                        if (!subUrl.isNullOrBlank()) {
                            // Land on the trial group only when the user
                            // has nothing else; a background restore must
                            // not yank them off their formal group.
                            val (_, countSub) = AngConfigManager.importBatchConfig(
                                subUrl, "", false,
                                activateImported = !hadSubscription,
                            )
                            LogUtil.w(
                                AppConfig.TAG,
                                "device trial import countSub=$countSub " +
                                    "restore=$trialImported"
                            )
                            val restored = DeviceTrialManager
                                .findTrialSubscription(subUrl)
                            val hasServers = restored != null &&
                                MmkvManager.decodeServerList(restored.guid)
                                    .isNotEmpty()
                            if (countSub > 0 && hasServers) {
                                MmkvManager.encodeSettings(
                                    AppConfig.PREF_DEVICE_TRIAL_IMPORTED, true
                                )
                                withContext(Dispatchers.Main) {
                                    mainViewModel.onAction(MainAction.RefreshGroups)
                                    if (!trialImported) {
                                        trialWelcomeClaimUrl =
                                            trial.claim50gUrl
                                                ?: DeviceTrialManager.CLAIM50G_DEFAULT_URL
                                    }
                                }
                            }
                        } else if (!trial.message.isNullOrBlank() && !hadSubscription) {
                            // Rate limited / already spent with no subscription
                            // to show: tell the (empty-state) user why, once
                            // per launch, instead of leaving a silent dead end.
                            withContext(Dispatchers.Main) { applicationContext.toast(trial.message, true) }
                        }
                    }
                }
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "device trial startup check failed: ${e.message}")
            }
            try {
                val result = UpdateCheckerManager.checkForUpdate()
                if (result.hasUpdate) {
                    val dismissed = MmkvManager.decodeSettingsInt(
                        AppConfig.PREF_UPDATE_DISMISSED_CODE, 0
                    )
                    if (result.forceUpdate || result.latestCode != dismissed) {
                        withContext(Dispatchers.Main) { updatePrompt = result }
                    }
                }
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "startup update check failed: ${e.message}")
            }
        }
    }

    private fun dismissUpdatePrompt() {
        updatePrompt?.latestCode?.takeIf { it > 0 }?.let {
            MmkvManager.encodeSettings(AppConfig.PREF_UPDATE_DISMISSED_CODE, it)
        }
        updatePrompt = null
    }

    private fun downloadUpdate(url: String) {
        if (updateDownloading) return
        updateDownloading = true
        lifecycleScope.launch {
            try {
                UpdateInstaller.downloadAndInstall(this@MainActivity, url)
            } finally {
                updateDownloading = false
            }
        }
    }

    // Android 10+ clipboard reads return empty until the window has focus,
    // which can be after onResume; re-check when focus actually arrives.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) checkClipboardForImport()
    }

    // Shadowrocket-style: copied server/subscription link prompts on open.
    // Same content is only prompted once (hash remembered either way).
    private fun checkClipboardForImport() {
        if (clipboardPromptText != null) return
        val text = try { Utils.getClipboard(this) } catch (e: Exception) { "" }
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > 20000) return
        val linkPattern = Regex(
            """(?im)(vmess|vless|trojan|ss|ssr|socks|socks5|wireguard|wg|hysteria2|hy2|tuic)://\S+"""
        )
        val isSubUrl = trimmed.lines().any { Utils.isValidSubUrl(it.trim()) }
        if (!linkPattern.containsMatchIn(trimmed) && !isSubUrl) return
        // Already-imported subscription link: prompting again made new
        // users think the auto-imported 1G still needed manual work.
        if (AngConfigManager.isAlreadyImportedSubscriptionText(trimmed)) return
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(trimmed.toByteArray()).joinToString("") { "%02x".format(it) }
        if (hash == MmkvManager.decodeSettingsString(AppConfig.PREF_CLIPBOARD_IMPORT_HASH, "")) return
        clipboardPromptText = trimmed
    }

    private fun dismissClipboardPrompt(import: Boolean) {
        val text = clipboardPromptText ?: return
        clipboardPromptText = null
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        MmkvManager.encodeSettings(AppConfig.PREF_CLIPBOARD_IMPORT_HASH, hash)
        if (import) mainViewModel.onAction(MainAction.ImportBatchConfig(text))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mainViewModel.onAction(MainAction.Initialize)

        checkAndRequestPermission(PermissionType.POST_NOTIFICATIONS) {}
    }

    @Composable
    override fun ScreenContent() {
        BackHandler { moveTaskToBack(false) }
        val prompt = updatePrompt
        val promo by PromoConfigManager.current.collectAsStateWithLifecycle()
        if (prompt != null && prompt.forceUpdate) {
            // Below minVersionCode: cannot be dismissed, must update.
            AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(R.string.update_force_title)) },
                text = {
                    Text(
                        stringResource(R.string.update_force_message) +
                            prompt.releaseNotes.orEmpty().takeIf { it.isNotBlank() }
                                ?.let { "\n\n$it" }.orEmpty()
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = { prompt.downloadUrl?.let { downloadUpdate(it) } },
                        enabled = !updateDownloading
                    ) {
                        Text(
                            stringResource(
                                if (updateDownloading) R.string.update_downloading
                                else R.string.update_now
                            )
                        )
                    }
                }
            )
        } else if (trialWelcomeClaimUrl != null) {
            val claimUrl = trialWelcomeClaimUrl!!
            AlertDialog(
                onDismissRequest = { trialWelcomeClaimUrl = null },
                title = { Text(stringResource(R.string.trial_welcome_title)) },
                text = {
                    Text(
                        stringResource(R.string.trial_welcome_message, promo.amountGB) +
                            promo.promoLabel?.takeIf { it.length <= 12 }?.let { "（$it）" }.orEmpty()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        trialWelcomeClaimUrl = null
                        Utils.openUri(this@MainActivity, claimUrl)
                    }) {
                        Text(
                            promo.buttonText ?: stringResource(
                                R.string.claim50g_button, promo.amountGB
                            )
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { trialWelcomeClaimUrl = null }) {
                        Text(stringResource(R.string.trial_welcome_ok))
                    }
                }
            )
        } else if (prompt != null) {
            AlertDialog(
                onDismissRequest = { dismissUpdatePrompt() },
                title = {
                    Text(
                        stringResource(
                            R.string.update_new_version_found, prompt.latestVersion ?: ""
                        )
                    )
                },
                text = { Text(prompt.releaseNotes.orEmpty()) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            dismissUpdatePrompt()
                            prompt.downloadUrl?.let { downloadUpdate(it) }
                        },
                        enabled = !updateDownloading
                    ) {
                        Text(
                            stringResource(
                                if (updateDownloading) R.string.update_downloading
                                else R.string.update_now
                            )
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { dismissUpdatePrompt() }) {
                        Text(stringResource(R.string.update_later))
                    }
                }
            )
        } else if (clipboardPromptText != null) {
            AlertDialog(
                onDismissRequest = { dismissClipboardPrompt(false) },
                title = { Text(stringResource(R.string.clipboard_import_title)) },
                text = { Text(stringResource(R.string.clipboard_import_message)) },
                confirmButton = {
                    TextButton(onClick = { dismissClipboardPrompt(true) }) {
                        Text(stringResource(R.string.clipboard_import_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { dismissClipboardPrompt(false) }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
        MainScreen(
            mainViewModel = mainViewModel,
            onAction = { action ->
                when (action) {
                    MainAction.ToggleService -> handleFabAction()
                    MainAction.TestCurrentServer -> handleLayoutTestClick()
                    MainAction.ImportQRcode -> importQRcode()
                    MainAction.ImportClipboard -> importClipboard()
                    MainAction.ImportConfigLocal -> importConfigLocal()
                    is MainAction.ImportManually -> importManually(action.type)
                    MainAction.RestartService -> LauncherManager.restartServiceOrStart(this, ::requestServiceStart)
                    MainAction.LocateSelectedServer -> mainViewModel.triggerLocateSelectedServer()
                    is MainAction.SelectServer -> setSelectServer(action.guid)
                    is MainAction.EditServer -> editServer(action.guid, action.profile)
                    is MainAction.ShareClipboard -> shareToClipboard(action.guid)
                    is MainAction.ShareFullContent -> shareFullContentAsync(action.guid)
                    is MainAction.OpenSubscriptionLink -> openSubscriptionLink(action.url)
                    else -> mainViewModel.onAction(action)
                }
            },
            onNavigate = { route -> navigateTo(route) },
        )
    }

    private fun shareToClipboard(guid: String): Boolean =
        AngConfigManager.share2Clipboard(this, guid) == 0

    private fun shareFullContentAsync(guid: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = AngConfigManager.shareFullContent2Clipboard(this@MainActivity, guid)
            withContext(Dispatchers.Main) {
                if (result == 0) toastSuccess(R.string.toast_success)
                else toastError(R.string.toast_failure)
            }
        }
    }

    private fun openSubscriptionLink(url: String) {
        // Links come from a remote panel, so only http(s) and tg:// are ever handed to ACTION_VIEW.
        val safeUrl = SubscriptionInfoParser.sanitizeLink(url) ?: return
        Utils.openUri(this, safeUrl)
    }

    private fun navigateTo(destination: MainDestination) {
        val intent = when (destination) {
            MainDestination.Subscriptions -> Intent(this, SubSettingActivity::class.java)
            MainDestination.PerAppProxy -> Intent(this, PerAppProxyActivity::class.java)
            MainDestination.Routing -> Intent(this, RoutingSettingActivity::class.java)
            MainDestination.UserAssets -> Intent(this, UserAssetActivity::class.java)
            MainDestination.Settings -> Intent(this, SettingsActivity::class.java)
            MainDestination.Logcat -> Intent(this, LogcatActivity::class.java)
            MainDestination.CheckUpdate -> Intent(this, CheckUpdateActivity::class.java)
            MainDestination.BackupRestore -> Intent(this, BackupActivity::class.java)
            MainDestination.About -> Intent(this, AboutActivity::class.java)
        }
        settingsActivityLauncher.launch(intent)
    }

    private fun handleFabAction() {
        if (mainViewModel.uiState.value.isRunning) {
            LauncherManager.stopService(this)
        } else {
            requestServiceStart()
        }
    }

    private fun requestServiceStart() {
        if (!SettingsManager.isVpnMode()) {
            startV2Ray()
            return
        }
        val intent = VpnService.prepare(this)
        if (intent == null) startV2Ray() else requestVpnPermission.launch(intent)
    }

    private fun handleLayoutTestClick() {
        if (mainViewModel.uiState.value.isRunning) {
            mainViewModel.testCurrentServerRealPing()
        }
    }

    private fun startV2Ray() {
        if (mainViewModel.uiState.value.selectedGuid.isNullOrEmpty()) {
            toast(R.string.title_file_chooser)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN
        ) {
            checkAndRequestPermission(PermissionType.ACCESS_LOCAL_NETWORK) {}
        }
        LauncherManager.startService(this)
    }

    private fun importManually(createConfigType: Int) {
        val intent = when (createConfigType) {
            EConfigType.POLICYGROUP.value -> Intent(this, ServerGroupActivity::class.java)
            EConfigType.PROXYCHAIN.value -> Intent(this, ServerProxyChainActivity::class.java)
            EConfigType.VMESS.value -> Intent(this, ServerVmessActivity::class.java)
            EConfigType.VLESS.value -> Intent(this, ServerVlessActivity::class.java)
            EConfigType.SHADOWSOCKS.value -> Intent(this, ServerShadowsocksActivity::class.java)
            EConfigType.SOCKS.value -> Intent(this, ServerSocksActivity::class.java)
            EConfigType.HTTP.value -> Intent(this, ServerHttpActivity::class.java)
            EConfigType.TROJAN.value -> Intent(this, ServerTrojanActivity::class.java)
            EConfigType.WIREGUARD.value -> Intent(this, ServerWireguardActivity::class.java)
            EConfigType.HYSTERIA2.value -> Intent(this, ServerHysteria2Activity::class.java)
            else -> Intent(this, ServerHttpActivity::class.java).apply {
                putExtra("createConfigType", createConfigType)
            }
        }.apply {
            putExtra("subscriptionId", mainViewModel.uiState.value.selectedGroupId)
        }
        profileEditorLauncher.launch(intent)
    }

    private fun importQRcode() {
        launchQRCodeScanner { scanResult ->
            if (scanResult != null) {
                mainViewModel.onAction(MainAction.ImportBatchConfig(scanResult))
            }
        }
    }

    private fun importClipboard() {
        try {
            val text = Utils.getClipboard(this)
            mainViewModel.onAction(MainAction.ImportBatchConfig(text))
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to import config from clipboard", e)
        }
    }

    private fun importConfigLocal() {
        launchFileChooser { uri ->
            if (uri == null) return@launchFileChooser
            try {
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    mainViewModel.onAction(MainAction.ImportBatchConfig(reader.readText()))
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to read content from URI", e)
            }
        }
    }

    private fun editServer(guid: String, profile: ProfileItem) {
        val activityClass = when (profile.configType) {
            EConfigType.CUSTOM -> ServerCustomConfigActivity::class.java
            EConfigType.POLICYGROUP -> ServerGroupActivity::class.java
            EConfigType.PROXYCHAIN -> ServerProxyChainActivity::class.java
            EConfigType.VMESS -> ServerVmessActivity::class.java
            EConfigType.VLESS -> ServerVlessActivity::class.java
            EConfigType.SHADOWSOCKS -> ServerShadowsocksActivity::class.java
            EConfigType.SOCKS -> ServerSocksActivity::class.java
            EConfigType.HTTP -> ServerHttpActivity::class.java
            EConfigType.TROJAN -> ServerTrojanActivity::class.java
            EConfigType.WIREGUARD -> ServerWireguardActivity::class.java
            EConfigType.HYSTERIA2 -> ServerHysteria2Activity::class.java
            else -> ServerHttpActivity::class.java
        }
        val intent = Intent(this, activityClass).apply {
            putExtra("guid", guid)
            putExtra("isRunning", mainViewModel.uiState.value.isRunning)
            putExtra("createConfigType", profile.configType.value)
            putExtra("subscriptionId", mainViewModel.uiState.value.selectedGroupId)
        }
        profileEditorLauncher.launch(intent)
    }

    private fun setSelectServer(guid: String) {
        val selected = mainViewModel.uiState.value.selectedGuid
        if (guid != selected) {
            mainViewModel.updateSelectedGuid(guid)
            LauncherManager.restartService(this)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            moveTaskToBack(false)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
