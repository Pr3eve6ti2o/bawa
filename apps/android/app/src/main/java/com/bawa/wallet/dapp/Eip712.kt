package com.bawa.wallet.dapp

import com.bawa.wallet.chains.Hex
import com.bawa.wallet.qr.AddressValidation
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.bouncycastle.jcajce.provider.digest.Keccak
import java.math.BigInteger

/**
 * CONNECT3H: EIP-712 typed-data hashing, implemented from
 * the specification (encodeType / encodeData / hashStruct /
 * domainSeparator) over the same Keccak the send pipeline
 * uses. Supports the full standard type system dApps use:
 * address, bool, string, bytes, bytesN, uintN/intN (values as
 * JSON numbers or decimal/hex strings), fixed/dynamic arrays
 * and nested structs. Anything malformed is a clean
 * [DappError] invalid-params, never a crash and never a
 * silently wrong digest: unknown types, missing fields,
 * out-of-range integers and bad addresses all refuse.
 *
 * Verified against the EIP-712 specification's worked
 * example (Ether Mail) in Eip712Test.
 */
object Eip712 {

    data class TypedData(
        val types: Map<String, List<Field>>,
        val primaryType: String,
        val domain: JsonObject,
        val message: JsonObject,
    )

    data class Field(val name: String, val type: String)

    private const val MAX_DEPTH = 16
    private const val MAX_FIELDS = 256

    fun parse(obj: JsonObject): TypedData {
        val typesObj = obj["types"] as? JsonObject
            ?: throw DappError.invalidParams("Typed data is missing types.")
        val primaryType = (obj["primaryType"] as? JsonPrimitive)?.contentOrNull
            ?.ifBlank { null }
            ?: throw DappError.invalidParams("Typed data is missing primaryType.")
        val domain = obj["domain"] as? JsonObject ?: JsonObject(emptyMap())
        val message = obj["message"] as? JsonObject
            ?: throw DappError.invalidParams("Typed data is missing message.")
        val types = mutableMapOf<String, List<Field>>()
        for ((name, element) in typesObj) {
            val fields = element as? JsonArray
                ?: throw DappError.invalidParams("Typed data type $name is malformed.")
            if (fields.size > MAX_FIELDS) {
                throw DappError.invalidParams("Typed data type $name has too many fields.")
            }
            types[name] = fields.map { fieldElement ->
                val field = fieldElement as? JsonObject
                    ?: throw DappError.invalidParams("Typed data field is malformed.")
                val fieldName = (field["name"] as? JsonPrimitive)?.contentOrNull
                    ?.ifBlank { null }
                    ?: throw DappError.invalidParams("Typed data field is missing a name.")
                val fieldType = (field["type"] as? JsonPrimitive)?.contentOrNull
                    ?.ifBlank { null }
                    ?: throw DappError.invalidParams("Typed data field is missing a type.")
                Field(fieldName, fieldType)
            }
        }
        if (primaryType !in types) {
            throw DappError.invalidParams("Typed data primaryType is not defined.")
        }
        // Some libraries omit EIP712Domain from types; the
        // domain separator is then defined by the domain
        // fields actually present, in canonical order.
        if ("EIP712Domain" !in types) {
            val canonical = listOf(
                "name" to "string",
                "version" to "string",
                "chainId" to "uint256",
                "verifyingContract" to "address",
                "salt" to "bytes32",
            )
            types["EIP712Domain"] = canonical
                .filter { (name, _) -> domain.containsKey(name) }
                .map { (name, type) -> Field(name, type) }
        }
        return TypedData(types, primaryType, domain, message)
    }

    /** The domain chainId when present (number or string). */
    fun domainChainId(typed: TypedData): Long? {
        val raw = typed.domain["chainId"] as? JsonPrimitive ?: return null
        val text = raw.contentOrNull ?: return null
        val value = parseInteger(text)
            ?: throw DappError.invalidParams("Typed data domain chainId is invalid.")
        if (value.signum() < 0 || value.bitLength() > 62) {
            throw DappError.invalidParams("Typed data domain chainId is invalid.")
        }
        return value.toLong()
    }

    /** keccak256(0x1901 || domainSeparator || hashStruct(message)) */
    fun digest(typed: TypedData): ByteArray {
        val domainSeparator = hashStruct("EIP712Domain", typed.domain, typed, 0)
        val messageHash = hashStruct(typed.primaryType, typed.message, typed, 0)
        return keccak(byteArrayOf(0x19, 0x01) + domainSeparator + messageHash)
    }

