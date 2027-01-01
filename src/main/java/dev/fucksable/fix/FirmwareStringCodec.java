package dev.fucksable.fix;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.nio.charset.StandardCharsets;

/**
 * 专用于 Classic Peripherals FIRMWARE 物品组件的长字符串网络编解码器。
 * <p>
 * 问题分析：
 * Classic Peripherals 的 FIRMWARE 组件使用 {@code ByteBufCodecs.STRING_UTF8} 做网络同步，
 * 它基于 {@code Utf8String.write(buf, value, 32767)}，单个字符串上限 32767 字符。
 * 固件以 Base64 存储（长度膨胀约 4/3），而 flash/update 允许最多 256 KiB 原始固件，
 * 因此原始固件超过约 24573 字节时，Base64 字符串长度超过 32767，物品同步时编码/解码失败，
 * 客户端/服务端直接掉线。
 * <p>
 * 修复方式：把 FIRMWARE 组件的网络编解码器替换为本类。线格式仍然是
 * {@code VarInt 字节长度 + UTF-8 原始字节}，与 {@code Utf8String} 完全一致，
 * 只是把字符串/字节长度上限放宽到 {@link #MAX_STRING_BYTES}（512 KiB），
 * 足以覆盖 256 KiB 原始固件 Base64 后的 349528 个字符。
 * <p>
 * 修复开关：编解码时会检查 {@code classicperipherals-firmware-sync-fix} 的运行时启用状态，
 * 关闭时完全回退到原版 {@link ByteBufCodecs#STRING_UTF8}。
 * <p>
 * 双端要求：由于通信双方的组件编解码器必须一致，此修复要求客户端和服务端都安装 FuckSable。
 * 对于不超过 32767 字符的普通固件，线格式与原版一致，单端安装也不会破坏原有同步。
 */
public final class FirmwareStringCodec {

    public static final String FIX_ID = "classicperipherals-firmware-sync-fix";

    /**
     * 单个网络字符串允许的最大 UTF-8 字节数。
     * 256 KiB 原始固件 Base64 后为 349528 字符，这里留出余量取 512 KiB。
     */
    public static final int MAX_STRING_BYTES = 512 * 1024;

    public static final StreamCodec<ByteBuf, String> INSTANCE = new StreamCodec<>() {
        @Override
        public String decode(ByteBuf buf) {
            if (!FixRegistry.isEnabled(FIX_ID)) {
                return ByteBufCodecs.STRING_UTF8.decode(buf);
            }

            final int length = VarInt.read(buf);
            if (length < 0 || length > MAX_STRING_BYTES) {
                throw new DecoderException("Firmware string length " + length + " exceeds limit " + MAX_STRING_BYTES);
            }
            if (buf.readableBytes() < length) {
                throw new DecoderException("Firmware string length " + length + " exceeds readable bytes " + buf.readableBytes());
            }

            final int start = buf.readerIndex();
            final String value = buf.toString(start, length, StandardCharsets.UTF_8);
            buf.readerIndex(start + length);
            return value;
        }

        @Override
        public void encode(ByteBuf buf, String value) {
            if (!FixRegistry.isEnabled(FIX_ID)) {
                ByteBufCodecs.STRING_UTF8.encode(buf, value);
                return;
            }

            final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_STRING_BYTES) {
                throw new EncoderException("Firmware string too long: " + bytes.length + " bytes (max " + MAX_STRING_BYTES + ")");
            }

            VarInt.write(buf, bytes.length);
            buf.writeBytes(bytes);
        }
    };

    private FirmwareStringCodec() {}
}
