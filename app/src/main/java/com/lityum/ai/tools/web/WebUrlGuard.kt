package com.lityum.ai.tools.web

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

data class UrlGuardResult(
    val allowed: Boolean,
    val reason: String? = null
)

object WebUrlGuard {
    private val ALLOWED_SCHEMES = setOf("http", "https")
    private val BLOCKED_EXACT_HOSTS = setOf("localhost", "localhost.localdomain", "ip6-localhost", "ip6-loopback")
    private val BLOCKED_SUFFIXES = listOf(".localhost", ".local", ".internal", ".home.arpa")

    fun validate(rawUrl: String, resolveDns: Boolean = false): UrlGuardResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return UrlGuardResult(false, "URL boş olamaz.")

        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return UrlGuardResult(false, "Geçersiz URL formatı.")

        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme !in ALLOWED_SCHEMES) {
            return UrlGuardResult(false, "Desteklenmeyen protokol: '$scheme'. Sadece HTTP/HTTPS izinli.")
        }

        val host = uri.host?.trim()?.lowercase()?.removeSurrounding("[", "]")?.trimEnd('.')
            ?: return UrlGuardResult(false, "URL içinde geçerli host bulunamadı.")

        if (host in BLOCKED_EXACT_HOSTS || BLOCKED_SUFFIXES.any { host.endsWith(it) }) {
            return UrlGuardResult(false, "Yerel/dahili host engellendi: $host")
        }

        parseLiteralIp(host)?.let { addr ->
            checkInetAddress(addr)?.let { reason ->
                return UrlGuardResult(false, reason)
            }
            return UrlGuardResult(true)
        }

        if (resolveDns) {
            val resolved = runCatching { InetAddress.getAllByName(host).toList() }.getOrElse {
                return UrlGuardResult(false, "Host çözümlenemedi: $host")
            }
            for (addr in resolved) {
                checkInetAddress(addr)?.let { reason ->
                    return UrlGuardResult(false, "$host -> $reason")
                }
            }
        }

        return UrlGuardResult(true)
    }

    private fun parseLiteralIp(host: String): InetAddress? {
        val isIpv4Literal = host.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$"""))
        val isIpv6Literal = host.contains(':')
        if (!isIpv4Literal && !isIpv6Literal) return null
        return runCatching { InetAddress.getByName(host) }.getOrNull()
    }

    private fun checkInetAddress(addr: InetAddress): String? {
        if (addr.isLoopbackAddress) return "Loopback adresi engellendi (${addr.hostAddress})."
        if (addr.isLinkLocalAddress) return "Link-local adresi engellendi (${addr.hostAddress})."
        if (addr.isSiteLocalAddress) return "Özel/site-local adresi engellendi (${addr.hostAddress})."
        if (addr.isAnyLocalAddress) return "Belirtilmemiş adres engellendi (${addr.hostAddress})."
        if (addr.isMulticastAddress) return "Multicast adresi engellendi (${addr.hostAddress})."

        return when (addr) {
            is Inet4Address -> checkIpv4Bytes(addr.address, addr.hostAddress.orEmpty())
            is Inet6Address -> checkIpv6Bytes(addr.address, addr.hostAddress.orEmpty())
            else -> null
        }
    }

    private fun checkIpv4Bytes(b: ByteArray, display: String): String? {
        if (b.size != 4) return null
        val o0 = b[0].toInt() and 0xFF
        val o1 = b[1].toInt() and 0xFF
        return when {
            o0 == 0 -> "0.0.0.0/8 ağı engellendi ($display)."
            o0 == 10 -> "Özel ağ 10.0.0.0/8 engellendi ($display)."
            o0 == 127 -> "Loopback 127.0.0.0/8 engellendi ($display)."
            o0 == 169 && o1 == 254 -> "Link-local 169.254.0.0/16 engellendi ($display)."
            o0 == 172 && o1 in 16..31 -> "Özel ağ 172.16.0.0/12 engellendi ($display)."
            o0 == 192 && o1 == 168 -> "Özel ağ 192.168.0.0/16 engellendi ($display)."
            o0 == 100 && o1 in 64..127 -> "CGNAT 100.64.0.0/10 engellendi ($display)."
            o0 >= 224 -> "Ayrılmış/multicast IP engellendi ($display)."
            else -> null
        }
    }

    private fun checkIpv6Bytes(b: ByteArray, display: String): String? {
        if (b.size != 16) return null
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF

        val isLoopback = (0..14).all { b[it].toInt() == 0 } && (b[15].toInt() and 0xFF) == 1
        if (isLoopback) return "IPv6 loopback ::1 engellendi ($display)."
        if ((b0 and 0xFE) == 0xFC) return "IPv6 özel ağ fc00::/7 engellendi ($display)."
        if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return "IPv6 link-local fe80::/10 engellendi ($display)."

        val isIpv4Mapped = (0..9).all { b[it].toInt() == 0 } &&
            (b[10].toInt() and 0xFF) == 0xFF &&
            (b[11].toInt() and 0xFF) == 0xFF
        if (isIpv4Mapped) {
            return checkIpv4Bytes(b.copyOfRange(12, 16), display)
        }
        return null
    }
}
