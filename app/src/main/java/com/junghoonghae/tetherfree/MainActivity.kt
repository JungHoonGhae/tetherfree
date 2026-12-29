package com.junghoonghae.tetherfree

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku

private val PickleGreen = Color(0xFF43A047)
private val PickleDark = Color(0xFF1B5E20)
private val PickleLight = Color(0xFFC8E6C9)
private val PickleBg = Color(0xFFF1F8E9)
private val PickleCard = Color(0xFFFFFFFF)
private val BlushPink = Color(0xFFF48FB1)

private enum class HotspotMode { BODY, SHARED, UNKNOWN }

private fun typeParts(type: String): Set<String> =
    type.split(",").map { it.trim().lowercase() }.toSet()

private fun hotspotMode(apns: List<ApnManager.Apn>): HotspotMode {
    val main = apns.firstOrNull { "default" in typeParts(it.type) } ?: return HotspotMode.UNKNOWN
    if (main.hasDun) return HotspotMode.BODY
    // 전용 dun APN이 있으면 그쪽이 공유데이터 통, 없으면 기본 APN만으로 판단한다
    val dedicated = dedicatedDunApn(apns)
    return if (dedicated != null || main.type.isNotBlank()) HotspotMode.SHARED else HotspotMode.UNKNOWN
}

private fun mainApn(apns: List<ApnManager.Apn>): ApnManager.Apn? =
    apns.firstOrNull { it.current && "default" in typeParts(it.type) }
        ?: apns.firstOrNull { "default" in typeParts(it.type) }

// 전용 테더링 APN: 기본 APN이 아니면서 dun이 있거나, 이름/APN에 tether가 들어간 것
// (dun을 떼면 type이 "default"로 바뀌므로 hasDun만으로 찾으면 왕복이 끊긴다)
private fun dedicatedDunApn(apns: List<ApnManager.Apn>): ApnManager.Apn? =
    apns.firstOrNull { "default" !in typeParts(it.type) && (
        it.hasDun || "tether" in it.apn.lowercase() || "tether" in it.name.lowercase()
    ) }

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HiddenApiBypass.setHiddenApiExemptions("")
        setContent {
            MaterialTheme {
                TetherFreeScreen(carrier = CarrierDetector.detect(this))
            }
        }
    }
}

@Composable
private fun PickleMascot(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(96.dp)) {
        val w = size.width
        val h = size.height
        // 피클 몸통 (초록 캡슐)
        val bodyRect = androidx.compose.ui.geometry.Rect(
            Offset(w * 0.18f, h * 0.08f),
            Offset(w * 0.82f, h * 0.92f),
        )
        drawRoundRect(
            color = PickleGreen,
            topLeft = bodyRect.topLeft,
            size = bodyRect.size,
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.32f),
        )
        // 피클 줄무늬
        for (i in 1..3) {
            val x = w * (0.32f + i * 0.12f)
            drawLine(
                color = Color(0xFF2E7D32),
                start = Offset(x, h * 0.16f),
                end = Offset(x, h * 0.84f),
                strokeWidth = w * 0.02f,
            )
        }
        // 눈
        drawOval(
            color = Color.Black,
            topLeft = Offset(w * 0.30f, h * 0.34f),
            size = Size(w * 0.11f, h * 0.13f),
        )
        drawOval(
            color = Color.Black,
            topLeft = Offset(w * 0.59f, h * 0.34f),
            size = Size(w * 0.11f, h * 0.13f),
        )
        // 눈 반짝임
        drawCircle(
            color = Color.White,
            radius = w * 0.02f,
            center = Offset(w * 0.345f, h * 0.38f),
        )
        drawCircle(
            color = Color.White,
            radius = w * 0.02f,
            center = Offset(w * 0.635f, h * 0.38f),
        )
        // 볼터치
        drawCircle(
            color = BlushPink.copy(alpha = 0.7f),
            radius = w * 0.05f,
            center = Offset(w * 0.26f, h * 0.55f),
        )
        drawCircle(
            color = BlushPink.copy(alpha = 0.7f),
            radius = w * 0.05f,
            center = Offset(w * 0.74f, h * 0.55f),
        )
        // 입 (미소)
        val smile = Path().apply {
            moveTo(w * 0.42f, h * 0.58f)
            quadraticBezierTo(w * 0.5f, h * 0.66f, w * 0.58f, h * 0.58f)
        }
        drawPath(smile, color = Color.Black, style = Stroke(width = w * 0.025f))
        // 잎사귀
        val leaf = Path().apply {
            moveTo(w * 0.5f, h * 0.08f)
            quadraticBezierTo(w * 0.62f, h * -0.04f, w * 0.74f, h * 0.06f)
            quadraticBezierTo(w * 0.62f, h * 0.14f, w * 0.5f, h * 0.08f)
            close()
        }
        drawPath(leaf, color = Color(0xFF66BB6A))
    }
}