    fun domainSeparator(typed: TypedData): ByteArray =
        hashStruct("EIP712Domain", typed.domain, typed, 0)

    fun hashStruct(
        typeName: String,
        data: JsonObject,
        typed: TypedData,
        depth: Int,
    ): ByteArray {
        if (depth > MAX_DEPTH) {
            throw DappError.invalidParams("Typed data is nested too deeply.")
        }
        val fields = typed.types[typeName]
            ?: throw DappError.invalidParams("Typed data type $typeName is not defined.")
        var encoded = keccak(encodeType(typeName, typed).toByteArray(Charsets.UTF_8))
        for (field in fields) {
            val value = data[field.name]
            // EIP712Domain fields are optional by design (a
            // domain may omit salt/verifyingContract); every
            // other struct field must be present — signing a
            // struct with a silently zeroed field is exactly
            // the confusion this refuses.
            if (value == null || value is JsonNull) {
                if (typeName == "EIP712Domain") {
                    encoded += ByteArray(32)
                    continue
                }
                throw DappError.invalidParams(
                    "Typed data is missing field ${field.name}.",
                )
            }
            encoded += encodeValue(field.type, value, typed, depth)
        }
        return keccak(encoded)
    }

    /** encodeType: primary first, dependencies sorted, each once. */
    fun encodeType(primaryType: String, typed: TypedData): String {
        val deps = sortedSetOf<String>()
        fun collect(typeName: String, depth: Int) {
            if (depth > MAX_DEPTH) {
                throw DappError.invalidParams("Typed data is nested too deeply.")
            }
            val fields = typed.types[typeName] ?: return
            for (field in fields) {
                val base = baseType(field.type)
                if (base in typed.types && base != primaryType && deps.add(base)) {
                    collect(base, depth + 1)
                }
            }
        }
        collect(primaryType, 0)
        fun render(typeName: String): String {
            val fields = typed.types[typeName]
                ?: throw DappError.invalidParams("Typed data type $typeName is not defined.")
            return typeName + "(" +
                fields.joinToString(",") { "${it.type} ${it.name}" } + ")"
        }
        return render(primaryType) + deps.joinToString("") { render(it) }
    }

    private fun baseType(type: String): String =
        type.substringBefore('[').trim()

    private fun encodeValue(
        type: String,
        value: JsonElement,
        typed: TypedData,
        depth: Int,
    ): ByteArray {
        if (depth > MAX_DEPTH) {
            throw DappError.invalidParams("Typed data is nested too deeply.")
        }
        // Arrays: Type[] / Type[N], possibly nested.
        if (type.endsWith("]")) {
            val open = type.lastIndexOf('[')
            val elementType = type.substring(0, open)
            val sizeText = type.substring(open + 1, type.length - 1)
            val array = value as? JsonArray
                ?: throw DappError.invalidParams("Typed data array field is malformed.")
            if (sizeText.isNotEmpty()) {
                val expected = sizeText.toIntOrNull()
                    ?: throw DappError.invalidParams("Typed data array type is malformed.")
                if (array.size != expected) {
                    throw DappError.invalidParams("Typed data array has the wrong length.")
                }
            }
            var encoded = ByteArray(0)
            for (element in array) {
                encoded += encodeValue(elementType, element, typed, depth + 1)
            }
            return keccak(encoded)
        }
        val base = baseType(type)
        if (base in typed.types) {
            val obj = value as? JsonObject
                ?: throw DappError.invalidParams("Typed data struct field is malformed.")
            return hashStruct(base, obj, typed, depth + 1)
        }
        return when {
            base == "address" -> {
                val text = primitiveText(value, "address")
                if (!AddressValidation.isValidEvmAddress(text)) {
                    throw DappError.invalidParams("Typed data contains an invalid address.")
                }
                word(BigInteger(1, Hex.hexToBytes(text)))
            }
            base == "bool" -> {
                val primitive = value as? JsonPrimitive
                val flag = primitive?.booleanOrNull
                    ?: when (primitive?.contentOrNull?.lowercase()) {
                        "true" -> true
                        "false" -> false
                        else -> throw DappError.invalidParams(
                            "Typed data contains an invalid bool.",
                        )
                    }
                word(if (flag) BigInteger.ONE else BigInteger.ZERO)
            }
            base == "string" -> keccak(
                primitiveText(value, "string").toByteArray(Charsets.UTF_8),
            )
            base == "bytes" -> {
                val bytes = hexBytes(primitiveText(value, "bytes"))
                keccak(bytes)
            }
            base.startsWith("bytes") -> {
                val size = base.removePrefix("bytes").toIntOrNull()
                if (size == null || size !in 1..32) {
                    throw DappError.invalidParams("Typed data type $base is not supported.")
                }
                val bytes = hexBytes(primitiveText(value, base))
                if (bytes.size != size) {
                    throw DappError.invalidParams("Typed data $base has the wrong length.")
                }
                bytes + ByteArray(32 - size)
            }
            base.startsWith("uint") || base == "uint" -> {
                val bits = intBits(base, "uint")
                val number = integerValue(value)
                if (number.signum() < 0 || number.bitLength() > bits) {
                    throw DappError.invalidParams("Typed data $base is out of range.")
                }
                word(number)
            }
            base.startsWith("int") || base == "int" -> {
                val bits = intBits(base, "int")
                val number = integerValue(value)
                val min = BigInteger.ONE.shiftLeft(bits - 1).negate()
                val max = BigInteger.ONE.shiftLeft(bits - 1) - BigInteger.ONE
                if (number < min || number > max) {
                    throw DappError.invalidParams("Typed data $base is out of range.")
                }
                word(number.mod(BigInteger.ONE.shiftLeft(256)))
            }
            else -> throw DappError.invalidParams(
                "Typed data type $base is not supported.",
            )
        }
    }

