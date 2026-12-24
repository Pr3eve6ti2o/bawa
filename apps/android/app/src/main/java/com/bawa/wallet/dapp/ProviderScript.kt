package com.bawa.wallet.dapp

/**
 * CONNECT3H: the injected EIP-1193 provider script.
 *
 * Trust shape: the script is injected by the native side
 * into the MAIN frame only (WebView.evaluateJavascript), and
 * every bridge message carries a per-page-load secret token
 * that lives only in this script's closure — never on
 * window, never in the DOM. A cross-origin iframe cannot
 * read the main frame's closure (same-origin policy), so it
 * cannot forge bridge messages even though Android exposes
 * the JavascriptInterface object to all frames. The native
 * side additionally binds every request to the main-frame
 * origin it observed itself and rotates/invalidates the
 * token on every navigation.
 *
 * Identity is honest: isMetaMask is false, isBawaWallet
 * is true, and EIP-6963 announces name/rdns as Bawa
 * Wallet. No other wallet is impersonated.
 */
object ProviderScript {

    const val BRIDGE_NAME = "__bawaNative"
    private const val TOKEN_PLACEHOLDER = "__BAWA_TOKEN__"
    private const val CHAIN_PLACEHOLDER = "__BAWA_CHAIN_ID__"
    private const val ACCOUNT_PLACEHOLDER = "__BAWA_ACCOUNT__"

    /**
     * Builds the injection script for one page load.
     * [token] is the per-load bridge secret; [chainIdHex] and
     * [account] seed the synchronous provider properties
     * (account only when this origin is already connected).
     */
    fun build(token: String, chainIdHex: String, account: String?): String =
        SCRIPT
            .replace("__BAWA_UUID__", java.util.UUID.randomUUID().toString())
            .replace(TOKEN_PLACEHOLDER, token)
            .replace(CHAIN_PLACEHOLDER, chainIdHex)
            .replace(ACCOUNT_PLACEHOLDER, account ?: "")

    /** JS that delivers a native response/event into the page. */
    fun deliver(json: String): String =
        "window.__bawaProvider&&window.__bawaProvider._deliver(" +
            jsStringLiteral(json) + ");"

