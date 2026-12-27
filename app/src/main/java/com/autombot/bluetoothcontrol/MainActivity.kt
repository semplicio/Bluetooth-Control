package com.autombot.bluetoothcontrol

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

data class NearbyDevice(
    val address: String,
    val name: String,
    val rssi: Int?,
    val bonded: Boolean,
    val deviceType: Int
)

class MainActivity : ComponentActivity() {
    private val devices = mutableStateListOf<NearbyDevice>()
    private var status by mutableStateOf("Pronto para pesquisar")
    private var scanning by mutableStateOf(false)
    private var receiverRegistered = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val allGranted = grants.values.all { it }
            if (allGranted) startDiscovery() else status = "Permissões Bluetooth não concedidas"
        }

    private val enableBluetoothLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (isBluetoothEnabled()) requestBluetoothPermissions()
            else status = "Bluetooth permanece desligado"
        }

    private val discoveryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                    @Suppress("DEPRECATION")
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                    if (device != null) addDevice(device, rssi.takeIf { it != Short.MIN_VALUE })
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    scanning = false
                    status = "Pesquisa concluída · ${devices.size} dispositivo(s)"
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Dashboard(
                        status = status,
                        scanning = scanning,
                        devices = devices,
                        onScan = ::beginScan,
                        onPair = ::requestPairing
                    )
                }
            }
        }
    }

    private fun bluetoothAdapter(): BluetoothAdapter? {
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        return manager.adapter
    }

    private fun isBluetoothEnabled(): Boolean {
        return try {
            bluetoothAdapter()?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }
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
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        val missing = required.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }

        if (missing.isEmpty()) startDiscovery()
        else permissionLauncher.launch(missing.toTypedArray())
    }

    @Suppress("MissingPermission")
    private fun startDiscovery() {
        val adapter = bluetoothAdapter()
        if (adapter == null) {
            status = "Este aparelho não oferece Bluetooth"
            return
        }

        try {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            devices.clear()

            // Mostra primeiro os dispositivos já pareados.
            adapter.bondedDevices.forEach { addDevice(it, null) }

            registerDiscoveryReceiver()
            scanning = adapter.startDiscovery()
            status = if (scanning) "Pesquisando dispositivos próximos…" else "Não foi possível iniciar a pesquisa"
        } catch (_: SecurityException) {
            scanning = false
            status = "Permissão Bluetooth insuficiente"
        }
    }

    private fun registerDiscoveryReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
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
            val item = NearbyDevice(
                address = device.address,
                name = name,
                rssi = rssi,
                bonded = device.bondState == BluetoothDevice.BOND_BONDED,
                deviceType = device.type
            )
            val index = devices.indexOfFirst { it.address == item.address }
            if (index >= 0) devices[index] = item else devices.add(item)
        } catch (_: SecurityException) {
            status = "O Android bloqueou o acesso aos detalhes do dispositivo"
        }
    }

    @Suppress("MissingPermission")
    private fun requestPairing(address: String) {
        val device = bluetoothAdapter()?.getRemoteDevice(address) ?: return
        try {
            if (device.bondState == BluetoothDevice.BOND_BONDED) {
                status = "Dispositivo já pareado. A conexão de áudio é gerenciada pelo Android."
            } else {
                val started = device.createBond()
                status = if (started) "Solicitação de pareamento enviada" else "Não foi possível solicitar pareamento"
            }
        } catch (_: SecurityException) {
            status = "Permissão para pareamento não concedida"
        } catch (_: IllegalArgumentException) {
            status = "Endereço Bluetooth inválido"
        }
    }

    override fun onDestroy() {
        if (scanning) {
            try {
                bluetoothAdapter()?.cancelDiscovery()
            } catch (_: SecurityException) {
                // O estado pode ter mudado durante o encerramento.
            }
        }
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
private fun Dashboard(
    status: String,
    scanning: Boolean,
    devices: List<NearbyDevice>,
    onScan: () -> Unit,
    onPair: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Bluetooth Control", style = MaterialTheme.typography.headlineSmall)
                Text("Device Manager", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("ᛒ", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("RADAR BLUETOOTH", style = MaterialTheme.typography.titleMedium)
                Text(status, style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onScan, modifier = Modifier.fillMaxWidth(), enabled = !scanning) {
                    Text(if (scanning) "PESQUISANDO…" else "INICIAR VARREDURA")
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Dispositivos encontrados", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            Text("${devices.size}", style = MaterialTheme.typography.titleMedium)
        }

        if (devices.isEmpty()) {
            Text("Nenhum dispositivo listado. Inicie uma varredura.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(devices, key = { it.address }) { device ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(device.name, style = MaterialTheme.typography.titleSmall)
                            Text(device.address, style = MaterialTheme.typography.bodySmall)
                            Text(
                                buildString {
                                    append(if (device.bonded) "Pareado" else "Não pareado")
                                    append(" · ")
                                    append(when (device.deviceType) {
                                        BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Bluetooth clássico"
                                        BluetoothDevice.DEVICE_TYPE_LE -> "Bluetooth LE"
                                        BluetoothDevice.DEVICE_TYPE_DUAL -> "Dual mode"
                                        else -> "Tipo desconhecido"
                                    })
                                    device.rssi?.let { append(" · RSSI ${it} dBm") }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(onClick = { onPair(device.address) }) {
                                Text(if (device.bonded) "Ver status" else "Solicitar pareamento")
                            }
                        }
                    }
                }
            }
        }
    }
}
