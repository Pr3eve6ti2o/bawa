package com.bawa.wallet

import org.junit.Assume
import java.net.InetSocketAddress
import java.net.Socket

/**
 * BH-611: live Anvil/fork tests skip (JUnit Assume) when
 * no local node is listening, instead of failing the whole
 * unit suite and verify.sh gate on machines without Anvil.
 * With the node up they run exactly as before.
 */
object LiveAnvilGuard {
    fun isListening(port: Int): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 300) }
        true
    }.getOrDefault(false)

    fun requirePort(port: Int) {
        Assume.assumeTrue(
            "live Anvil not listening on 127.0.0.1:$port — skipping (BH-611)",
            isListening(port),
        )
    }
}
