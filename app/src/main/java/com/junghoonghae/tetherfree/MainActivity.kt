package com.junghoonghae.tetherfree

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                TetherFreeScreen(carrier = CarrierDetector.detect(this))
            }
        }
    }
}

@Composable
private fun TetherFreeScreen(carrier: Carrier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shizukuReady by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var apns by remember { mutableStateOf<List<ApnManager.Apn>>(emptyList()) }
    var status by remember { mutableStateOf("Shizuku 연결 전") }

    fun refreshApns() {
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { ApnManager.listApns() }
            apns = result
            status = if (result.isEmpty()) "APN 목록이 비어 있습니다 (Shizuku 권한/바인더 확인)" else "APN ${result.size}개"
            busy = false
        }
    }

    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { _, result ->
            if (result == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                ApnManager.bind(context) {
                    shizukuReady = true
                    status = "Shizuku 연결됨"
                    refreshApns()
                }
            } else {
                status = "Shizuku 권한 거부됨"
            }
        }
        Shizuku.addRequestPermissionResultListener(listener)
        onDispose { Shizuku.removeRequestPermissionResultListener(listener) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("TetherFree — 테더링 해방기", style = MaterialTheme.typography.headlineSmall)
        Text("감지된 통신사: ${carrier.displayName}")
        Text("상태: $status")

        Button(
            onClick = {
                if (!Shizuku.pingBinder()) {
                    status = "Shizuku가 실행되지 않았습니다"
                    return@Button
                }
                if (Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    Shizuku.requestPermission(0)
                    return@Button
                }
                ApnManager.bind(context) {
                    shizukuReady = true
                    status = "Shizuku 연결됨"
                    refreshApns()
                }
            },
            enabled = !busy,
        ) {
            Text("Shizuku 연결 + APN 새로고침")
        }

        if (shizukuReady) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(apns, key = { it.id }) { apn ->
                    ApnRow(apn = apn, enabled = !busy, onToggle = { enable ->
                        scope.launch {
                            busy = true
                            val ok = withContext(Dispatchers.IO) { ApnManager.setDun(apn, enable) }
                            status = if (ok) "${apn.name}: dun ${if (enable) "ON" else "OFF"}" else "${apn.name}: 변경 실패 (저장값 확인 실패)"
                            refreshApns()
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun ApnRow(apn: ApnManager.Apn, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(apn.name.ifBlank { "(이름 없음)" })
                Text(apn.apn, style = MaterialTheme.typography.bodySmall)
                Text("type: ${apn.type}", style = MaterialTheme.typography.bodySmall)
            }
            Switch(
                checked = apn.hasDun,
                onCheckedChange = onToggle,
                enabled = enabled,
            )
        }
    }
}
