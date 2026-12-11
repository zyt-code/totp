package app.totp

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.totp.core.ffi.CoreException
import app.totp.core.ffi.exportBackupJson
import app.totp.core.ffi.generateCode
import app.totp.core.ffi.importBackupJson
import app.totp.core.ffi.mergeAccounts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = Preferences(this)
        applySecureWindow(preferences)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        val store = AccountStore.create(this)
        val reader = BarcodeReader()
        setContent { TotpTheme { App(store, preferences, reader) } }
    }

    /** 偏好一变就生效，不需要重启。默认开启防截屏。 */
    private fun applySecureWindow(preferences: Preferences) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        lifecycleScope.launch {
            preferences.values.collect { settings ->
                if (settings.allowScreenshots) {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
    }
}

private object Routes {
    const val Home = "home"
    const val Scan = "scan"
    const val Settings = "settings"
    const val Receive = "receive"
}

@Composable
private fun App(store: AccountStore, preferences: Preferences, reader: BarcodeReader) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val settings by preferences.values.collectAsStateWithLifecycle(
        Settings(autoClear = true, grouped = true, allowScreenshots = false),
    )
    var accounts by remember { mutableStateOf<List<StoredAccount>>(emptyList()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmExport by remember { mutableStateOf(false) }

    suspend fun reload() { accounts = store.accounts() }
    LaunchedEffect(Unit) { reload() }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() / 1000 } }

    fun save(result: CaptureResult) {
        when (result) {
            is CaptureResult.Saved -> scope.launch {
                store.add(result.account)
                reload()
                context.vibrate()
                navController.popBackStack()
            }
            is CaptureResult.Rejected -> message = result.reason
        }
    }

    val gallery = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val payloads = try {
                reader.read(context, uri)
            } catch (e: Exception) {
                message = "无法读取所选图片: ${e.localizedMessage ?: "未知错误"}"
                return@launch
            }
            save(acceptPayloads(payloads))
        }
    }
    val exportFile = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val backup = exportBackupJson(accounts.map { it.toAccount() })
            val stream = context.contentResolver.openOutputStream(uri)
            if (stream == null) {
                message = "无法打开导出目标文件"
                return@rememberLauncherForActivityResult
            }
            stream.use { it.write(backup.toByteArray(Charsets.UTF_8)) }
            message = "备份导出成功"
        } catch (e: Exception) {
            message = "导出失败: ${e.localizedMessage ?: "未知错误"}"
        }
    }
    val importFile = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = try {
                val stream = context.contentResolver.openInputStream(uri)
                if (stream == null) {
                    message = "无法打开备份文件"
                    return@launch
                }
                stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } catch (e: Exception) {
                message = "读取备份文件失败: ${e.localizedMessage ?: "未知错误"}"
                return@launch
            }
            // 1.0 的行文本和任何非 JSON 文件都由 core 判为 BackupFormat，文案已写明期望格式。
            val imported = try {
                importBackupJson(text)
            } catch (error: CoreException.BackupFormat) {
                message = error.v1
                return@launch
            } catch (error: Exception) {
                message = "解析备份失败: ${error.localizedMessage ?: "未知错误"}"
                return@launch
            }
            val local = store.accounts().map { it.toAccount() }
            val merged = mergeAccounts(local, imported.accounts)
            store.applyMerge(merged)
            reload()
            val parts = mutableListOf("新增 ${merged.added} 个", "更新 ${merged.updated} 个")
            if (merged.unchanged > 0) parts.add("未变 ${merged.unchanged} 个")
            if (imported.skipped > 0) parts.add("跳过 ${imported.skipped} 个")
            message = parts.joinToString("，")
        }
    }
    var pendingCameraRoute by remember { mutableStateOf(Routes.Scan) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            navController.navigate(pendingCameraRoute) { launchSingleTop = true }
        } else {
            message = if (pendingCameraRoute == Routes.Receive) "没有相机权限，无法扫描配对码" else "没有相机权限，仍可从相册选择"
        }
    }
    fun openCameraRoute(route: String) {
        pendingCameraRoute = route
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) navController.navigate(route) { launchSingleTop = true } else cameraPermission.launch(Manifest.permission.CAMERA)
    }
    fun openScan() = openCameraRoute(Routes.Scan)
    fun openReceive() = openCameraRoute(Routes.Receive)
    fun pickImage() = gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))

    val model = HomeModel(
        accounts = accounts,
        grouped = settings.grouped,
        autoClear = settings.autoClear,
        allowScreenshots = settings.allowScreenshots,
        now = now,
        message = message,
        copy = { account -> copyCode(context, account, now, settings.autoClear, scope) },
        rename = { account, name ->
            val accepted = name.trim().isNotEmpty()
            if (accepted) scope.launch { store.rename(account.id, name); reload() }
            accepted
        },
        delete = { account -> scope.launch { store.delete(account.id); reload() } },
        setAutoClear = { scope.launch { preferences.setAutoClear(it) } },
        setGrouped = { scope.launch { preferences.setGrouped(it) } },
        setAllowScreenshots = { scope.launch { preferences.setAllowScreenshots(it) } },
        export = { confirmExport = true },
        // 备份文件的 MIME 因来源而异，别按类型过滤把它挡在文件选择器外。
        import = { importFile.launch(arrayOf("*/*")) },
        receiveFromMac = ::openReceive,
        consumeMessage = { message = null },
        report = { message = it },
    )

    NavHost(
        navController = navController,
        startDestination = Routes.Home,
        enterTransition = { slideInHorizontally(tween(240)) { it / 6 } + fadeIn(tween(240)) },
        exitTransition = { fadeOut(tween(200)) },
        popEnterTransition = { fadeIn(tween(240)) },
        popExitTransition = { slideOutHorizontally(tween(200)) { it / 6 } + fadeOut(tween(200)) },
    ) {
        composable(Routes.Home) {
            HomeScreen(
                model = model,
                onScan = ::openScan,
                onOpenSettings = { navController.navigate(Routes.Settings) { launchSingleTop = true } },
            )
        }
        composable(Routes.Scan) {
            ScanScreen(
                message = message,
                consumeMessage = { message = null },
                onPayloads = { payloads ->
                    val result = acceptPayloads(payloads)
                    when (result) {
                        is CaptureResult.Saved -> {
                            save(result)
                            true
                        }
                        is CaptureResult.Rejected -> {
                            message = result.reason
                            false
                        }
                    }
                },
                onPickImage = ::pickImage,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.Receive) {
            val activity = context as ComponentActivity
            DisposableEffect(settings.allowScreenshots) {
                // 扫电脑屏上的 QR 时临时允许截屏预览/相机取景；离开后按偏好恢复。
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                onDispose {
                    if (!settings.allowScreenshots) {
                        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
            }
            ScanScreen(
                message = message,
                consumeMessage = { message = null },
                hint = "扫描电脑上的配对二维码",
                onPayloads = { payloads ->
                    when (val result = acceptPairingPayloads(payloads)) {
                        is PairingScanResult.Ready -> {
                            scope.launch {
                                try {
                                    val summary = receiveAndMerge(result.endpoint, store)
                                    reload()
                                    val parts = mutableListOf(
                                        "新增 ${summary.added} 个",
                                        "更新 ${summary.updated} 个",
                                    )
                                    if (summary.unchanged > 0) parts.add("未变 ${summary.unchanged} 个")
                                    if (summary.skipped > 0) parts.add("跳过 ${summary.skipped} 个")
                                    message = parts.joinToString("，")
                                    navController.popBackStack()
                                } catch (error: PairingReceiveException) {
                                    message = error.message
                                } catch (error: Exception) {
                                    message = "接收失败: ${error.localizedMessage ?: "未知错误"}"
                                }
                            }
                            true
                        }
                        is PairingScanResult.Rejected -> {
                            message = result.reason
                            false
                        }
                    }
                },
                onPickImage = null,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.Settings) {
            SettingsScreen(model = model, onBack = { navController.popBackStack() })
        }
    }

    if (confirmExport) {
        AlertDialog(
            onDismissRequest = { confirmExport = false },
            confirmButton = {
                TextButton(onClick = {
                    confirmExport = false
                    exportFile.launch("totp-backup.json")
                }) { Text("导出") }
            },
            dismissButton = {
                TextButton(onClick = { confirmExport = false }) { Text("取消") }
            },
            text = { Text("备份包含密钥，只写入你选择的位置。") },
        )
    }
}

private fun copyCode(context: Context, account: StoredAccount, now: Long, autoClear: Boolean, scope: kotlinx.coroutines.CoroutineScope) {
    val code = generateCode(account.toAccount(), now).code
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("totp", code))
    if (!autoClear) return
    scope.launch {
        delay(30_000)
        val current = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        if (!shouldClear(code, current)) return@launch
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            clipboard.clearPrimaryClip()
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
        }
    }
}

private fun Context.vibrate() {
    getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
}