@Composable
private fun TetherFreeScreen(carrier: Carrier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shizukuReady by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var sims by remember { mutableStateOf<List<ApnManager.Sim>>(emptyList()) }
    var selectedSubId by remember { mutableStateOf<Int?>(null) }
    var apns by remember { mutableStateOf<List<ApnManager.Apn>>(emptyList()) }
    var status by remember { mutableStateOf("아직 폰과 연결 전이에요. 아래 버튼을 눌러 주세요.") }
    var expertExpanded by remember { mutableStateOf(false) }

    val mode = hotspotMode(apns)

    // 인스트루먼먼트 종료 시 앱 프로세스가 함께 죽으므로, 이전 실행이 남긴 최신 결과를 먼저 보여준다
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val file = java.io.File(context.filesDir, "broker_result.json")
        if (file.exists() && System.currentTimeMillis() - file.lastModified() < 600_000L) {
            runCatching {
                val obj = org.json.JSONObject(file.readText())
                val arr = obj.getJSONArray("apns")
                if (arr.length() > 0) {
                    shizukuReady = true
                    if (obj.optInt("sub_id", -1) >= 0) selectedSubId = obj.optInt("sub_id")
                    apns = (0 until arr.length()).map {
                        val row = arr.getJSONObject(it)
                        ApnManager.Apn(
                            id = row.getLong("id"),
                            name = row.optString("name"),
                            apn = row.optString("apn"),
                            type = row.optString("type"),
                            current = row.optBoolean("preferred"),
                            subId = obj.optInt("sub_id", -1),
                        )
                    }
                    status = "이전에 확인한 상태예요. 새로 확인하려면 아래 버튼을 눌러 주세요."
                }
            }
        }
    }

    fun loadSimsAndApns() {
        scope.launch {
            busy = true
            try {
                val found = withContext(Dispatchers.IO) { ApnManager.listSubscriptions() }
                sims = found
                val subId = selectedSubId?.takeIf { it in found.map { it.subId } }
                    ?: found.firstOrNull()?.subId
                selectedSubId = subId
                if (subId != null) {
                    val result = withContext(Dispatchers.IO) { ApnManager.listApns(context, subId) }
                    apns = result
                    status = if (result.isEmpty()) {
                        "APN 목록이 비어 있어요. Shizuku가 켜져 있는지 확인해 주세요."
                    } else {
                        "연결됐어요! 지금 핫스팟 상태를 확인했어요."
                    }
                } else {
                    apns = emptyList()
                    status = "SIM 정보를 가져오지 못했어요."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "앗, 문제가 생겼어요: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    fun applyMode(target: HotspotMode) {
        val main = mainApn(apns) ?: return
        val dedicated = dedicatedDunApn(apns)
        scope.launch {
            busy = true
            try {
                var ok = true
                withContext(Dispatchers.IO) {
                    when (target) {
                        HotspotMode.BODY -> {
                            if (!main.hasDun) ok = ApnManager.setDun(context, main, true) && ok
                            dedicated?.let { if (it.hasDun) ok = ApnManager.setDun(context, it, false) && ok }
                        }
                        HotspotMode.SHARED -> {
                            if (main.hasDun) ok = ApnManager.setDun(context, main, false) && ok
                            dedicated?.let { if (!it.hasDun) ok = ApnManager.setDun(context, it, true) && ok }
                        }
                        HotspotMode.UNKNOWN -> Unit
                    }
                }
                selectedSubId?.let { subId ->
                    apns = withContext(Dispatchers.IO) { ApnManager.listApns(context, subId) }
                }
                status = if (ok) "바꿨어요! 핫스팟을 껐다 켜면 적용돼요."
                else "바꾸다 실패했어요. 다시 눌러 보세요."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "앗, 문제가 생겼어요: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    fun connect() {
        if (!Shizuku.pingBinder()) {
            status = "Shizuku가 켜져 있지 않아요. Shizuku 앱에서 시작을 눌러 주세요."
            return
        }
        if (Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Shizuku.requestPermission(0)
            return
        }
        ApnManager.bind(context) {
            shizukuReady = true
            status = "연결됐어요! 지금 핫스팟 상태를 확인했어요."
            loadSimsAndApns()
        }
    }

    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { _, result ->
            if (result == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                ApnManager.bind(context) {
                    shizukuReady = true
                    status = "연결됐어요! 지금 핫스팟 상태를 확인했어요."
                    loadSimsAndApns()
                }
            } else {
                status = "권한을 허용해 주세요. Shizuku 연결이 필요해요."
            }
        }
        Shizuku.addRequestPermissionResultListener(listener)
        onDispose { Shizuku.removeRequestPermissionResultListener(listener) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PickleBg)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 피클 인사
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PickleMascot()
            Column {
                Text(
                    "TetherFree",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = PickleDark,
                )
                Text(
                    "테더링 도와주는 피클이에요 🥒\n통신사: ${carrier.displayName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PickleDark,
                )
            }
        }

        // 지금 상태 (쉬운 말로)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = PickleCard),
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "지금 핫스팟은 어떻게 설정돼 있나요?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = PickleDark,
                )
                when (mode) {
                    HotspotMode.BODY -> Text(
                        "휴대폰 본체와 같은 데이터로 나가요. 속도 제한이 걸려도 대부분 살아 있어요. 전용 데이터를 다 써도 돼요.",
                        color = PickleDark,
                    )
                    HotspotMode.SHARED -> Text(
                        "핫스팟 전용 설정이에요. 빠르지만, 전용 데이터를 다 쓰면 느려지거나 꺼져요.",
                        color = PickleDark,
                    )
                    HotspotMode.UNKNOWN -> Text(
                        "아직 확인 전이에요. 아래 버튼을 눌러 주세요.",
                        color = PickleDark,
                    )
                }
                Text(status, style = MaterialTheme.typography.bodySmall, color = PickleDark)
            }
        }

        // 새로 확인하기 버튼 (항상 표시 — 파일 복원 후에도 새로고침 가능하게)
        Button(
            onClick = { connect() },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = PickleGreen),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text(
                if (shizukuReady) "새로 확인하기" else "핫스팟 설정 확인하기",
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (!shizukuReady) {
            Text(
                "처음이라면 Shizuku 앱을 먼저 켜 주세요. 그다음 이 버튼을 누르면 돼요.",
                style = MaterialTheme.typography.bodySmall,
                color = PickleDark,
            )
        }

        // 선택 카드: 본체 / 공유
        if (shizukuReady && apns.isNotEmpty()) {
            Text(
                "핫스팟에 어떤 설정을 쓸까요?",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = PickleDark,
            )
            ModeCard(
                title = "휴대폰과 같은 설정",
                description = "휴대폰에서 쓰는 인터넷 설정을 핫스팟에도 적용해요. 속도 제한이 걸려도 대부분 살아 있어요.",
                selected = mode == HotspotMode.BODY,
                enabled = !busy,
                onClick = { applyMode(HotspotMode.BODY) },
            )
            ModeCard(
                title = "핫스팟 전용 설정",
                description = "핫스팟에 연결한 기기에만 이 설정을 써요. 빠르지만 전용 데이터를 다 쓰면 느려지거나 꺼져요.",
                selected = mode == HotspotMode.SHARED,
                enabled = !busy,
                onClick = { applyMode(HotspotMode.SHARED) },
            )
        } else if (shizukuReady) {
            Text(
                "APN 목록이 비어 있어요. 새로 확인하기를 눌러 주세요.",
                style = MaterialTheme.typography.bodyMedium,
                color = PickleDark,
            )
        }

        // 전문가 설정 (접힌 상태)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expertExpanded = !expertExpanded },
            colors = CardDefaults.cardColors(containerColor = PickleCard),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text(
                if (expertExpanded) "전문가 설정 접기 ▲" else "전문가 설정 (APN 직접 편집) ▼",
                modifier = Modifier.padding(16.dp),
                fontWeight = FontWeight.Bold,
                color = PickleDark,
            )
        }
        if (expertExpanded) {
            if (shizukuReady && sims.size > 1) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    sims.forEach { sim ->
                        FilterChip(
                            selected = selectedSubId == sim.subId,
                            enabled = !busy,
                            onClick = {
                                selectedSubId = sim.subId
                                scope.launch {
                                    busy = true
                                    try {
                                        val result = withContext(Dispatchers.IO) {
                                            ApnManager.listApns(context, sim.subId)
                                        }
                                        apns = result
                                        status = if (result.isEmpty()) {
                                            "APN 목록이 비어 있어요. Shizuku가 켜져 있는지 확인해 주세요."
                                        } else {
                                            "연결됐어요! 지금 핫스팟 상태를 확인했어요."
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        status = "앗, 문제가 생겼어요: ${e.message}"
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            label = { Text(sim.label) },
                        )
                    }
                }
            }
            if (shizukuReady) {
                apns.forEach { apn ->
                    ApnRow(apn = apn, enabled = !busy, onToggle = { enable ->
                        scope.launch {
                            busy = true
                            try {
                                val ok = withContext(Dispatchers.IO) {
                                    ApnManager.setDun(context, apn, enable)
                                }
                                status = if (ok) {
                                    "${apn.name}을 바꿨어요. 핫스팟을 껐다 켜면 적용돼요."
                                } else {
                                    "${apn.name} 변경이 잘 안 됐어요. 다시 눌러 보세요."
                                }
                                selectedSubId?.let { subId ->
                                    apns = withContext(Dispatchers.IO) {
                                        ApnManager.listApns(context, subId)
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                status = "앗, 문제가 생겼어요: ${e.message}"
                            } finally {
                                busy = false
                            }
                        }
                    })
                }
            } else {
                Text(
                    "연결하고 확인하기를 먼저 눌러 주세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = PickleDark,
                )
            }
        }
    }
}

@Composable
private fun ModeCard(
    title: String,
    description: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) PickleGreen else PickleLight,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(enabled = enabled) { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = if (selected) PickleLight.copy(alpha = 0.35f) else PickleCard,
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                (if (selected) "✓ " else "") + title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = PickleDark,
            )
            Text(description, style = MaterialTheme.typography.bodyMedium, color = PickleDark)
        }
    }
}

@Composable
private fun ApnRow(apn: ApnManager.Apn, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = PickleCard),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(apn.name.ifBlank { "(이름 없음)" }, fontWeight = FontWeight.Bold)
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
