package com.autombot.bluetoothcontrol

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

data class NearbyDevice(
    val address: String,
    val name: String,
    val rssi: Int?,
    val bonded: Boolean,
    val deviceType: Int,
    val majorClass: Int?
)

class MainActivity : ComponentActivity() {
    private val devices = mutableStateListOf<NearbyDevice>()
    private val priorityAddresses = mutableStateListOf<String>()
    private val rssiHistory = androidx.compose.runtime.mutableStateMapOf<String, List<Int>>()
    private val audioOutputs = mutableStateListOf<String>()
    private lateinit var audioManager: AudioManager
    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refreshAudioOutputs()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refreshAudioOutputs()
    }
    private var status by mutableStateOf("Pronto para pesquisar")
    private var scanning by mutableStateOf(false)
    private var selectedProximityAddress by mutableStateOf<String?>(null)
    private var receiverRegistered = false
    private var bleScanning = false
    private lateinit var preferences: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            if (grants.values.all { it }) startDiscovery()
            else status = "Permissões Bluetooth não concedidas"
        }

    private val enableBluetoothLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (isBluetoothEnabled()) requestBluetoothPermissions()
            else status = "Bluetooth permanece desligado"
        }

    private val finishScan = Runnable {
        stopBleScan()
        scanning = false
        status = "Pesquisa concluída · ${devices.size} dispositivo(s)"
    }

    private val discoveryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                    @Suppress("DEPRECATION")
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                    if (device != null) addDevice(device, rssi.takeIf { it != Short.MIN_VALUE.toInt() })
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    if (!bleScanning) {
                        scanning = false
                        status = "Pesquisa concluída · ${devices.size} dispositivo(s)"
                    } else {
                        status = "Bluetooth clássico concluído; aguardando BLE…"
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                    if (device != null) {
                        addDevice(device, null)
                        val bondState = intent.getIntExtra(
                            BluetoothDevice.EXTRA_BOND_STATE,
                            BluetoothDevice.BOND_NONE
                        )
                        status = when (bondState) {
                            BluetoothDevice.BOND_BONDING ->
                                "Pareamento em andamento com ${device.name ?: "dispositivo"}. Siga a confirmação exibida pelo Android."
                            BluetoothDevice.BOND_BONDED ->
                                "Pareamento concluído com ${device.name ?: "dispositivo"}."
                            else ->
                                "Pareamento não concluído ou cancelado. Verifique se o dispositivo está em modo de pareamento e se exige PIN."
                        }
                    }
                }
            }
        }
    }

    private val bleCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            addDevice(result.device, result.rssi)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.forEach { addDevice(it.device, it.rssi) }
        }

        override fun onScanFailed(errorCode: Int) {
            bleScanning = false
            status = "Falha na pesquisa BLE (código $errorCode)"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = getSharedPreferences("bluetooth_control", Context.MODE_PRIVATE)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        refreshAudioOutputs()
        audioManager.registerAudioDeviceCallback(audioDeviceCallback, handler)
        priorityAddresses.addAll(preferences.getStringSet("priority_devices", emptySet()).orEmpty())
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Dashboard(
                        status = status,
                        scanning = scanning,
                        devices = devices,
                        priorityAddresses = priorityAddresses,
                        rssiHistory = rssiHistory,
                        audioOutputs = audioOutputs,
                        selectedProximityAddress = selectedProximityAddress,
                        onScan = ::beginScan,
                        onTestProximity = ::startProximityTest,
                        onPair = ::requestPairing,
                        onOpenBluetoothSettings = ::openBluetoothSettings,
                        onTogglePriority = ::togglePriority
                    )
                }
            }
        }
    }

    private fun bluetoothAdapter(): BluetoothAdapter? {
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        return manager.adapter
    }

    private fun isBluetoothEnabled(): Boolean = try {
        bluetoothAdapter()?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }

    private fun beginScan() {
        if (!isBluetoothEnabled()) {
            enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }
        requestBluetoothPermissions()
    }

    private fun requestBluetoothPermissions() {
        val required = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = required.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) startDiscovery()
        else permissionLauncher.launch(missing.toTypedArray())
    }

    @Suppress("MissingPermission")
    private fun startDiscovery(preserveDevices: Boolean = false) {
        val adapter = bluetoothAdapter()
        if (adapter == null) {
            status = "Este aparelho não oferece Bluetooth"
            return
        }
        try {
            stopCurrentScan()
            if (!preserveDevices) {
                devices.clear()
                adapter.bondedDevices.forEach { addDevice(it, null) }
            }
            registerDiscoveryReceiver()

            val classicStarted = adapter.startDiscovery()
            val scanner = adapter.bluetoothLeScanner
            if (scanner != null) {
                val settings = ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build()
                scanner.startScan(null, settings, bleCallback)
                bleScanning = true
            }
            scanning = classicStarted || bleScanning
            status = when {
                classicStarted && bleScanning -> "Pesquisando Bluetooth clássico e BLE…"
                classicStarted -> "Pesquisando dispositivos Bluetooth clássicos…"
                bleScanning -> "Pesquisando dispositivos BLE…"
                else -> "Não foi possível iniciar a pesquisa"
            }
            if (scanning) handler.postDelayed(finishScan, 15_000L)
        } catch (_: SecurityException) {
            scanning = false
            bleScanning = false
            status = "Permissão Bluetooth insuficiente"
        } catch (_: IllegalStateException) {
            scanning = false
            bleScanning = false
            status = "Bluetooth indisponível no momento"
        }
    }

    private fun startProximityTest(address: String) {
        selectedProximityAddress = address
        status = "Teste passivo de proximidade iniciado. Aproxime-se ou afaste-se do dispositivo e acompanhe o RSSI."
        if (!isBluetoothEnabled()) {
            enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }
        val required = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = required.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) startDiscovery(preserveDevices = true)
        else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun registerDiscoveryReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(discoveryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(discoveryReceiver, filter)
        }
        receiverRegistered = true
    }

    @Suppress("MissingPermission")
    private fun addDevice(device: BluetoothDevice, rssi: Int?) {
        try {
            val name = device.name?.takeIf { it.isNotBlank() } ?: "Dispositivo sem nome"
            recordRssi(device.address, rssi)
            val item = NearbyDevice(
                address = device.address,
                name = name,
                rssi = rssi,
                bonded = device.bondState == BluetoothDevice.BOND_BONDED,
                deviceType = device.type,
                majorClass = try { device.bluetoothClass?.majorDeviceClass } catch (_: SecurityException) { null }
            )
            val index = devices.indexOfFirst { it.address == item.address }
            if (index >= 0) {
                val old = devices[index]
                devices[index] = item.copy(rssi = item.rssi ?: old.rssi, name = if (item.name == "Dispositivo sem nome") old.name else item.name)
            } else {
                devices.add(item)
            }
        } catch (_: SecurityException) {
            status = "O Android bloqueou o acesso aos detalhes do dispositivo"
        }
    }

    private fun refreshAudioOutputs() {
        if (!::audioManager.isInitialized) return
        try {
            val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .filter { it.type in setOf(
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_BLE_SPEAKER
                ) }
                .map { device ->
                    val kind = when (device.type) {
                        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
                        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth mãos-livres (SCO)"
                        AudioDeviceInfo.TYPE_BLE_HEADSET -> "Fone Bluetooth LE"
                        AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Alto-falante Bluetooth LE"
                        else -> "Bluetooth"
                    }
                    "$kind · ${device.productName}"
                }
            audioOutputs.clear()
            audioOutputs.addAll(outputs.distinct())
        } catch (_: SecurityException) {
            audioOutputs.clear()
            audioOutputs.add("Permissão Bluetooth necessária para consultar saídas")
        }
    }

    private fun openBluetoothSettings() {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
        } catch (_: Exception) {
            status = "Não foi possível abrir as configurações Bluetooth do Android"
        }
    }

    private fun recordRssi(address: String, value: Int?) {
        if (value == null || value !in -127..20) return
        val previous = rssiHistory[address].orEmpty()
        rssiHistory[address] = (previous + value).takeLast(30)
    }

    private fun togglePriority(address: String) {
        if (priorityAddresses.contains(address)) priorityAddresses.remove(address)
        else priorityAddresses.add(address)
        preferences.edit().putStringSet("priority_devices", priorityAddresses.toSet()).apply()
    }

    @Suppress("MissingPermission")
    private fun requestPairing(address: String) {
        val device = bluetoothAdapter()?.getRemoteDevice(address) ?: return
        try {
            if (device.bondState == BluetoothDevice.BOND_BONDED) {
                status = "Dispositivo já pareado. Abra as configurações Bluetooth para selecionar Conectar ou a saída de áudio."
                openBluetoothSettings()
            } else {
                val started = device.createBond()
                status = if (started) {
                    "Solicitação enviada para ${device.name ?: "dispositivo"}. O Android negociará o método de segurança: se ambos aceitarem pareamento sem PIN (Just Works), não será necessário código; caso contrário, siga a solicitação de PIN ou confirmação do sistema."
                } else {
                    "O Android não conseguiu iniciar o pareamento. Verifique se o dispositivo está próximo, ligado e em modo de pareamento."
                }
            }
        } catch (_: SecurityException) {
            status = "Permissão para pareamento não concedida"
        } catch (_: IllegalArgumentException) {
            status = "Endereço Bluetooth inválido"
        }
    }

    @Suppress("MissingPermission")
    private fun stopBleScan() {
        if (!bleScanning) return
        try {
            bluetoothAdapter()?.bluetoothLeScanner?.stopScan(bleCallback)
        } catch (_: SecurityException) {
            // A permissão pode ter sido revogada enquanto a pesquisa estava ativa.
        } finally {
            bleScanning = false
        }
    }

    @Suppress("MissingPermission")
    private fun stopCurrentScan() {
        handler.removeCallbacks(finishScan)
        stopBleScan()
        try {
            bluetoothAdapter()?.let { if (it.isDiscovering) it.cancelDiscovery() }
        } catch (_: SecurityException) {
            // O estado do Bluetooth pode ter mudado.
        }
        scanning = false
    }

    override fun onDestroy() {
        stopCurrentScan()
        if (::audioManager.isInitialized) audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        if (receiverRegistered) {
            try {
                unregisterReceiver(discoveryReceiver)
            } catch (_: IllegalArgumentException) {
                // Receiver já removido.
            }
            receiverRegistered = false
        }
        super.onDestroy()
    }
}

