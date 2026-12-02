package com.futonflip

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.futonflip.service.PageTurnAccessibilityService
import com.futonflip.service.RemoteForegroundService
import com.futonflip.util.NetworkUtils
import com.futonflip.util.QrCodeGenerator

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        // 通知権限の許否に関わらずフォアグラウンドサービスを起動する
        RemoteForegroundService.start(this, AppConfig.DEFAULT_SERVER_PORT)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0A0A0A),
                ) {
                    FutonFlipMainScreen(
                        onToggleServer = { shouldRun ->
                            if (shouldRun) {
                                startServerWithPermissionCheck()
                            } else {
                                RemoteForegroundService.stop(this)
                            }
                        },
                        onOpenAccessibilitySettings = {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onOpenAppDetailsSettings = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", packageName, null),
                            )
                            startActivity(intent)
                        },
                    )
                }
            }
        }
    }

    private fun startServerWithPermissionCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        RemoteForegroundService.start(this, AppConfig.DEFAULT_SERVER_PORT)
    }
}

@Composable
private fun FutonFlipMainScreen(
    onToggleServer: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit,
) {
    val isServerRunning by RemoteForegroundService.isRunning.collectAsStateWithLifecycle()
    val connectedClients by RemoteForegroundService.connectedClients.collectAsStateWithLifecycle()
    val serverPort by RemoteForegroundService.serverPort.collectAsStateWithLifecycle()
    val isAccessibilityEnabled by PageTurnAccessibilityService.isEnabled.collectAsStateWithLifecycle()

    var localIp by remember { mutableStateOf(NetworkUtils.getLocalWifiIpAddress()) }
    val remoteUrl = localIp?.let { "http://$it:$serverPort" }
    val qrBitmap = remember(remoteUrl) {
        remoteUrl?.let { runCatching { QrCodeGenerator.generateBitmap(it, 512) }.getOrNull() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "FutonFlip",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        Text(
            text = "iPhoneをリモコンにして、同一Wi-Fi経由でページめくり操作を行います。",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFB0B0B0),
        )

        // 1. サーバー制御カード
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFF161616),
                contentColor = Color.White,
            ),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "リモコンサーバー",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (isServerRunning) {
                                "稼働中（接続クライアント: ${connectedClients}台）"
                            } else {
                                "停止中"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isServerRunning) Color(0xFF66BB6A) else Color(0xFF9E9E9E),
                        )
                    }
                    Switch(
                        checked = isServerRunning,
                        onCheckedChange = onToggleServer,
                    )
                }
            }
        }

        // 2. 接続URL & QRコードカード
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFF161616),
                contentColor = Color.White,
            ),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "iPhone接続用QRコード",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedButton(onClick = { localIp = NetworkUtils.getLocalWifiIpAddress() }) {
                        Text("IP更新")
                    }
                }

                if (remoteUrl != null && qrBitmap != null) {
                    Text(
                        text = remoteUrl,
                        style = MaterialTheme.typography.bodyLarge,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF90CAF9),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(12.dp),
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "iPhone接続用QRコード",
                            modifier = Modifier.size(220.dp),
                        )
                    }
                    Text(
                        text = "iPhoneのカメラで読み取ってSafariで開くだけ！（ホーム画面に追加すると全画面リモコンになります）",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9E9E9E),
                    )
                } else {
                    Text(
                        text = "Wi-Fi IPアドレスを取得できませんでした。AndroidタブレットをWi-Fiに接続してから「IP更新」を押してください。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFFFB74D),
                    )
                }
            }
        }

        // 3. ユーザー補助権限カード
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFF161616),
                contentColor = Color.White,
            ),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "ユーザー補助（画面スワイプ権限）",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (isAccessibilityEnabled) {
                        "状態: 有効（ページめくり操作が可能）"
                    } else {
                        "状態: 無効（Kindle等を操作するにはONにしてください）"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isAccessibilityEnabled) Color(0xFF66BB6A) else Color(0xFFFFB74D),
                )

                Button(
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("ユーザー補助設定を開く")
                }

                if (!isAccessibilityEnabled) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "※ Android 13以降でAPK直接インストール時に「制限付き設定」でONにできない場合は、先に下のボタンからアプリ情報を開き、右上のメニュー(⋮)→「制限付き設定を許可」を有効にしてください。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9E9E9E),
                    )
                    OutlinedButton(
                        onClick = onOpenAppDetailsSettings,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("アプリ情報を開く（制限付き設定を許可）")
                    }
                }
            }
        }
    }
}
