package com.example.elmcansniffer

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.io.BufferedReader
import java.io.File
import java.io.FileWriter
import java.io.InputStreamReader
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var spinnerDevices: Spinner
    private lateinit var etFilterId: EditText
    private lateinit var btnConnect: Button
    private lateinit var btnStop: Button
    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView
    private lateinit var scrollView: ScrollView

    private var bluetoothAdapter: BluetoothAdapter? = null
    private var pairedDevices: List<BluetoothDevice> = emptyList()
    private var btSocket: BluetoothSocket? = null
    private var outputStream: OutputStream? = null

    @Volatile
    private var isLogging = false
    private var logFile: File? = null
    private var fileWriter: FileWriter? = null

    // Standard Serial Port Profile (SPP) UUID used by ELM327 Bluetooth adapters
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.values.all { it }) {
            loadPairedDevices()
        } else {
            tvStatus.text = "Status: Bluetooth permission denied"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        spinnerDevices = findViewById(R.id.spinnerDevices)
        etFilterId = findViewById(R.id.etFilterId)
        btnConnect = findViewById(R.id.btnConnect)
        btnStop = findViewById(R.id.btnStop)
        tvStatus = findViewById(R.id.tvStatus)
        tvLog = findViewById(R.id.tvLog)
        scrollView = findViewById(R.id.scrollView)

        val btManager = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = btManager.adapter

        checkPermissionsAndLoadDevices()

        btnConnect.setOnClickListener {
            val selectedIndex = spinnerDevices.selectedItemPosition
            if (selectedIndex in pairedDevices.indices) {
                val device = pairedDevices[selectedIndex]
                val filterId = etFilterId.text.toString().trim().uppercase()
                startSniffing(device, filterId)
            } else {
                Toast.makeText(this, "No Bluetooth device selected", Toast.LENGTH_SHORT).show()
            }
        }

        btnStop.setOnClickListener {
            stopSniffing()
        }
    }

    private fun checkPermissionsAndLoadDevices() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val needed = arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
            if (needed.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }) {
                loadPairedDevices()
            } else {
                permissionLauncher.launch(needed)
            }
        } else {
            loadPairedDevices()
        }
    }

    @SuppressLint("MissingPermission")
    private fun loadPairedDevices() {
        val bonded = bluetoothAdapter?.bondedDevices ?: emptySet()
        pairedDevices = bonded.toList()
        val names = pairedDevices.map { "${it.name ?: "Unknown"} (${it.address})" }

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            if (names.isEmpty()) listOf("No paired devices found") else names
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerDevices.adapter = adapter
    }

    @SuppressLint("MissingPermission")
    private fun startSniffing(device: BluetoothDevice, filterId: String) {
        btnConnect.isEnabled = false
        btnStop.isEnabled = true
        tvStatus.text = "Status: Connecting to ${device.name}..."
        tvLog.text = ""

        thread {
            try {
                // Connect using SPP
                btSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                btSocket?.connect()
                outputStream = btSocket?.outputStream
                val reader = BufferedReader(InputStreamReader(btSocket?.inputStream))

                runOnUiThread {
                    tvStatus.text = "Status: Initializing ELM327..."
                }

                // Prepare CSV log file in app's external files folder
                val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                logFile = File(getExternalFilesDir(null), "can_log_$timeStamp.csv")
                fileWriter = FileWriter(logFile, true)
                fileWriter?.append("Timestamp_ms,Raw_Frame\n")

                // ELM327 initialization sequence
                val initCommands = mutableListOf(
                    "AT Z",      // Reset
                    "AT E0",     // Echo off
                    "AT L0",     // Linefeeds off
                    "AT H1",     // Headers ON (shows CAN IDs)
                    "AT S1",     // Spaces ON
                    "AT CAF0",   // Auto formatting OFF (raw frames)
                    "AT SP 6"    // ISO 15765-4 CAN (11 bit ID, 500 kbaud)
                )

                // Add optional ID filter to prevent BUFFER FULL on cheap clones
                if (filterId.isNotEmpty()) {
                    initCommands.add("AT CRA $filterId")
                }

                for (cmd in initCommands) {
                    sendCommand(cmd)
                    Thread.sleep(250)
                    appendLog("> $cmd")
                }

                // Start Monitor All mode
                isLogging = true
                runOnUiThread {
                    tvStatus.text = "Status: Logging to ${logFile?.name}"
                }
                sendCommand("AT MA")

                // Read loop
                while (isLogging) {
                    val line = reader.readLine()?.trim() ?: continue
                    if (line.isEmpty() || line == ">") continue

                    val now = System.currentTimeMillis()
                    fileWriter?.append("$now,\"$line\"\n")

                    // Flush periodically and update UI
                    fileWriter?.flush()
                    appendLog("$now | $line")
                }

            } catch (e: Exception) {
                runOnUiThread {
                    tvStatus.text = "Status: Error - ${e.message}"
                    appendLog("[ERROR] ${e.message}")
                    btnConnect.isEnabled = true
                    btnStop.isEnabled = false
                }
            } finally {
                cleanup()
            }
        }
    }

    private fun sendCommand(cmd: String) {
        outputStream?.write((cmd + "\r").toByteArray())
        outputStream?.flush()
    }

    private fun stopSniffing() {
        isLogging = false
        thread {
            try {
                // Sending any character stops AT MA
                sendCommand("\r")
                Thread.sleep(100)
            } catch (_: Exception) {}
            cleanup()
            runOnUiThread {
                tvStatus.text = "Status: Saved -> ${logFile?.absolutePath}"
                btnConnect.isEnabled = true
                btnStop.isEnabled = false
            }
        }
    }

    private fun cleanup() {
        try { fileWriter?.flush(); fileWriter?.close() } catch (_: Exception) {}
        try { btSocket?.close() } catch (_: Exception) {}
    }

    private fun appendLog(text: String) {
        runOnUiThread {
            // Keep UI text buffer bounded so the app doesn't lag on heavy bus traffic
            if (tvLog.text.length > 15000) {
                tvLog.text = tvLog.text.takeLast(8000)
            }
            tvLog.append("$text\n")
            scrollView.post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        isLogging = false
        cleanup()
    }
}