@androidx.compose.runtime.Composable
private fun RssiSparkline(samples: List<Int>) {
    val lineColor = MaterialTheme.colorScheme.primary
    Canvas(modifier = Modifier.fillMaxWidth().height(42.dp)) {
        if (samples.size < 2) return@Canvas
        val minValue = (samples.minOrNull() ?: -100).toFloat()
        val maxValue = (samples.maxOrNull() ?: -20).toFloat()
        val range = (maxValue - minValue).coerceAtLeast(1f)
        val points = samples.mapIndexed { index, value ->
            Offset(
                x = size.width * index / (samples.size - 1).toFloat(),
                y = size.height - ((value - minValue) / range) * size.height
            )
        }
        for (index in 0 until points.lastIndex) {
            drawLine(lineColor, points[index], points[index + 1], strokeWidth = 3f)
        }
    }
}

@androidx.compose.runtime.Composable
private fun Dashboard(
    status: String,
    scanning: Boolean,
    devices: List<NearbyDevice>,
    priorityAddresses: List<String>,
    rssiHistory: Map<String, List<Int>>,
    audioOutputs: List<String>,
    selectedProximityAddress: String?,
    onScan: () -> Unit,
    onTestProximity: (String) -> Unit,
    onPair: (String) -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onTogglePriority: (String) -> Unit
) {
    val orderedDevices = devices.sortedWith(
        compareByDescending<NearbyDevice> { priorityAddresses.contains(it.address) }
            .thenByDescending { it.rssi ?: -127 }
            .thenBy { it.name.lowercase() }
    )

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Bluetooth Control", style = MaterialTheme.typography.headlineSmall)
                Text("Device Manager · Android", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("ᛒ", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("RADAR BLUETOOTH", style = MaterialTheme.typography.titleMedium)
                Text(status, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "O pareamento sem PIN (Just Works) só é possível quando o próprio dispositivo oferece esse método. O Android não permite que o aplicativo remova ou ignore a exigência de código definida pelo equipamento.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onScan, modifier = Modifier.fillMaxWidth(), enabled = !scanning) {
                    Text(if (scanning) "PESQUISANDO…" else "INICIAR VARREDURA")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SAÍDAS DE ÁUDIO BLUETOOTH", style = MaterialTheme.typography.titleMedium)
                if (audioOutputs.isEmpty()) {
                    Text("Nenhuma saída Bluetooth de áudio ativa detectada pelo Android.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    audioOutputs.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                OutlinedButton(onClick = onOpenBluetoothSettings, modifier = Modifier.fillMaxWidth()) {
                    Text("Gerenciar conexão no Android")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("MONITORAMENTO PASSIVO", style = MaterialTheme.typography.titleSmall)
                Text("RSSI e tendência do sinal. Não é transmissão RF nem leitura de espectro.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Dispositivos encontrados", style = MaterialTheme.typography.titleMedium)
                Text("${priorityAddresses.size} dispositivo(s) prioritário(s)", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("${devices.size}", style = MaterialTheme.typography.titleMedium)
        }

        if (orderedDevices.isEmpty()) {
            Text("Nenhum dispositivo listado. Inicie uma varredura.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(orderedDevices, key = { it.address }) { device ->
                    val priority = priorityAddresses.contains(device.address)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(device.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                if (priority) Text("PRIORITÁRIO", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                            Text(device.address, style = MaterialTheme.typography.bodySmall)
                            Text(
                                buildString {
                                    append(if (device.bonded) "Pareado" else "Não pareado")
                                    append(" · ")
                                    append(deviceTypeLabel(device.deviceType))
                                    append(" · ")
                                    append(categoryLabel(device.majorClass, device.deviceType))
                                    device.rssi?.let { append(" · RSSI $it dBm") }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val samples = rssiHistory[device.address].orEmpty()
                            if (samples.isNotEmpty()) {
                                Text("Sinal: atual ${samples.last()} dBm · mínimo ${samples.minOrNull()} dBm · máximo ${samples.maxOrNull()} dBm", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                RssiSparkline(samples)
                            }
                            if (selectedProximityAddress == device.address) {
                                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("TESTE DE PROXIMIDADE ATIVO", style = MaterialTheme.typography.labelMedium)
                                        Text(
                                            samples.lastOrNull()?.let { "Sinal atual: $it dBm · " + rssiQuality(it) }
                                                ?: "Aguardando leitura de sinal…",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Text("Aproxime-se e compare as leituras. O RSSI é uma estimativa, não mede distância exata.", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onTestProximity(device.address) }) {
                                    Text(if (selectedProximityAddress == device.address) "Atualizar proximidade" else "Testar proximidade")
                                }
                                OutlinedButton(onClick = { onPair(device.address) }) {
                                    Text(if (device.bonded) "Gerenciar conexão" else "Parear")
                                }
                                OutlinedButton(onClick = { onTogglePriority(device.address) }) {
                                    Text(if (priority) "Remover prioridade" else "Dar prioridade")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun rssiQuality(rssi: Int): String = when {
    rssi >= -55 -> "muito forte"
    rssi >= -67 -> "forte"
    rssi >= -75 -> "moderado"
    rssi >= -85 -> "fraco"
    else -> "muito fraco"
}

private fun deviceTypeLabel(type: Int): String = when (type) {
    BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Bluetooth clássico"
    BluetoothDevice.DEVICE_TYPE_LE -> "Bluetooth LE"
    BluetoothDevice.DEVICE_TYPE_DUAL -> "Dual mode"
    else -> "Tipo desconhecido"
}

private fun categoryLabel(majorClass: Int?, type: Int): String = when (majorClass) {
    BluetoothClass.Device.Major.AUDIO_VIDEO -> "Áudio/vídeo"
    BluetoothClass.Device.Major.PHONE -> "Telefone"
    BluetoothClass.Device.Major.COMPUTER -> "Computador"
    BluetoothClass.Device.Major.PERIPHERAL -> "Periférico"
    BluetoothClass.Device.Major.NETWORKING -> "Rede"
    BluetoothClass.Device.Major.IMAGING -> "Imagem"
    BluetoothClass.Device.Major.WEARABLE -> "Vestível"
    BluetoothClass.Device.Major.TOY -> "Brinquedo"
    BluetoothClass.Device.Major.HEALTH -> "Saúde"
    else -> if (type == BluetoothDevice.DEVICE_TYPE_LE) "Acessório BLE" else "Categoria não identificada"
}
