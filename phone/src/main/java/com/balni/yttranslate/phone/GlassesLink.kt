package com.balni.yttranslate.phone

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID

/**
 * 안경과의 블루투스 SPP 서버 — Balni 내비·Balni 부동산 급매와 같은 구조.
 *  · 폰이 서버(insecure + secure RFCOMM), 안경이 클라이언트로 접속한다.
 *  · 메시지는 JSON 한 줄(`\n` 구분).
 *  · 새 안경이 접속하면 마지막으로 보낸 `schedule` 메시지를 다시 보낸다.
 *  · 사용자의 로키드 안경은 블루투스 이름 `Glasses_7727` 로 페어링되어 있다.
 */
class GlassesLink(
    private val context: Context,
    private val onClientChanged: (() -> Unit)? = null,
    private val onMessage: ((String) -> Unit)? = null
) {
    companion object {
        private const val TAG = "YtTranslateGlassesLink"
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val SERVICE_NAME = "BalniYtTranslate"
        private const val SERVICE_NAME_SECURE = "BalniYtTranslate_S"
        const val GLASSES_BT_NAME = "Glasses_7727"
    }

    private class Session(val socket: BluetoothSocket, val writer: BufferedWriter)

    private val sessions = java.util.Collections.synchronizedList(ArrayList<Session>())
    private var insecureServer: BluetoothServerSocket? = null
    private var secureServer: BluetoothServerSocket? = null

    @Volatile
    private var running = false

    val clientCount: Int get() = sessions.size
    val isRunning: Boolean get() = running

    /** 접속할 때마다 다시 보낼 최근 schedule 메시지 */
    @Volatile
    var replayJson: String? = null

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        running = true
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = manager?.adapter
        if (adapter == null) {
            Log.w(TAG, "블루투스를 쓸 수 없습니다")
            running = false
            return
        }
        try {
            insecureServer = adapter.listenUsingInsecureRfcommWithServiceRecord(SERVICE_NAME, SPP_UUID)
            acceptLoop(insecureServer!!, "Insecure")
        } catch (e: Exception) {
            Log.w(TAG, "insecure 서버 시작 실패: ${e.message}")
        }
        try {
            secureServer = adapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME_SECURE, SPP_UUID)
            acceptLoop(secureServer!!, "Secure")
        } catch (e: Exception) {
            Log.w(TAG, "secure 서버 시작 실패: ${e.message}")
        }
        if (insecureServer == null && secureServer == null) running = false
    }

    @SuppressLint("MissingPermission")
    private fun acceptLoop(server: BluetoothServerSocket, label: String) {
        Thread {
            Log.i(TAG, "$label SPP 서버 대기 중")
            while (running) {
                try {
                    val socket = server.accept() ?: continue
                    val address = try { socket.remoteDevice.address } catch (_: Exception) { "?" }
                    val name = try { socket.remoteDevice.name } catch (_: Exception) { null }
                    Log.i(TAG, "$label 연결됨: ${name ?: address}")
                    val writer = BufferedWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8))
                    val session = Session(socket, writer)
                    sessions.add(session)
                    onClientChanged?.invoke()
                    replayJson?.let { sendTo(writer, it) }
                    readLoop(session)
                } catch (e: Exception) {
                    if (running) Log.w(TAG, "$label accept 오류: ${e.message}")
                }
            }
        }.start()
    }

    private fun readLoop(session: Session) {
        Thread {
            try {
                val reader = BufferedReader(InputStreamReader(session.socket.inputStream, Charsets.UTF_8))
                while (running) {
                    val line = reader.readLine() ?: break
                    if (line.length > 2048) continue
                    Log.d(TAG, "안경 → 폰: $line")
                    onMessage?.invoke(line)
                }
            } catch (_: Exception) {
            } finally {
                sessions.remove(session)
                try { session.socket.close() } catch (_: Exception) {}
                onClientChanged?.invoke()
                Log.i(TAG, "안경 연결 종료 (남은 ${sessions.size}대)")
            }
        }.start()
    }

    /** 모든 안경에 한 줄 보내기 — 보낸 대수 */
    fun broadcast(json: String): Int {
        val snapshot = sessions.toList()
        var sent = 0
        for (s in snapshot) {
            if (sendTo(s.writer, json)) sent++ else sessions.remove(s)
        }
        return sent
    }

    /** 일정 메시지 — 보내고, 다음 접속 때 다시 보낼 수 있게 기억한다 */
    fun broadcastSubtitle(json: String): Int {
        replayJson = json
        return broadcast(json)
    }

    private fun sendTo(writer: BufferedWriter, json: String): Boolean = try {
        synchronized(writer) {
            writer.write(json)
            writer.newLine()
            writer.flush()
        }
        true
    } catch (e: Exception) {
        Log.w(TAG, "전송 실패: ${e.message}")
        false
    }

    fun stop() {
        running = false
        try { insecureServer?.close() } catch (_: Exception) {}
        try { secureServer?.close() } catch (_: Exception) {}
        insecureServer = null
        secureServer = null
        for (s in sessions.toList()) {
            try { s.socket.close() } catch (_: Exception) {}
        }
        sessions.clear()
        onClientChanged?.invoke()
        Log.i(TAG, "SPP 서버 종료")
    }
}