    private fun jsStringLiteral(text: String): String {
        val out = StringBuilder("\"")
        for (ch in text) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\u2028' -> out.append("\\u2028")
                '\u2029' -> out.append("\\u2029")
                '<' -> out.append("\\u003c")
                else -> if (ch.code < 0x20) {
                    out.append("\\u%04x".format(ch.code))
                } else {
                    out.append(ch)
                }
            }
        }
        return out.append('"').toString()
    }

    // Mint rounded-square wallet mark (matches the app icon
    // family); a data URI so EIP-6963 needs no network fetch.
    private const val ICON_DATA_URI =
        "data:image/svg+xml;base64," +
            "PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCA2NCA2NCI+" +
            "PHJlY3Qgd2lkdGg9IjY0IiBoZWlnaHQ9IjY0IiByeD0iMTQiIGZpbGw9IiM5RUVBQzgiLz48cGF0aCBkPS" +
            "JNMTYgMjBoMzJhNiA2IDAgMCAxIDYgNnYyMGg2IDYgMCAwIDEtNiA2SDIwYTYgNiAwIDAgMS02LTZW" +
            "MjBhNiA2IDAgMCAxIDYtNloiIGZpbGw9IiMxNjNEMzMiLz48Y2lyY2xlIGN4PSI0NCIgY3k9IjM2IiByPS" +
            "I0IiBmaWxsPSIjOUVFQUM4Ii8+PC9zdmc+"

    private val SCRIPT = """
(function () {
  if (window.__bawaProvider) { return; }
  var token = "$TOKEN_PLACEHOLDER";
  var nextId = 1;
  var pending = {};
  var listeners = {};
  function emit(event, payload) {
    var list = listeners[event] || [];
    list.slice().forEach(function (fn) {
      try { fn(payload); } catch (e) { /* page listener error */ }
    });
  }
  var provider = {
    isMetaMask: false,
    isBawaWallet: true,
    chainId: "$CHAIN_PLACEHOLDER",
    networkVersion: String(parseInt("$CHAIN_PLACEHOLDER", 16)),
    selectedAddress: "$ACCOUNT_PLACEHOLDER" || null,
    isConnected: function () { return true; },
    request: function (args) {
      if (!args || typeof args.method !== "string") {
        return Promise.reject({ code: -32602, message: "Invalid request." });
      }
      var id = nextId++;
      return new Promise(function (resolve, reject) {
        pending[id] = { resolve: resolve, reject: reject };
        try {
          window.$BRIDGE_NAME.postMessage(JSON.stringify({
            token: token, id: id, method: args.method,
            params: args.params === undefined ? null : args.params
          }));
        } catch (e) {
          delete pending[id];
          reject({ code: 4900, message: "The provider is disconnected." });
        }
      });
    },
    on: function (event, fn) {
      if (typeof fn !== "function") { return provider; }
      (listeners[event] = listeners[event] || []).push(fn);
      return provider;
    },
    once: function (event, fn) {
      var wrapped = function (payload) {
        provider.removeListener(event, wrapped);
        fn(payload);
      };
      return provider.on(event, wrapped);
    },
    removeListener: function (event, fn) {
      var list = listeners[event] || [];
      listeners[event] = list.filter(function (f) { return f !== fn; });
      return provider;
    },
    removeAllListeners: function (event) {
      if (event) { delete listeners[event]; } else { listeners = {}; }
      return provider;
    },
    // Legacy surface older dApps still call.
    enable: function () {
      return provider.request({ method: "eth_requestAccounts" });
    },
    send: function (methodOrPayload, paramsOrCallback) {
      if (typeof methodOrPayload === "string") {
        return provider.request({ method: methodOrPayload, params: paramsOrCallback });
      }
      return provider.sendAsync(methodOrPayload, paramsOrCallback);
    },
    sendAsync: function (payload, callback) {
      provider.request({ method: payload.method, params: payload.params }).then(
        function (result) {
          callback(null, { id: payload.id, jsonrpc: "2.0", result: result });
        },
        function (error) {
          callback(error, { id: payload.id, jsonrpc: "2.0", error: error });
        }
      );
    },
    _deliver: function (json) {
      var message;
      try { message = JSON.parse(json); } catch (e) { return; }
      if (message.event) {
        if (message.event === "chainChanged") {
          provider.chainId = message.data;
          provider.networkVersion = String(parseInt(message.data, 16));
        }
        if (message.event === "accountsChanged") {
          provider.selectedAddress =
            (message.data && message.data[0]) || null;
        }
        if (message.event === "connect") {
          provider.chainId = message.data.chainId;
          provider.networkVersion =
            String(parseInt(message.data.chainId, 16));
        }
        if (message.event === "disconnect") {
          provider.selectedAddress = null;
        }
        emit(message.event, message.data);
        return;
      }
      var entry = pending[message.id];
      if (!entry) { return; }
      delete pending[message.id];
      if (message.error) {
        var error = new Error(message.error.message || "Request failed.");
        error.code = message.error.code;
        entry.reject(error);
      } else {
        if (message.method === "eth_requestAccounts" ||
            message.method === "eth_accounts") {
          provider.selectedAddress =
            (message.result && message.result[0]) || null;
        }
        entry.resolve(message.result);
      }
    }
  };
  Object.defineProperty(window, "__bawaProvider", {
    value: provider, writable: false, configurable: true
  });
  // Do not clobber another wallet the page already found;
  // EIP-6963 is the discovery path when window.ethereum is
  // taken. When free, window.ethereum is ours.
  if (!window.ethereum) {
    try {
      Object.defineProperty(window, "ethereum", {
        value: provider, writable: false, configurable: true
      });
    } catch (e) { window.ethereum = provider; }
  }
  var info = Object.freeze({
    uuid: "__BAWA_UUID__",
    name: "Bawa wallet",
    icon: "$ICON_DATA_URI",
    rdns: "com.bawa.wallet"
  });
  function announce() {
    window.dispatchEvent(new CustomEvent("eip6963:announceProvider", {
      detail: Object.freeze({ info: info, provider: provider })
    }));
  }
  window.addEventListener("eip6963:requestProvider", announce);
  announce();
  window.dispatchEvent(new Event("ethereum#initialized"));
})();
""".trimIndent()
}
