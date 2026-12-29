package com.junghoonghae.tetherfree

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    val context = androidx.compose.ui.platform.LocalContext.current
    var shizukuReady by remember { mutableStateOf(false) }
    var apns by remember { mutableStateOf<List<ApnManager.Apn>>(emptyList()) }
    var status by remember { mutableStateOf("Shizuku 연결 전") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("TetherFree — 테더링 해방기", style = MaterialTheme.typography.headlineSmall)
        Text("감지된 통신사: ${carrier.displayName}")
        Text("상태: $status")

        Button(onClick = {
            if (!Shizuku.pingBinder()) {
                status = "Shizuku가 실행되지 않았습니다"
                return@Button
            }
            if (Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(0)
            }
            ApnManager.bind(context = context) {
                shizukuReady = true
                status = "Shizuku 연결됨 — APN 목록 새로고침"
                apns = ApnManager.listApns()
            }
        }) {
            Text("Shizuku 연결 + APN 새로고침")
        }

        if (shizukuReady) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(apns) { apn ->
                    ApnRow(apn = apn, onToggle = { enable ->
                        val ok = ApnManager.setDun(apn, enable)
                        status = if (ok) "${apn.name}: dun ${if (enable) "ON" else "OFF"}" else "${apn.name}: 변경 실패"
                        apns = ApnManager.listApns()
                    })
                }
            }
        }
    }
}

@Composable
private fun ApnRow(apn: ApnManager.Apn, onToggle: (Boolean) -> Unit) {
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
                if (apn.current) Text("현재 사용 중인 APN", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = apn.hasDun, onCheckedChange = onToggle)
        }
    }
}
