package com.sway.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.sway.app.R
import com.sway.app.network.NetworkDiscovery
import com.sway.app.ui.theme.*
import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal fun isPrivateOrLocalEndpoint(endpoint: String): Boolean {
    val clean = endpoint.trim()
        .removePrefix("ws://")
        .removePrefix("wss://")
        .removePrefix("http://")
        .removePrefix("https://")
        .substringBefore("/")
    val host = if (clean.startsWith("[")) {
        clean.substringAfter("[").substringBefore("]")
    } else {
        clean.substringBeforeLast(":")
    }
    if (host.equals("localhost", ignoreCase = true) || host.endsWith(".local", ignoreCase = true)) {
        return true
    }
    val parts = host.split(".")
    if (parts.size == 4) {
        val a = parts[0].toIntOrNull()
        val b = parts[1].toIntOrNull()
        if (a != null && b != null && parts[2].toIntOrNull() != null && parts[3].toIntOrNull() != null) {
            return a == 10 ||
                a == 127 ||
                (a == 192 && b == 168) ||
                (a == 172 && b in 16..31)
        }
    }
    return try {
        val addr = InetAddress.getByName(host)
        addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress
    } catch (_: Exception) {
        false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairingScreen(
    isDarkTheme: Boolean = true,
    onToggleTheme: () -> Unit = {},
    onConnect: (signalingUrl: String, deviceId: String, token: String) -> Unit
) {
    val context = LocalContext.current
    val colors = SwayTheme.colors
    val prefs = remember { context.getSharedPreferences("sway_prefs", Context.MODE_PRIVATE) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0: QR Scan, 1: Manual

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    val discovery = remember { NetworkDiscovery() }
    val discoveredHost by discovery.discoveredHost.collectAsState()

    LaunchedEffect(Unit) {
        while (true) {
            discovery.discover()
            kotlinx.coroutines.delay(2500)
        }
    }

    val defaultVpsUrl = "https://sway-relay.code-host.online"

    fun checkIsCellular(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val cap = cm?.getNetworkCapabilities(cm.activeNetwork)
        return cap?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true &&
            !(cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
    }

    val isCellular = remember { checkIsCellular() }

    val hasSavedCreds = remember {
        !prefs.getString("saved_device_id", null).isNullOrBlank() &&
            !prefs.getString("saved_token", null).isNullOrBlank()
    }

    var signalingUrl by remember {
        val saved = prefs.getString("saved_signaling_url", null)
        val isLegacy = saved != null && (saved.contains("trycloudflare") || saved.contains("51.79.249.143"))
        val initial = if (isCellular && (saved == null || isPrivateOrLocalEndpoint(saved) || isLegacy)) {
            defaultVpsUrl
        } else if (isLegacy) {
            defaultVpsUrl
        } else {
            saved ?: defaultVpsUrl
        }
        mutableStateOf(initial)
    }
    var deviceId by remember {
        mutableStateOf(prefs.getString("saved_device_id", "") ?: "")
    }
    var token by remember {
        mutableStateOf(prefs.getString("saved_token", "") ?: "")
    }

    val connectAndSave = { url: String, devId: String, tok: String ->
        prefs.edit()
            .putString("saved_signaling_url", url)
            .putString("saved_device_id", devId)
            .putString("saved_token", tok)
            .apply()
        onConnect(url, devId, tok)
    }

    // Auto-populate address & deviceId when a host is discovered on local Wi-Fi
    LaunchedEffect(discoveredHost) {
        discoveredHost?.let { host ->
            deviceId = host.deviceId
            val savedDevId = prefs.getString("saved_device_id", null)
            val savedToken = prefs.getString("saved_token", null)
            if (host.token.isNotEmpty()) {
                token = host.token
            } else if (savedDevId == host.deviceId && !savedToken.isNullOrEmpty()) {
                token = savedToken
            }
            signalingUrl = "${host.ipAddress}:${host.port}"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .systemBarsPadding()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        // Modern Airy Header + Light/Dark Mode Toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_sway_logo),
                    contentDescription = "Sway Logo",
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
                Column {
                    Text(
                        text = "Sway",
                        style = Typography.headlineLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Remote Laptop Control",
                        style = Typography.bodyMedium,
                        color = colors.textMuted
                    )
                }
            }

            Surface(
                onClick = onToggleTheme,
                color = colors.card,
                shape = CircleShape,
                border = BorderStroke(1.dp, colors.cardBorder)
            ) {
                Box(
                    modifier = Modifier.padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = if (isDarkTheme) "Switch to Light Mode" else "Switch to Dark Mode",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // Auto-Discovery Card or Saved Connection Card
        discoveredHost?.let { host ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.card,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, colors.cardBorder)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(colors.tintMint),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Wifi, contentDescription = null, tint = colors.tintMintIcon, modifier = Modifier.size(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "DISCOVERED WI-FI PC",
                            color = colors.tintMintIcon,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            host.name,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            "${host.ipAddress}:${host.port} · Direct 1ms",
                            color = colors.textMuted,
                            fontSize = 12.sp
                        )
                    }
                    Button(
                        onClick = {
                            val savedDev = prefs.getString("saved_device_id", null)
                            val savedTok = prefs.getString("saved_token", null)
                            val tokenToUse = when {
                                host.token.isNotEmpty() -> host.token
                                savedDev == host.deviceId && !savedTok.isNullOrBlank() -> savedTok
                                token.isNotBlank() && deviceId == host.deviceId -> token
                                else -> ""
                            }
                            if (tokenToUse.isBlank()) {
                                signalingUrl = "${host.ipAddress}:${host.port}"
                                deviceId = host.deviceId
                                selectedTab = 1
                                Toast.makeText(
                                    context,
                                    "Laptop found! Scan its QR code or enter its pairing token.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                connectAndSave("${host.ipAddress}:${host.port}", host.deviceId, tokenToUse)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Connect", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } ?: run {
            if (hasSavedCreds && deviceId.isNotBlank() && token.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.card,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, colors.cardBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(colors.tintBlue),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Laptop, contentDescription = null, tint = colors.tintBlueIcon, modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "SAVED PC",
                                color = colors.tintBlueIcon,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                            Text(
                                deviceId,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                signalingUrl,
                                color = colors.textMuted,
                                fontSize = 12.sp
                            )
                        }
                        Button(
                            onClick = { connectAndSave(signalingUrl, deviceId, token) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Connect", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Modern Rounded Pill Tab Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceVariant)
                .border(1.dp, colors.cardBorder, RoundedCornerShape(16.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Scan QR Code", "Manual Input").forEachIndexed { idx, label ->
                val selected = selectedTab == idx
                Surface(
                    onClick = { selectedTab = idx },
                    color = if (selected) colors.primary else androidx.compose.ui.graphics.Color.Transparent,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) colors.onPrimary else colors.textSecondary
                        )
                    }
                }
            }
        }

        if (selectedTab == 0) {
            if (hasCameraPermission) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.card),
                    contentAlignment = Alignment.Center
                ) {
                    CameraQrScannerView { scannedJson ->
                        try {
                            val obj = JSONObject(scannedJson)
                            var scannedUrl = obj.optString("server", signalingUrl)
                            val scannedId = obj.getString("deviceId")
                            val scannedToken = obj.getString("token")

                            if (checkIsCellular() && isPrivateOrLocalEndpoint(scannedUrl)) {
                                scannedUrl = defaultVpsUrl
                                Toast.makeText(context, "Mobile Data detected: Connecting via VPS Relay", Toast.LENGTH_SHORT).show()
                            }
                            connectAndSave(scannedUrl, scannedId, scannedToken)
                        } catch (_: Exception) {
                            // Raw format: deviceId:token (must NOT match URLs with ://)
                            if (scannedJson.contains(":") && !scannedJson.contains("://")) {
                                val parts = scannedJson.split(":", limit = 3)
                                if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                                    val targetUrl = if (checkIsCellular()) defaultVpsUrl else signalingUrl
                                    connectAndSave(targetUrl, parts[0].trim(), parts[1].trim())
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(230.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .border(2.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.card)
                        .border(1.dp, colors.cardBorder, RoundedCornerShape(24.dp))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(colors.tintBlue),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.QrCodeScanner,
                                contentDescription = null,
                                tint = colors.tintBlueIcon,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Text(
                            text = "Camera access is required to scan the pairing QR code from your laptop.",
                            style = Typography.bodyLarge,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = colors.textSecondary
                        )
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Grant Camera Permission", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.card)
                    .border(1.dp, colors.cardBorder, RoundedCornerShape(24.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = signalingUrl.contains("8089"),
                        onClick = {
                            discoveredHost?.let {
                                signalingUrl = "${it.ipAddress}:${it.port}"
                                deviceId = it.deviceId
                                if (it.token.isNotEmpty()) token = it.token
                            } ?: run {
                                Toast.makeText(context, "Scanning Wi-Fi for laptop...", Toast.LENGTH_SHORT).show()
                            }
                        },
                        label = { Text("Local Wi-Fi", fontSize = 11.sp) },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primary,
                            selectedLabelColor = colors.onPrimary
                        )
                    )
                    FilterChip(
                        selected = signalingUrl.contains("sway-relay.code-host.online"),
                        onClick = { signalingUrl = defaultVpsUrl },
                        label = { Text("CodeHost Relay (HTTPS)", fontSize = 11.sp) },
                        modifier = Modifier.weight(1.5f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primary,
                            selectedLabelColor = colors.onPrimary
                        )
                    )
                }

                OutlinedTextField(
                    value = signalingUrl,
                    onValueChange = { signalingUrl = it },
                    label = { Text("Server / Host Address") },
                    placeholder = { Text("192.168.x.x:8089 or https://sway-relay.code-host.online") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.cardBorder,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    shape = RoundedCornerShape(14.dp)
                )

                OutlinedTextField(
                    value = deviceId,
                    onValueChange = { deviceId = it },
                    label = { Text("Laptop Device ID") },
                    placeholder = { Text("sway-laptop-XXXX") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.cardBorder,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    shape = RoundedCornerShape(14.dp)
                )

                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Pairing Secret / Token") },
                    placeholder = { Text("Enter secret token") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.cardBorder,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    shape = RoundedCornerShape(14.dp)
                )

                Spacer(modifier = Modifier.weight(1f))

                Button(
                    onClick = {
                        if (deviceId.isNotBlank() && token.isNotBlank()) {
                            connectAndSave(signalingUrl.trim(), deviceId.trim(), token.trim())
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                        disabledContainerColor = colors.surfaceVariant,
                        disabledContentColor = colors.textMuted
                    ),
                    shape = RoundedCornerShape(14.dp),
                    enabled = deviceId.isNotBlank() && token.isNotBlank()
                ) {
                    Text("Connect to Laptop", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
fun CameraQrScannerView(onQrCodeDetected: (String) -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val barcodeScanner = remember { BarcodeScanning.getClient() }
    val scanned = remember { AtomicBoolean(false) }
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            try {
                boundProvider?.unbindAll()
            } catch (_: Exception) {}
            try {
                barcodeScanner.close()
            } catch (_: Exception) {}
            cameraExecutor.shutdownNow()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)

            cameraProviderFuture.addListener({
                val cameraProvider = try {
                    cameraProviderFuture.get()
                } catch (_: Exception) {
                    return@addListener
                }
                boundProvider = cameraProvider
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage != null && !scanned.get()) {
                        val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                        barcodeScanner.process(image)
                            .addOnSuccessListener { barcodes ->
                                for (barcode in barcodes) {
                                    val raw = barcode.rawValue
                                    if (!raw.isNullOrBlank() && scanned.compareAndSet(false, true)) {
                                        onQrCodeDetected(raw)
                                        return@addOnSuccessListener
                                    }
                                }
                            }
                            .addOnCompleteListener {
                                imageProxy.close()
                            }
                    } else {
                        imageProxy.close()
                    }
                }

                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                try {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, imageAnalysis)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }, ContextCompat.getMainExecutor(ctx))

            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}
