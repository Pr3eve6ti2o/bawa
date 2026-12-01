'use strict';

Object.defineProperty(exports, "__esModule", { value: true });
// Bawa fork 1.1.6 (see PATCH-NOTES.md): the native C binding is removed.
// GHSA-3gc7-fjrx-p6mg is a buffer overflow in the native toBigInt()
// implementation; the pure-JS implementation below is this package's own
// fallback and now runs unconditionally.
/**
 * Convert a little-endian buffer into a BigInt.
 * @param buf The little-endian buffer to convert
 * @returns A BigInt with the little-endian representation of buf.
 */
function toBigIntLE(buf) {
    const reversed = Buffer.from(buf);
    reversed.reverse();
    const hex = reversed.toString('hex');
    if (hex.length === 0) {
        return BigInt(0);
    }
    return BigInt(`0x${hex}`);
}
exports.toBigIntLE = toBigIntLE;
/**
 * Convert a big-endian buffer into a BigInt
 * @param buf The big-endian buffer to convert.
 * @returns A BigInt with the big-endian representation of buf.
 */
function toBigIntBE(buf) {
    const hex = buf.toString('hex');
    if (hex.length === 0) {
        return BigInt(0);
    }
    return BigInt(`0x${hex}`);
}
exports.toBigIntBE = toBigIntBE;
// DA-171: the pure-JS encoder used to silently truncate on overflow —
// `hex.padStart(width * 2, '0').slice(0, width * 2)` keeps the
// MOST-significant digits and discards the low-order ones — and to
// mangle negatives (`(-1n).toString(16)` is '-1'). Both now throw a
// RangeError: a value that does not fit, or a negative value, is a
// caller bug, never a silently wrong amount (this feeds SPL amount
// encoding). The dead native-converter branches (`converter` was never
// assigned in this fork) are deleted with their allocUnsafe call sites,
// so there is no path back to them.
function checkFits(num, width) {
    if (!Number.isInteger(width) || width < 0) {
        throw new RangeError(
            `bigint-buffer: width must be a non-negative integer, got ${width}`,
        );
    }
    if (num < 0n) {
        throw new RangeError(`bigint-buffer: cannot encode negative value ${num}`);
    }
    const needed = num === 0n ? 0 : Math.ceil(num.toString(16).length / 2);
    if (needed > width) {
        throw new RangeError(
            `bigint-buffer: value ${num} does not fit in ${width} bytes`,
        );
    }
}
/**
 * Convert a BigInt to a little-endian buffer.
 * @param num   The BigInt to convert.
 * @param width The number of bytes that the resulting buffer should be.
 * @returns A little-endian buffer representation of num.
 */
function toBufferLE(num, width) {
    checkFits(num, width);
    const hex = num.toString(16);
    const buffer = Buffer.from(hex.padStart(width * 2, '0'), 'hex');
    buffer.reverse();
    return buffer;
}
exports.toBufferLE = toBufferLE;
/**
 * Convert a BigInt to a big-endian buffer.
 * @param num   The BigInt to convert.
 * @param width The number of bytes that the resulting buffer should be.
 * @returns A big-endian buffer representation of num.
 */
function toBufferBE(num, width) {
    checkFits(num, width);
    const hex = num.toString(16);
    return Buffer.from(hex.padStart(width * 2, '0'), 'hex');
}
exports.toBufferBE = toBufferBE;
