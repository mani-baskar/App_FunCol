package com.example.print

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.FunColRepository
import com.example.data.db.PrintJobEntity
import com.example.data.db.PrinterProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

data class PairedPrinterDevice(
    val name: String,
    val macAddress: String
)

sealed class PrintSendOutcome {
    data object Sent : PrintSendOutcome()
    data class FailedBeforeBytes(val reason: String) : PrintSendOutcome()
    data class OutcomeUnknownAfterBytes(val reason: String) : PrintSendOutcome()
}

/**
 * Real Bluetooth Classic SPP 58mm thermal printer transport with single-writer serialization
 * and explicit distinction between pre-send failure (safe retry) and mid-send failure (inspect paper, T12).
 */
class BluetoothPrinterTransport(
    private val context: Context,
    private val repository: FunColRepository
) {
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val writeMutex = Mutex()

    fun hasBluetoothPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isBluetoothAvailableAndEnabled(): Boolean {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = manager?.adapter
        return adapter != null && adapter.isEnabled
    }

    @SuppressLint("MissingPermission")
    fun listBondedPrinters(): Result<List<PairedPrinterDevice>> {
        if (!hasBluetoothPermission()) {
            return Result.failure(SecurityException("Bluetooth permission not granted. Grant permission when pairing printer."))
        }
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
            ?: return Result.failure(IllegalStateException("Bluetooth hardware unavailable on this device."))
        if (!adapter.isEnabled) {
            return Result.failure(IllegalStateException("Bluetooth is turned off. Enable Bluetooth to pair a 58mm printer."))
        }
        val list = adapter.bondedDevices.orEmpty().map { dev ->
            PairedPrinterDevice(
                name = dev.name ?: "Bluetooth Printer",
                macAddress = dev.address
            )
        }
        return Result.success(list)
    }

    suspend fun dispatchPrintJob(job: PrintJobEntity, profile: PrinterProfileEntity): PrintSendOutcome {
        val spec = SlipRenderSpec.fromSnapshotJson(job.snapshotJson)
        val bitmap = ThermalSlipRenderer.renderSlipBitmap(context, spec.copy(widthDots = profile.printableWidthDots))
        val escPosBytes = ThermalSlipRenderer.encodeEscPosRaster(bitmap, profile.feedLines)

        repository.updatePrintJobStatus(job.jobId, "SENDING")
        val outcome = sendEscPosBytes(profile, escPosBytes)
        when (outcome) {
            is PrintSendOutcome.Sent -> repository.updatePrintJobStatus(job.jobId, "SENT", null)
            is PrintSendOutcome.FailedBeforeBytes -> repository.updatePrintJobStatus(job.jobId, "FAILED", outcome.reason)
            is PrintSendOutcome.OutcomeUnknownAfterBytes -> repository.updatePrintJobStatus(job.jobId, "OUTCOME_UNKNOWN", outcome.reason)
        }
        return outcome
    }

    suspend fun sendCalibrationStrip(profile: PrinterProfileEntity, ditherMode: DitherMode): PrintSendOutcome {
        val bmp = ThermalSlipRenderer.renderCalibrationStrip(profile.printableWidthDots, ditherMode)
        val bytes = ThermalSlipRenderer.encodeEscPosRaster(bmp, profile.feedLines)
        return sendEscPosBytes(profile, bytes)
    }

    @SuppressLint("MissingPermission")
    suspend fun sendEscPosBytes(profile: PrinterProfileEntity, payload: ByteArray): PrintSendOutcome =
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                if (profile.macAddress.isBlank()) {
                    return@withContext PrintSendOutcome.FailedBeforeBytes(
                        "No Bluetooth printer paired yet. Select a paired 58mm printer in Print Studio (or use private on-screen serial)."
                    )
                }
                if (!hasBluetoothPermission()) {
                    return@withContext PrintSendOutcome.FailedBeforeBytes("Bluetooth Connect permission required.")
                }
                val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                val adapter = manager?.adapter
                    ?: return@withContext PrintSendOutcome.FailedBeforeBytes("Bluetooth adapter unavailable.")
                if (!adapter.isEnabled) {
                    return@withContext PrintSendOutcome.FailedBeforeBytes("Bluetooth is disabled.")
                }

                var bytesSent = 0
                try {
                    val device: BluetoothDevice = adapter.getRemoteDevice(profile.macAddress)
                    val socket = device.createRfcommSocketToServiceRecord(sppUuid)
                    socket.use { sock ->
                        sock.connect()
                        val out = sock.outputStream
                        val chunk = profile.packetSize.coerceIn(64, 1024)
                        var offset = 0
                        while (offset < payload.size) {
                            val len = minOf(chunk, payload.size - offset)
                            out.write(payload, offset, len)
                            bytesSent += len
                            offset += len
                        }
                        out.flush()
                    }
                    PrintSendOutcome.Sent
                } catch (e: Exception) {
                    if (bytesSent == 0) {
                        PrintSendOutcome.FailedBeforeBytes(e.message ?: "Could not connect to printer before sending.")
                    } else {
                        PrintSendOutcome.OutcomeUnknownAfterBytes(
                            "Disconnected after sending $bytesSent/${payload.size} bytes. Inspect paper before retrying."
                        )
                    }
                }
            }
        }
}
