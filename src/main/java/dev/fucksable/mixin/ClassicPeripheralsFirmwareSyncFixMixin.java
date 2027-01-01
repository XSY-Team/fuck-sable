package dev.fucksable.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.fucksable.fix.FirmwareStringCodec;
import me.alexdevs.classicPeripherals.platform.RegistrySupplier;
import net.minecraft.core.component.DataComponentType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 修复 Classic Peripherals 固件超过 32767 字符时无法网络同步导致掉线的问题。
 * <p>
 * 问题分析：
 * {@code ModRegistry$DataComponents} 注册 {@code firmware} 组件时使用了
 * {@code ByteBufCodecs.STRING_UTF8}（{@code Utf8String.write} 上限 32767 字符）。
 * 固件以 Base64 存储，原始固件超过约 24573 字节后 Base64 字符串超过 32767 字符，
 * 刷入 CPU 卫星物品后打开发射器容器或进行相关同步时会触发编码/解码失败并掉线。
 * <p>
 * 修复方式：拦截 {@code ModRegistry$DataComponents.<clinit>} 中所有对私有
 * {@code register(String, DataComponentType)} 的调用，当注册名为 {@code firmware} 时，
 * 用保留原持久化 Codec、但把网络编解码器替换为 {@link FirmwareStringCodec} 的新组件类型
 * 重新注册。
 * <p>
 * 注意：此 mixin 在 mod 初始化期间就会修改组件注册，此时 FuckSable 构造器可能尚未运行，
 * 因此不在本方法内查询 FixRegistry；{@link FirmwareStringCodec} 会在每次编解码时检查修复项
 * 的运行时启用状态，从而保证初始化顺序无关且支持运行时开关。
 * <p>
 * 此修复要求双端都安装 FuckSable 才能同步超过 32767 字符的大固件。
 */
@Pseudo
@Mixin(targets = "me.alexdevs.classicPeripherals.ModRegistry$DataComponents", remap = false)
public class ClassicPeripheralsFirmwareSyncFixMixin {

    @SuppressWarnings({"unchecked", "rawtypes"})
    @WrapOperation(
        method = "<clinit>",
        at = @At(
            value = "INVOKE",
            target = "Lme/alexdevs/classicPeripherals/ModRegistry$DataComponents;register(Ljava/lang/String;Lnet/minecraft/core/component/DataComponentType;)Lme/alexdevs/classicPeripherals/platform/RegistrySupplier;",
            remap = false
        ),
        remap = false
    )
    private static RegistrySupplier<?> fucksable$useExtendedFirmwareCodec(
            String name, DataComponentType<?> type, Operation<RegistrySupplier<?>> original) {
        if (!"firmware".equals(name)) {
            return original.call(name, type);
        }

        final DataComponentType<String> originalType = (DataComponentType<String>) type;
        final DataComponentType<String> replacement = DataComponentType.<String>builder()
            .persistent(originalType.codec())
            .networkSynchronized(FirmwareStringCodec.INSTANCE)
            .build();
        return original.call(name, replacement);
    }
}
