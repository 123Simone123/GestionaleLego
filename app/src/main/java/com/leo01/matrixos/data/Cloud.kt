package com.leo01.matrixos.data

import org.eclipse.paho.client.mqttv3.IMqttActionListener
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.IMqttToken
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.util.UUID

data class CloudCfg(
    val on: Boolean = false,
    val host: String = "",
    val port: Int = 8883,
    val user: String = "",
    val pass: String = "",
    val base: String = "",
) {
    val usable get() = on && host.isNotBlank() && base.isNotBlank()
}

/**
 * Collegamento al broker MQTT (es. EMQX Cloud Serverless, TLS sulla 8883).
 * Stessi comandi JSON del WebSocket, pubblicati su <base>/cmd.
 */
class Cloud(private val onMessage: (sub: String, payload: ByteArray) -> Unit, private val onLink: (Boolean) -> Unit) {
    private var client: MqttAsyncClient? = null
    private var cfg: CloudCfg? = null
    @Volatile var lastError: String = ""
        private set

    val connected: Boolean get() = try { client?.isConnected == true } catch (_: Exception) { false }

    @Synchronized
    fun connect(c: CloudCfg) {
        if (cfg == c && client != null) return
        close()
        cfg = c
        if (!c.usable) return
        val base = c.base.trim().trimEnd('/')
        val scheme = if (c.port == 1883) "tcp" else "ssl"
        val cl = try {
            MqttAsyncClient("$scheme://${c.host.trim()}:${c.port}", "leo01app-" + UUID.randomUUID().toString().take(8), MemoryPersistence())
        } catch (e: Exception) { lastError = e.message ?: "URI"; return }
        cl.setCallback(object : MqttCallbackExtended {
            override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                try {
                    cl.subscribe(arrayOf("$base/state", "$base/frame", "$base/config", "$base/alert", "$base/online"), intArrayOf(0, 0, 1, 1, 1))
                } catch (_: Exception) {}
                lastError = ""
                onLink(true)
            }
            override fun connectionLost(cause: Throwable?) { lastError = cause?.message ?: ""; onLink(false) }
            override fun messageArrived(topic: String, message: MqttMessage) {
                onMessage(topic.substringAfterLast('/'), message.payload)
            }
            override fun deliveryComplete(token: IMqttDeliveryToken?) {}
        })
        val opts = MqttConnectOptions().apply {
            isAutomaticReconnect = true
            isCleanSession = true
            keepAliveInterval = 30
            connectionTimeout = 10
            maxInflight = 50
            if (c.user.isNotBlank()) userName = c.user
            if (c.pass.isNotBlank()) password = c.pass.toCharArray()
        }
        client = cl
        try {
            cl.connect(opts, null, object : IMqttActionListener {
                override fun onSuccess(asyncActionToken: IMqttToken?) {}
                override fun onFailure(asyncActionToken: IMqttToken?, exception: Throwable?) {
                    lastError = exception?.message ?: "connect"
                    onLink(false)
                }
            })
        } catch (e: Exception) { lastError = e.message ?: "connect" }
    }

    fun publish(sub: String, payload: ByteArray, qos: Int = 1): Boolean {
        val c = client ?: return false
        val base = cfg?.base?.trim()?.trimEnd('/') ?: return false
        return try {
            if (!c.isConnected) return false
            c.publish("$base/$sub", payload, qos, false)
            true
        } catch (e: Exception) { false }
    }

    @Synchronized
    fun close() {
        val c = client
        client = null
        cfg = null
        if (c != null) Thread {
            try { if (c.isConnected) c.disconnect(1000).waitForCompletion(1500) } catch (_: Exception) {}
            try { c.close() } catch (_: Exception) {}
        }.start()
    }
}
