package app.totp

import app.totp.core.ffi.CoreException
import app.totp.core.ffi.MergeResult
import app.totp.core.ffi.importBackupJson
import app.totp.core.ffi.mergeAccounts
import app.totp.core.ffi.openPairingPayload
import app.totp.core.ffi.pairingEnvelopeFromJson
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PairingEndpoint(
    val host: String,
    val port: Int,
    val sessionId: String,
    val code: String,
)

sealed interface PairingScanResult {
    data class Ready(val endpoint: PairingEndpoint) : PairingScanResult
    data class Rejected(val reason: String) : PairingScanResult
}

fun acceptPairingPayloads(payloads: List<String>): PairingScanResult {
    val matches = payloads.mapNotNull { parseTotpSyncUri(it) }
    return when (matches.size) {
        1 -> PairingScanResult.Ready(matches.single())
        0 -> PairingScanResult.Rejected(if (payloads.isEmpty()) "没有识别到二维码" else "不是配对二维码（需要 totp-sync://）")
        else -> PairingScanResult.Rejected("扫到多个二维码，请只对准电脑上的配对码")
    }
}

fun parseTotpSyncUri(raw: String): PairingEndpoint? {
    val text = raw.trim()
    if (!text.startsWith("totp-sync://", ignoreCase = true)) return null
    val withoutScheme = text.removePrefix("totp-sync://").removePrefix("TOTP-SYNC://")
    val pathAndQuery = withoutScheme.split("?", limit = 2)
    val authorityAndPath = pathAndQuery[0]
    val query = pathAndQuery.getOrNull(1).orEmpty()
    val slash = authorityAndPath.indexOf('/')
    if (slash <= 0) return null
    val hostPort = authorityAndPath.substring(0, slash)
    val sessionId = authorityAndPath.substring(slash + 1).trim('/').substringBefore('/')
    if (sessionId.isEmpty()) return null
    val colon = hostPort.lastIndexOf(':')
    if (colon <= 0) return null
    val host = hostPort.substring(0, colon)
    val port = hostPort.substring(colon + 1).toIntOrNull() ?: return null
    if (host.isEmpty() || port !in 1..65535) return null
    val code = queryParams(query)["c"]?.takeIf { it.isNotEmpty() } ?: return null
    return PairingEndpoint(host, port, sessionId, code)
}

data class PairingImportSummary(
    val added: Int,
    val updated: Int,
    val unchanged: Int,
    val skipped: Int,
)

suspend fun receiveAndMerge(endpoint: PairingEndpoint, store: AccountStore): PairingImportSummary =
    withContext(Dispatchers.IO) {
        val url = URL("http://${endpoint.host}:${endpoint.port}/v1/${endpoint.sessionId}?c=${endpoint.code}")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 15_000
            requestMethod = "GET"
            instanceFollowRedirects = false
        }
        try {
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()
            when (code) {
                200 -> Unit
                401 -> throw PairingReceiveException("配对码不正确")
                else -> throw PairingReceiveException(
                    if (body.isBlank()) "连接失败（HTTP $code），请确认手机与电脑在同一局域网"
                    else "连接失败（HTTP $code）",
                )
            }
            val envelope = try {
                pairingEnvelopeFromJson(body)
            } catch (_: CoreException) {
                throw PairingReceiveException("无法解析电脑返回的数据")
            }
            val plaintext = try {
                openPairingPayload(endpoint.code, envelope)
            } catch (_: CoreException.PairingAuth) {
                throw PairingReceiveException("配对码不正确或数据已被篡改")
            } catch (_: CoreException) {
                throw PairingReceiveException("解密失败")
            }
            val imported = try {
                importBackupJson(plaintext)
            } catch (error: CoreException.BackupFormat) {
                throw PairingReceiveException(error.v1)
            }
            val local = store.accounts().map { it.toAccount() }
            val merged: MergeResult = mergeAccounts(local, imported.accounts)
            store.applyMerge(merged)
            PairingImportSummary(
                added = merged.added,
                updated = merged.updated,
                unchanged = merged.unchanged,
                skipped = imported.skipped,
            )
        } catch (error: PairingReceiveException) {
            throw error
        } catch (error: Exception) {
            throw PairingReceiveException(
                "无法连接电脑：${error.localizedMessage ?: "请确认同一局域网且电脑正在发送"}",
            )
        } finally {
            connection.disconnect()
        }
    }

class PairingReceiveException(message: String) : Exception(message)

private fun queryParams(query: String): Map<String, String> {
    if (query.isEmpty()) return emptyMap()
    return query.split("&").mapNotNull { pair ->
        val parts = pair.split("=", limit = 2)
        if (parts.isEmpty() || parts[0].isEmpty()) return@mapNotNull null
        val key = URLDecoder.decode(parts[0], Charsets.UTF_8.name())
        val value = if (parts.size > 1) URLDecoder.decode(parts[1], Charsets.UTF_8.name()) else ""
        key to value
    }.toMap()
}