    private fun intBits(base: String, prefix: String): Int {
        val suffix = base.removePrefix(prefix)
        if (suffix.isEmpty()) return 256
        val bits = suffix.toIntOrNull()
        if (bits == null || bits !in 8..256 || bits % 8 != 0) {
            throw DappError.invalidParams("Typed data type $base is not supported.")
        }
        return bits
    }

    private fun primitiveText(value: JsonElement, what: String): String =
        (value as? JsonPrimitive)?.contentOrNull
            ?: throw DappError.invalidParams("Typed data $what field is malformed.")

    private fun hexBytes(text: String): ByteArray {
        val clean = text.trim()
        if (!Regex("^0[xX][0-9a-fA-F]*$").matches(clean) || clean.length % 2 != 0) {
            throw DappError.invalidParams("Typed data bytes field is malformed.")
        }
        return Hex.hexToBytes(clean)
    }

    private fun integerValue(value: JsonElement): BigInteger {
        val primitive = value as? JsonPrimitive
            ?: throw DappError.invalidParams("Typed data number field is malformed.")
        if (primitive.isString) {
            return parseInteger(primitive.content)
                ?: throw DappError.invalidParams("Typed data number field is malformed.")
        }
        // JSON numbers: integral only (a float in typed data
        // is a malformed request, not a rounding opportunity).
        val text = primitive.content
        return parseInteger(text)
            ?: throw DappError.invalidParams("Typed data number field is malformed.")
    }

    /** Decimal (optionally signed) or 0x-hex integer text. */
    fun parseInteger(text: String): BigInteger? {
        val clean = text.trim()
        if (clean.isEmpty()) return null
        return runCatching {
            when {
                clean.startsWith("0x") || clean.startsWith("0X") ->
                    BigInteger(clean.substring(2).ifEmpty { "0" }, 16)
                clean.startsWith("-0x") || clean.startsWith("-0X") ->
                    BigInteger(clean.substring(3).ifEmpty { "0" }, 16).negate()
                Regex("^-?[0-9]+$").matches(clean) -> BigInteger(clean)
                else -> null
            }
        }.getOrNull()
    }

    private fun word(value: BigInteger): ByteArray {
        val bytes = value.toByteArray()
        val unsigned = if (bytes.size > 1 && bytes[0].toInt() == 0) {
            bytes.copyOfRange(1, bytes.size)
        } else {
            bytes
        }
        require(unsigned.size <= 32) { "word overflow" }
        return ByteArray(32 - unsigned.size) + unsigned
    }

    fun keccak(data: ByteArray): ByteArray = Keccak.Digest256().digest(data)
}
